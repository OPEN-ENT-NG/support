/*
 * Copyright © Région Nord Pas de Calais-Picardie,  Département 91, Région Aquitaine-Limousin-Poitou-Charentes, 2016.
 *
 * This file is part of OPEN ENT NG. OPEN ENT NG is a versatile ENT Project based on the JVM and ENT Core Project.
 *
 * This program is free software; you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation (version 3 of the License).
 *
 * For the sake of explanation, any module that communicate over native
 * Web protocols, such as HTTP, with OPEN ENT NG is outside the scope of this
 * license and could be license under its own terms. This is merely considered
 * normal use of OPEN ENT NG, and does not fall under the heading of "covered work".
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.
 */

package net.atos.entng.support.services.impl;

import fr.wseduc.webutils.Either;
import fr.wseduc.webutils.http.Renders;
import io.vertx.core.Future;
import io.vertx.core.Handler;
import io.vertx.core.Promise;
import io.vertx.core.eventbus.Message;
import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;
import io.vertx.core.logging.Logger;
import io.vertx.core.logging.LoggerFactory;
import net.atos.entng.support.*;
import net.atos.entng.support.constants.JiraTicket;
import net.atos.entng.support.enums.BugTracker;
import net.atos.entng.support.enums.EscalationStatus;
import net.atos.entng.support.enums.TicketHisto;
import net.atos.entng.support.enums.TicketStatus;
import net.atos.entng.support.helpers.DateHelper;
import net.atos.entng.support.helpers.IModelHelper;
import net.atos.entng.support.helpers.PromiseHelper;
import net.atos.entng.support.helpers.TransactionHelper;
import net.atos.entng.support.model.Event;
import net.atos.entng.support.model.TicketFilterParams;
import net.atos.entng.support.model.TicketModel;
import net.atos.entng.support.model.TransactionElement;
import net.atos.entng.support.services.TicketServiceSql;
import net.atos.entng.support.zendesk.ZendeskComment;
import org.entcore.common.service.impl.SqlCrudService;
import org.entcore.common.sql.Sql;
import org.entcore.common.sql.SqlResult;
import org.entcore.common.sql.SqlStatementsBuilder;
import org.entcore.common.user.DefaultFunctions;
import org.entcore.common.user.UserInfos;
import org.entcore.common.user.UserInfos.Function;
import org.entcore.common.utils.Id;

import java.text.DateFormat;
import java.text.Format;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static org.entcore.common.sql.Sql.parseId;
import static org.entcore.common.sql.SqlResult.validResultHandler;
import static org.entcore.common.sql.SqlResult.validUniqueResultHandler;

public class TicketServiceSqlImpl extends SqlCrudService implements TicketServiceSql {

    protected static final Logger log = LoggerFactory.getLogger(Renders.class);
    private final static String UPSERT_USER_QUERY = "SELECT support.merge_users(?,?)";
    private final List<String> ALLOWED_SORT_BY_COLUMN = new ArrayList<>(Arrays.asList(JiraTicket.ID, JiraTicket.MODIFICATION_DATE, JiraTicket.STATUS,
			JiraTicket.CATEGORY, JiraTicket.CATEGORY_LABEL, JiraTicket.OWNER, JiraTicket.EVENT_COUNT, JiraTicket.SUBJECT, JiraTicket.SCHOOL_ID, JiraTicket.PROFILE, JiraTicket.ESCALATION_DATE));
    private final BugTracker bugTrackerType;
    private final Logger LOGGER = LoggerFactory.getLogger(TicketServiceSqlImpl.class);

    public TicketServiceSqlImpl(BugTracker bugTracker) {
        super("support", "tickets");
        bugTrackerType = bugTracker;
    }

	@Override
	public void createTicket(JsonObject ticket, JsonArray attachments, UserInfos user, String locale,
			Handler<Either<String, Ticket>> handler) {

        SqlStatementsBuilder s = new SqlStatementsBuilder();

        // 1. Upsert user
        s.prepared(UPSERT_USER_QUERY, new JsonArray().add(user.getUserId()).add(user.getUsername()));

        // 2. Create ticket
        ticket.put("owner", user.getUserId());
        ticket.put("locale", locale);
		String returnedFields = "id, subject, school_id, status, created, modified, escalation_status, escalation_date, substring(description, 0, 101)  as short_desc";
		s.insert(resourceTable, ticket, returnedFields);

		this.insertAttachments(attachments, user, s, null, false);

		sql.transaction(s.build(), validUniqueResultHandler(1, toTicketHandler(handler)));
	}

	@Override
	public void updateTicket(String ticketId, JsonObject data, UserInfos user, Handler<Either<String, Ticket>> handler) {

		SqlStatementsBuilder s = new SqlStatementsBuilder();

		// 1. Upsert user
		s.prepared(UPSERT_USER_QUERY, new JsonArray().add(user.getUserId()).add(user.getUsername()));

		// 2. Update ticket
		StringBuilder sb = new StringBuilder();
		JsonArray values = new JsonArray();
		//numéro de la ligne contenant les informations du ticket
		int index = 1;

		// Only the local admins of the ticket's school can be assigned: a new school removes the assignment.
		if (data.containsKey("school_id")) {
			s.prepared("DELETE FROM support.tickets_assignees AS a USING support.tickets AS t" +
					" WHERE a.ticket_id = t.id AND t.id = ? AND t.school_id <> ?",
					new JsonArray().add(parseId(ticketId)).add(data.getString("school_id")));
			index++;
		}
		for (String attr : data.fieldNames()) {
			// COCO-4341 Update description iif ticket is not already escalated.
			if("description".equals(attr)) {
				s.prepared(
					"UPDATE support.tickets SET description = ? WHERE id = ? AND escalation_status NOT IN (?, ?)",
					new JsonArray()
					.add(data.getValue(attr))
					.add(parseId(ticketId))
					.add(EscalationStatus.IN_PROGRESS.status())
					.add(EscalationStatus.SUCCESSFUL.status())
				);
				index++;
				continue;
			}

			// Update other fields, except for new comments and attachments which are updated in steps 3 and 4.
			// Also set modification date to now.
			if( !"newComment".equals(attr) && !"newComments".equals(attr) && !"attachments".equals(attr) ) {
				sb.append(attr).append(" = ?, ");
				values.add(data.getValue(attr));
			}
		}
		values.add(parseId(ticketId));

		String updateTicketQuery = "UPDATE support.tickets" +
				" SET " + sb.toString() + "modified = timezone('UTC', NOW()) " +
				"WHERE id = ? RETURNING id, modified, subject, owner, school_id, status";
		s.prepared(updateTicketQuery, values);

		// 3. Insert comment(s)
		String comment = data.getString("newComment", null);
		JsonArray comments = data.getJsonArray("newComments", new JsonArray());
		String insertCommentQuery = "INSERT INTO support.comments (ticket_id, owner, content) VALUES(?, ?, ?)";
		String reopenTicketOnComment = "UPDATE support.tickets SET status = ?, modified = timezone('UTC', NOW()) WHERE id = ? AND status IN (?, ?)";
		String openTicketOnCommentFromOther = "UPDATE support.tickets SET status = ?, modified = timezone('UTC', NOW()) WHERE id = ? AND status = ? AND owner != ?";

		JsonArray reopenTicketOnCommentValues = new JsonArray();

        boolean statusExplicitlySet = data.containsKey("status");

        if (comment != null && !comment.trim().isEmpty()) {
            JsonArray commentValues = new JsonArray();
            commentValues.add(parseId(ticketId))
                    .add(user.getUserId())
                    .add(comment);
            s.prepared(insertCommentQuery, commentValues);

            if (!statusExplicitlySet) {
                reopenTicketOnCommentValues
                        .add(TicketStatus.OPENED.status())
                        .add(parseId(ticketId))
                        .add(TicketStatus.RESOLVED.status())
                        .add(TicketStatus.CLOSED.status());

                s.prepared(reopenTicketOnComment, reopenTicketOnCommentValues);

                s.prepared(openTicketOnCommentFromOther, new JsonArray()
                        .add(TicketStatus.OPENED.status())
                        .add(parseId(ticketId))
                        .add(TicketStatus.NEW.status())
                        .add(user.getUserId()));
            }
        } else if (comments.size() > 0) {
            for (Object o : comments) {
                String newComment = (String) o;
                String contentOfComment = newComment;
                String[] elem = newComment.split(Pattern.quote("|"));
                if (elem.length == JiraTicket.COMMENT_LENGTH) {
                    contentOfComment = " " + elem[0] + "|" + "<br>" + elem[1] + "|" + "<br>" + elem[2] + "|" + "<br>" + "<br>" + elem[3];
                }
                JsonArray commentValues = new JsonArray();
                commentValues.add(parseId(ticketId))
                        .add(user.getUserId())
                        .add(contentOfComment);
                s.prepared(insertCommentQuery, commentValues);
            }

            if (!statusExplicitlySet) {
                reopenTicketOnCommentValues
                        .add(TicketStatus.OPENED.status())
                        .add(parseId(ticketId))
                        .add(TicketStatus.RESOLVED.status())
                        .add(TicketStatus.CLOSED.status());
                s.prepared(reopenTicketOnComment, reopenTicketOnCommentValues);

                s.prepared(openTicketOnCommentFromOther, new JsonArray()
                        .add(TicketStatus.OPENED.status())
                        .add(parseId(ticketId))
                        .add(TicketStatus.NEW.status())
                        .add(user.getUserId()));
            }
        }

		// 4. Insert attachments
		JsonArray attachments = data.getJsonArray("attachments", null);
		this.insertAttachments(attachments, user, s, ticketId, data.containsKey("newComment"));

		// Send queries to event bus
		sql.transaction(s.build(), validUniqueResultHandler(index, toTicketHandler(handler, attachments)));
	}


	/**
	 * Append query "insert attachments" to SqlStatementsBuilder s
	 *
	 * @param ticketId : must be null when creating a ticket, and supplied when updating a ticket
	 */
	private void insertAttachments(final JsonArray attachments,
								   final UserInfos user, final SqlStatementsBuilder s, final String ticketId,
								   boolean linkToComment) {

		if(attachments != null && attachments.size() > 0) {
			StringBuilder query = new StringBuilder();
			query.append("INSERT INTO support.attachments(document_id, name, size, owner, ticket_id, comment_id)")
				.append(" VALUES");

			JsonArray values = new JsonArray();
			for (Object a : attachments) {
				if(!(a instanceof JsonObject)) continue;
				JsonObject jo = (JsonObject) a;
				query.append("(?, ?, ?, ?, ");
				values.add(jo.getString("id"))
					.add(jo.getString("name"))
					.add(jo.getInteger("size"))
					.add(user.getUserId());

				if(ticketId == null){
					query.append("(SELECT currval('support.tickets_id_seq')), ");
				}
				else {
					query.append("?, ");
					values.add(parseId(ticketId));
				}

				if (linkToComment) {
					query.append("(SELECT currval('support.comments_id_seq'))),");
				} else {
					query.append("NULL),");
				}
			}
			// remove trailing comma
			query.deleteCharAt(query.length() - 1);

			s.prepared(query.toString(), values);
		}

	}

	@Override
	public Future<JsonArray> listTickets(UserInfos user, Integer page, List<String> statuses, List<String> applicants, String school_id,
																			 String sortBy, String order, Integer nbTicketsPerPage, JsonArray orderedIds) {
		return listTickets(user, page, statuses, applicants, school_id,
											 sortBy, order, nbTicketsPerPage, orderedIds, null);
	}

	@Override
	public Future<JsonArray> listTickets(UserInfos user, Integer page, List<String> statuses, List<String> applicants, String school_id,
																			 String sortBy, String order, Integer nbTicketsPerPage, JsonObject structureChildren) {
		return listTickets(user, page, statuses, applicants, school_id,
											 sortBy, order, nbTicketsPerPage, null, structureChildren);
	}

	@Override
	public Future<JsonArray> listTickets(UserInfos user, Integer page, List<String> statuses, List<String> applicants, String school_id,
																			 String sortBy, String order, Integer nbTicketsPerPage, JsonArray orderedIds, JsonObject structureChildren) {
		Promise<JsonArray> promise = Promise.promise();
		StringBuilder query = new StringBuilder();
		JsonArray values = new JsonArray();
		query.append("SELECT t.*, u.username AS owner_name, ")
						.append("i.content").append(bugTrackerType.getLastIssueUpdateFromPostgresqlJson()).append(" AS last_issue_update, ")
						.append(" substring(t.description, 0, 101)  as short_desc,")
						.append(" COUNT(*) OVER() AS total_results")
						.append(" FROM support.tickets AS t")
						.append(" INNER JOIN support.users AS u ON t.owner = u.id")
						.append(" LEFT JOIN support.bug_tracker_issues AS i ON t.id=i.ticket_id");
		joinIdsOrdered(sortBy, orderedIds, query, values);

		boolean oneApplicant = false;
		String applicant;
		boolean applicantIsMe = true;
		if (applicants.size() == 1) {
			applicant = applicants.get(0);
			applicantIsMe = applicant.equals("ME");
			oneApplicant = true;
		}

		Function superAdmin = user.getFunctions().get(DefaultFunctions.SUPER_ADMIN);
		Function adminLocal = user.getFunctions().get(DefaultFunctions.ADMIN_LOCAL);
		if (superAdmin != null || adminLocal != null) {
			List<String> scopesList = superAdmin != null ? superAdmin.getScope() : adminLocal.getScope();

			if (scopesList != null && !scopesList.isEmpty()) {
				query.append(" AND t.school_id IN ");
				if (school_id.equals("*")) {
					query.append(Sql.listPrepared(scopesList));
					values.addAll(new JsonArray(scopesList));
				} else if (scopesList.contains(school_id)) {
					List<String> listIdStructure = structureChildren.getJsonArray(JiraTicket.STRUCTUREIDS).stream()
									.filter(String.class::isInstance)
									.map(Object::toString)
									.collect(Collectors.toList());
					query.append(Sql.listPrepared(listIdStructure));
					values.addAll(new JsonArray(listIdStructure));
				}

				if (oneApplicant) {
					query.append(" AND t.owner").append(applicantIsMe ? "=" : "!=").append("?");
					values.add(user.getUserId());
				}
			}
		} else if (school_id.equals("*")) {
			query.append(" AND t.school_id IN ").append(Sql.listPrepared(user.getStructures()));
			values.addAll(new JsonArray(user.getStructures()));
			if (oneApplicant) {
				query.append(" AND t.owner").append(applicantIsMe ? "=" : "!=").append("?");
				values.add(user.getUserId());
			}
		}


		if (statuses.size() > 0) {
			query.append(" AND (t.status IN (");
			for (String status : statuses) {
				query.append("?,");
				values.add(status);
			}
			query.deleteCharAt(query.length() - 1);
			query.append("))");
		}

		if (!school_id.equals("*")) {
			query.append(" AND t.school_id IN ");
			List<String> listIdStructure = structureChildren.getJsonArray(JiraTicket.STRUCTUREIDS).stream()
							.filter(String.class::isInstance)
							.map(Object::toString)
							.collect(Collectors.toList());
			query.append(Sql.listPrepared(listIdStructure));
			values.addAll(new JsonArray(listIdStructure));
		}

		orderByIds(sortBy, query);

		if (order != null && (order.equals("ASC") || order.equals("DESC"))) {
			query.append(" " + order);
		} else {
			String message = String.format("[Support@%s::listTickets] this order is not valid"
							, this.getClass().getSimpleName());
			LOGGER.error(String.format(message));
		}

		if (page > 0) {
			query.append(" LIMIT ?").append(" OFFSET ").append((page - 1) * nbTicketsPerPage);
			values.add(nbTicketsPerPage);
		}

		sql.prepared(query.toString().replaceFirst("AND", "WHERE"), values, validResultHandler(PromiseHelper.handler(promise)));
		return promise.future();
	}

	private void joinIdsOrdered(String sortBy, JsonArray orderedIds, StringBuilder query, JsonArray params) {
		if (ALLOWED_SORT_BY_COLUMN.contains(sortBy))
			switch (sortBy) {
				case JiraTicket.SCHOOL_ID:
					query.append(" JOIN unnest " + Sql.arrayPrepared(orderedIds) + " WITH ORDINALITY arr(id,ord) ON t.school_id = arr.id ");
					params.addAll(orderedIds);
					break;
				case JiraTicket.PROFILE:
					query.append(" JOIN unnest " + Sql.arrayPrepared(orderedIds) + " WITH ORDINALITY arr(id,ord) ON t.owner = arr.id ");
					params.addAll(orderedIds);
					break;
			}
	}

	private void orderByIds(String sortBy, StringBuilder query) {
		if (ALLOWED_SORT_BY_COLUMN.contains(sortBy)) {
			if (Objects.equals(sortBy, JiraTicket.SCHOOL_ID) || Objects.equals(sortBy, JiraTicket.PROFILE))
				query.append(" ORDER BY arr.ord ");
			else query.append(String.format(" ORDER BY t.%s", sortBy));
		}
	}

    @Override
    public Future<JsonArray> listFilteredTickets(UserInfos user, TicketFilterParams filterParams) {
        Integer page = filterParams.getPage();
        List<String> statuses = filterParams.getStatuses();
        List<String> applicants = filterParams.getApplicants();
        List<String> schoolIds = filterParams.getSchoolIds();
        boolean allSchools = filterParams.isAllSchools();
        String sortBy = filterParams.getSortBy();
        String order = filterParams.getOrder();
        Integer nbTicketsPerPage = filterParams.getNbTicketsPerPage();
        String search = filterParams.getSearch();
        JsonArray orderedProfileIds = filterParams.getOrderedProfileIds();

        Promise<JsonArray> promise = Promise.promise();
        StringBuilder query = new StringBuilder();
        JsonArray values = new JsonArray();
        boolean sortByProfile = Objects.equals(sortBy, JiraTicket.PROFILE) && orderedProfileIds != null;

        query.append("SELECT t.*, u.username AS owner_name, ")
             .append("i.content")
             .append(bugTrackerType.getLastIssueUpdateFromPostgresqlJson())
             .append(" AS last_issue_update, ")
             .append(" substring(t.description, 0, 101) as short_desc,")
             .append(" COUNT(*) OVER() AS total_results")
             .append(" FROM support.tickets AS t")
             .append(" INNER JOIN support.users AS u ON t.owner = u.id")
             .append(" LEFT JOIN support.bug_tracker_issues AS i ON t.id=i.ticket_id");

        if (sortByProfile) {
            query.append(" JOIN UNNEST ").append(Sql.arrayPrepared(orderedProfileIds)).append(" WITH ORDINALITY arr(id,ord) ON t.owner = arr.id");
            values.addAll(orderedProfileIds);
        }

        query.append(" WHERE 1=1");

        boolean oneApplicant = false;
        boolean applicantIsMe = true;
        if (applicants != null && applicants.size() == 1) {
            applicantIsMe = applicants.get(0).equals("ME");
            oneApplicant = true;
        }

        Function superAdmin = user.getFunctions().get(DefaultFunctions.SUPER_ADMIN);
        Function adminLocal = user.getFunctions().get(DefaultFunctions.ADMIN_LOCAL);
        boolean isAdmin = superAdmin != null || adminLocal != null;

        if (isAdmin) {
            List<String> scopesList = superAdmin != null ? superAdmin.getScope() : adminLocal.getScope();
            boolean hasScope = scopesList != null && !scopesList.isEmpty();

            if (!hasScope) {
                // If the user is super admin we simply list all tickets
                if (!allSchools && schoolIds != null && !schoolIds.isEmpty()) {
                    query.append(" AND t.school_id IN ").append(Sql.listPrepared(schoolIds));
                    values.addAll(new JsonArray(schoolIds));
                }
            } else {
                // The user may be admin in one school but regular user in another
                // So we need to check both the admin scope and the user structures to determine which tickets the user can see
                List<String> targetSchools;
                if (!allSchools && schoolIds != null && !schoolIds.isEmpty()) {
                    targetSchools = schoolIds;
                } else {
                    // Merge admin scope and user structures
                    targetSchools = new ArrayList<>(scopesList);
                    user.getStructures().stream()
                        .filter(s -> !scopesList.contains(s))
                        .forEach(targetSchools::add);
                }

                List<String> adminSchoolIds = targetSchools.stream()
                                                           .filter(scopesList::contains)
                                                           .collect(Collectors.toList());
                List<String> regularSchoolIds = targetSchools.stream()
                                                             .filter(s -> !scopesList.contains(s))
                                                             .collect(Collectors.toList());

                if (!adminSchoolIds.isEmpty() && !regularSchoolIds.isEmpty()) { // The user is admin in some schools and regular user in others
                    query.append(" AND (t.school_id IN ")
                         .append(Sql.listPrepared(adminSchoolIds))
                         .append(" OR (t.school_id IN ")
                         .append(Sql.listPrepared(regularSchoolIds))
                         .append(" AND t.owner = ?))");
                    values.addAll(new JsonArray(adminSchoolIds));
                    values.addAll(new JsonArray(regularSchoolIds));
                    values.add(user.getUserId());
                } else if (!adminSchoolIds.isEmpty()) { // The user is only admin in some schools
                    query.append(" AND t.school_id IN ").append(Sql.listPrepared(adminSchoolIds));
                    values.addAll(new JsonArray(adminSchoolIds));
                } else if (!regularSchoolIds.isEmpty()) { // The user is only regular user in some schools
                    query.append(" AND t.school_id IN ").append(Sql.listPrepared(regularSchoolIds));
                    values.addAll(new JsonArray(regularSchoolIds));
                    query.append(" AND t.owner = ?");
                    values.add(user.getUserId());
                }
            }

            if (oneApplicant) {
                query.append(" AND t.owner").append(applicantIsMe ? "=" : "!=").append("?");
                values.add(user.getUserId());
            }

            if (filterParams.isAssignedToMe()) {
                query.append(" AND EXISTS (SELECT 1 FROM support.tickets_assignees AS ta")
                     .append(" WHERE ta.ticket_id = t.id AND ta.user_id = ?)");
                values.add(user.getUserId());
            }
        } else {
            query.append(" AND t.owner = ?");
            values.add(user.getUserId());
            if (allSchools) {
                query.append(" AND t.school_id IN ").append(Sql.listPrepared(user.getStructures()));
                values.addAll(new JsonArray(user.getStructures()));
            } else if (schoolIds != null && !schoolIds.isEmpty()) {
                query.append(" AND t.school_id IN ").append(Sql.listPrepared(schoolIds));
                values.addAll(new JsonArray(schoolIds));
            }
        }

        if (statuses != null && !statuses.isEmpty()) {
            query.append(" AND t.status IN ").append(Sql.listPrepared(statuses));
            values.addAll(new JsonArray(statuses));
        }

        if (search != null && !search.isEmpty()) {
            query.append(
                    " AND (unaccent(t.subject) ILIKE unaccent(?) OR unaccent(t.description) ILIKE unaccent(?) OR CAST(t.id AS TEXT) = ? OR unaccent(u.username) ILIKE unaccent(?))");
            values.add("%" + search + "%").add("%" + search + "%").add(search).add("%" + search + "%");
        }

        if (sortByProfile) {
            query.append(" ORDER BY arr.ord");
        } else if (ALLOWED_SORT_BY_COLUMN.contains(sortBy)) {
            query.append(String.format(" ORDER BY t.%s", sortBy));
        } else {
            query.append(" ORDER BY t.modified");
        }

        if (order != null && (order.equals("ASC") || order.equals("DESC"))) {
            query.append(" ").append(order);
        } else {
            query.append(" DESC");
        }

        if (page != null && page > 0) {
            query.append(" LIMIT ?").append(" OFFSET ").append((page - 1) * nbTicketsPerPage);
            values.add(nbTicketsPerPage);
        }

        sql.prepared(query.toString(), values, validResultHandler(PromiseHelper.handler(promise)));

        return promise.future();
    }

	@Override
	public void getTicket(UserInfos user, Integer id, Handler<Either<String, JsonArray>> handler) {
		StringBuilder query = new StringBuilder();
		query.append("SELECT t.*, u.username AS owner_name, ")
				.append("i.content").append(bugTrackerType.getLastIssueUpdateFromPostgresqlJson()).append(" AS last_issue_update, ")
				.append(" substring(t.description, 0, 101)  as short_desc,")
				.append(" ta.user_id AS assignee, au.username AS assignee_name,")
				.append(" COUNT(*) OVER() AS total_results")
				.append(" FROM support.tickets AS t")
				.append(" INNER JOIN support.users AS u ON t.owner = u.id")
				.append(" LEFT JOIN support.bug_tracker_issues AS i ON t.id=i.ticket_id")
				.append(" LEFT JOIN support.tickets_assignees AS ta ON t.id = ta.ticket_id")
				.append(" LEFT JOIN support.users AS au ON ta.user_id = au.id");

		JsonArray values = new JsonArray();
		Function superAdmin = user.getFunctions().get(DefaultFunctions.SUPER_ADMIN);
		Function adminLocal = user.getFunctions().get(DefaultFunctions.ADMIN_LOCAL);
		List<String> scopesList = superAdmin != null ? superAdmin.getScope() : (adminLocal != null ? adminLocal.getScope() : null);

		if (scopesList != null && !scopesList.isEmpty()) {
            query.append(" WHERE (t.school_id IN ").append(Sql.listPrepared(scopesList));
            values.addAll(new JsonArray(scopesList));
            query.append(" OR t.owner = ?");
            values.add(user.getUserId());
            query.append(") AND t.id = ?");
        } else {
            query.append(" WHERE t.id = ?");
        }
        values.add(id);

		sql.prepared(query.toString(), values, validResultHandler(handler));
	}

	@Override
	public void listMyTickets(UserInfos user, Integer page, List<String> statuses, String school_id, String sortBy,
							  String order, Integer nbTicketsPerPage, Handler<Either<String, JsonArray>> handler) {
		StringBuilder query = new StringBuilder();
		query.append("SELECT t.*, u.username AS owner_name, substring(t.description, 0, 100) AS short_desc")
				.append(", COUNT(*) OVER() AS total_results")
				.append(" FROM support.tickets AS t")
				.append(" INNER JOIN support.users AS u ON t.owner = u.id")
				.append(" WHERE t.owner = ?");
		JsonArray values = new JsonArray().add(user.getUserId());

		if (statuses.size() > 0) {
			query.append(" AND t.status IN (");
			for (String status : statuses) {
				query.append("?,");
				values.add(status);
			}
			query.deleteCharAt(query.length() - 1);
			query.append(")");
		}

		if (!school_id.equals("*")) {
			query.append(" AND t.school_id = ?");
			values.add(school_id);
		}

		if(ALLOWED_SORT_BY_COLUMN.contains(sortBy)){
			query.append(" ORDER BY t.");
			query.append(sortBy);
		}

		if(order != null && (order.equals("ASC") || order.equals("DESC"))){
			query.append(" " + order);
		}else {
			String message = String.format("[Support@%s::listMyTickets] this order is not valid"
					, this.getClass().getSimpleName());
			LOGGER.error(String.format(message));
		}


		query.append(" LIMIT ?").append(" OFFSET ").append((page - 1) * nbTicketsPerPage);

		values.add(nbTicketsPerPage);

		sql.prepared(query.toString(), values, validResultHandler(handler));
	}

	@Override
	public void getMyTicket(UserInfos user, Integer id, Handler<Either<String, JsonArray>> handler) {
		StringBuilder query = new StringBuilder();
		query.append("SELECT t.*, u.username AS owner_name, substring(t.description, 0, 100) AS short_desc")
				.append(", COUNT(*) OVER() AS total_results")
				.append(" FROM support.tickets AS t")
				.append(" INNER JOIN support.users AS u ON t.owner = u.id")
				.append(" WHERE t.owner = ?");
		JsonArray values = new JsonArray().add(user.getUserId());

		query.append(" AND t.id = ?");
		values.add(id);

		sql.prepared(query.toString(), values, validResultHandler(handler));
	}

	@Override
	public void getTicketIdAndSchoolId(final Number issueId, final Handler<Either<String, Ticket>> handler) {
		String query = "SELECT t.id, t.school_id, t.owner, t.locale, t.status FROM support.tickets AS t"
				+ " INNER JOIN support.bug_tracker_issues AS i ON t.id = i.ticket_id"
				+ " WHERE i.id = ? AND i.bugtracker = ?";
		JsonArray values = new JsonArray().add(issueId).add(bugTrackerType.name());

		sql.prepared(query.toString(), values, validUniqueResultHandler(toTicketHandler(handler)));
	}

	/**
	 * If escalation status is "not_done" or "failed", and ticket status is new or opened,
	 * update escalation status to "in_progress" and return the ticket with its attachments' ids and its comments.
	 * <p>
	 * Else (escalation is not allowed) return null.
	 */
	@Override
	public void getTicketWithEscalation(String ticketId, Handler<Either<String, Ticket>> handler) {
		StringBuilder query = new StringBuilder();
		JsonArray values = new JsonArray();

		// 1) WITH query to update status
		query.append("WITH updated_ticket AS (")
				.append(" UPDATE support.tickets")
				.append(" SET escalation_status = ?, escalation_date = timezone('UTC', NOW()), status = 2 ")
				.append(" WHERE id = ?");
		values.add(EscalationStatus.IN_PROGRESS.status())
				.add(parseId(ticketId));

		query.append(" AND escalation_status NOT IN (?, ?)");
		values.add(EscalationStatus.IN_PROGRESS.status())
				.add(EscalationStatus.SUCCESSFUL.status());

		query.append(" AND status NOT IN (?, ?)")
				.append(" RETURNING * )");
		values.add(TicketStatus.RESOLVED.status())
				.add(TicketStatus.CLOSED.status());

		query.append( escalateTicketInfoQuery("updated_ticket AS t", "") );

		sql.prepared(query.toString(), values, validUniqueResultHandler(toTicketHandler(handler)));
	}

	/**
	 * When no rows are selected, json_agg returns a JSON array whose objects' fields have null values.
	 * We use CASE to return an empty array instead.
	 *
	 * @return query to select ticket, attachments' ids and comments
	 */
	private String escalateTicketInfoQuery( String fromTable, String whereClause )  {
		return "SELECT t.id, t.status, t.subject, t.description, t.category, t.school_id,"
		+ " u.username AS owner_name, t.owner as owner_id, t.created, t.locale,"
				+ " COALESCE((SELECT json_agg(json_build_object('document_id', a.document_id, 'name', a.name, 'comment_id', a.comment_id))"
				+ " FROM support.attachments AS a WHERE a.ticket_id = t.id), '[]'::json) AS attachments,"
		+ " CASE WHEN COUNT(c.id) = 0 THEN '[]' "
		+ " ELSE json_agg(DISTINCT(date_trunc('second', c.created), c.id, c.content, v.username)::support.comment_tuple"
		+ " ORDER BY (date_trunc('second', c.created), c.id, c.content, v.username)::support.comment_tuple)"
		+ " END AS comments"
		+ " FROM " + fromTable
		+ " INNER JOIN support.users AS u ON t.owner = u.id"
		+ " LEFT JOIN support.comments AS c ON t.id = c.ticket_id"
		+ " LEFT JOIN support.users AS v ON c.owner = v.id"
		+ " " + whereClause
		+ " GROUP BY t.id, t.status, t.subject, t.description, t.category, t.school_id, u.username,"
		+ " t.owner, t.created, t.locale";
	}

	/**
	 * Get ticket in format usable in escalation service
	 *
	 * @param ticketId Id of the ticket to get
	 * @param handler  Handler that will process the response
	 */
	public void getTicketForEscalationService( String ticketId, Handler<Either<String, Ticket>> handler) {
		StringBuilder query = new StringBuilder();
		JsonArray values = new JsonArray();

		query.append( escalateTicketInfoQuery("support.tickets AS t", "WHERE t.id = ?") );
		values.add(Long.valueOf(ticketId));

		sql.prepared(query.toString(), values, validUniqueResultHandler(toTicketHandler(handler)));

	}

	private Handler<Either<String, JsonObject>> toTicketHandler(Handler<Either<String, Ticket>> handler)
	{
		return this.toTicketHandler(handler, null);
	}

	private Handler<Either<String, JsonObject>> toTicketHandler(Handler<Either<String, Ticket>> handler,
																JsonArray additionalAttachments) {
		return result -> {
			if (result.isLeft()) {
				handler.handle(new Either.Left<String, Ticket>(result.left().getValue()));
			} else {
				JsonObject sqlTicket = result.right().getValue();

				Ticket ticket = new Ticket(sqlTicket.getInteger("id"));
				ticket.status = TicketStatus.fromStatus(sqlTicket.getInteger("status"));
				ticket.subject = sqlTicket.getString("subject");
				ticket.description = sqlTicket.getString("description");
				ticket.category = sqlTicket.getString("category");
				ticket.schoolId = sqlTicket.getString("school_id");
				ticket.ownerId = sqlTicket.getString("owner_id", sqlTicket.getString("owner"));
				ticket.ownerName = sqlTicket.getString("owner_name");
				ticket.created = sqlTicket.getString("created");
				ticket.modified = sqlTicket.getString("modified");
				ticket.escalationStatus = sqlTicket.getInteger("escalation_status");
				ticket.escalationDate = sqlTicket.getString("escalation_date");
				ticket.issueUpdateDate = sqlTicket.getString("issue_update_date");
				ticket.locale = sqlTicket.getString("locale");

				JsonArray attachments = new JsonArray(sqlTicket.getString("attachments", "[]"));
				Map<Long, List<Attachment>> attachmentsByCommentId = new HashMap<>();

				for (int i = 0; i < attachments.size(); ++i) {
					JsonObject att = attachments.getJsonObject(i);
					String documentId = att.getString("document_id");
					String name = att.getString("name", "Attachment_" + documentId);
					Long commentId = att.getLong("comment_id");
					WorkspaceAttachment wa = new WorkspaceAttachment(null, name, documentId);
					ticket.attachments.add(wa);
					if (commentId != null) {
						attachmentsByCommentId.computeIfAbsent(commentId, k -> new ArrayList<>()).add(wa);
					}
				}

				if (additionalAttachments != null) {
					for (int i = 0; i < additionalAttachments.size(); ++i) {
						JsonObject att = additionalAttachments.getJsonObject(i);
						ticket.attachments.add(
								new WorkspaceAttachment(
										null,
										att.getString("name"),
										null,
										att.getInteger("size"),
										att.getString("id")
								)
						);
					}
				}

				JsonArray comments = new JsonArray(sqlTicket.getString("comments", "[]"));
				for (int i = 0; i < comments.size(); ++i) {
					JsonObject c = comments.getJsonObject(i);
					Comment comment = new Comment(c.getLong("id"), c.getString("content"),
							c.getString("owner_name"), c.getString("created"));
					List<Attachment> commentAtts = attachmentsByCommentId.get(comment.id.get());
					if (commentAtts != null) {
						comment.attachments = commentAtts;
					}
					ticket.comments.add(comment);
				}

				handler.handle(new Either.Right<String, Ticket>(ticket));
			}
		};
	}


	private void updateTicketAfterEscalation(String ticketId, EscalationStatus targetStatus,
			Issue issue, Number issueId, UserInfos user, Handler<Either<String, JsonObject>> handler) {

		// 1. Update escalation status
		String query = "UPDATE support.tickets"
				+ " SET escalation_status = ?, escalation_date = timezone('UTC', NOW())"
				+ " WHERE id = ?";

		JsonArray values = new JsonArray()
			.add(targetStatus.status())
			.add(parseId(ticketId));

		if(EscalationStatus.FAILED.equals(targetStatus) || EscalationStatus.NOT_DONE.equals(targetStatus)) {
			sql.prepared(query, values, validUniqueResultHandler(handler));
		}
		else {
			SqlStatementsBuilder statements = new SqlStatementsBuilder();
			statements.prepared(query, values);

			// 2. Upsert user
			statements.prepared(UPSERT_USER_QUERY, new JsonArray().add(user.getUserId()).add(user.getUsername()));

			// 3. Insert bug tracker issue in ENT, so that local administrators can see it
			String insertQuery = "INSERT INTO support.bug_tracker_issues(id, ticket_id, content, bugtracker, owner)"
					+ " VALUES(?, ?, ?::JSON, ?, ?)"
					+ " ON CONFLICT ON CONSTRAINT bug_tracker_issues_pkey"
					+ " DO UPDATE"
					+ " SET content = excluded.content";

			JsonArray insertValues = new JsonArray().add(issueId)
					.add(parseId(ticketId))
					.add(issue.getContent())
					.add(bugTrackerType.name())
					.add(user.getUserId());

			statements.prepared(insertQuery, insertValues);

			// 4. Insert attachment (document from workspace) metadata
			if(issue != null) {
				this.insertIssueAttachments(new Id<Issue, Number>(issueId), issue.attachments, statements);
			}

			sql.transaction(statements.build(), validUniqueResultHandler(1, handler));
		}

	}

	/**
	 * @inheritDoc
	 */
	@Override
	public void endSuccessfulEscalation(String ticketId, Issue issue, Number issueId,
			UserInfos user, Handler<Either<String, JsonObject>> handler) {

		this.updateTicketAfterEscalation(ticketId, EscalationStatus.SUCCESSFUL, issue, issueId, user, handler);
	}

	@Override
	public void endFailedEscalation(String ticketId, UserInfos user, Handler<Either<String, JsonObject>> handler) {
		this.updateTicketAfterEscalation(ticketId, EscalationStatus.FAILED, null, null, user, handler);
	}

	/**
	 * End escalation in "In progress" state. Used for asynchronous bug trackers
	 */
	@Override
	public void endInProgressEscalation(String ticketId, UserInfos user, Handler<Either<String, JsonObject>> handler) {
		JsonObject issue = new JsonObject()
			.put("issue",new JsonObject()
				.put("date",new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS").format(new Date()))
				.put("id_ent",ticketId));

		Number issueId = 0;
		try {
			// use ticket id as issue id in database
			issueId = Integer.parseInt(ticketId);
		} catch (NumberFormatException e) {
			log.error("Invalid id_ent, saving issue with id 0");
		}
		this.updateTicketAfterEscalation(ticketId, EscalationStatus.SUCCESSFUL, new Issue(issueId.longValue(), issue), issueId, user, handler);
	}

    @Override
    public void endInProgressEscalationAsync(String ticketId, UserInfos user, JsonObject issueJira, Handler<Either<String, JsonObject>> handler) {

		JsonObject issue = new JsonObject();

		if(issueJira != null && !issueJira.isEmpty() && issueJira.containsKey("id_iws")) {
            issueJira.put(JiraTicket.ID, issueJira.getString("id_iws"));
            issue = new JsonObject()
                    .put(JiraTicket.ISSUE, issueJira);

        } else {
            issue = new JsonObject()
                    .put(JiraTicket.ISSUE, new JsonObject()
                            .put(JiraTicket.ID, issueJira.getString(JiraTicket.ID_JIRA_FIELD))
                            .put(JiraTicket.STATUS, issueJira.getString(JiraTicket.STATUS_JIRA_FIELD))
                            .put(JiraTicket.DATE, DateHelper.convertDateFormat())
                            .put(JiraTicket.ID_ENT, ticketId));
        }

		Number issueId = 0;
		try {
			// use ticket id as issue id in database
			issueId = Integer.parseInt(ticketId);
		} catch (NumberFormatException e) {
			String message = String.format("[Support@%s::endInProgressEscalationAsync] Support : Invalid id_ent, saving issue with id 0 : %s",
					this.getClass().getSimpleName(), e.getMessage());
			log.error(message);
		}
		this.updateTicketAfterEscalation(ticketId, EscalationStatus.SUCCESSFUL, new Issue(issueId.longValue(), issue), issueId, user, handler);
    }

	@Override
	public void updateIssue(Number issueId, Issue content, Handler<Either<String, String>> handler) {
		StringBuilder query = new StringBuilder();
		JsonArray values = new JsonArray();

		// WITH clause to RETURN previous status_id
		query.append("WITH old_issue AS (")
			.append(" SELECT content").append(bugTrackerType.getStatusIdFromPostgresqlJson()).append(" AS status_id")
			.append(" FROM support.bug_tracker_issues")
			.append(" WHERE id = ? AND bugtracker = ?)");
		values.add(issueId).add(bugTrackerType.name());

		query.append(" UPDATE support.bug_tracker_issues")
			.append(" SET id = ?, content = ?::JSON, modified = timezone('UTC', NOW())")
			.append(" WHERE id = ? AND bugtracker = ?")
			.append(" RETURNING (SELECT status_id FROM old_issue)");

		values.add(content.id.get()).add(content.getContent().toString())
			.add(issueId).add(bugTrackerType.name());

		sql.prepared(query.toString(), values, validUniqueResultHandler(new Handler<Either<String, JsonObject>>()
		{
			@Override
			public void handle(Either<String, JsonObject> res)
			{
				if(res.isLeft())
					handler.handle(new Either.Left<String, String>(res.left().getValue()));
				else
					handler.handle(new Either.Right<String, String>(res.right().getValue().getString("status_id", "-1")));
			}
		}));
	}

	@Override
	public void getLastIssuesUpdate(Handler<Either<String, String>> handler)
	{
		String updatedExtract = bugTrackerType.getLastIssueUpdateFromPostgresqlJson();
		String createdExtract = bugTrackerType.getIssueCreationFromPostgresqlJson();

		String query = "SELECT max(content"
				+ updatedExtract
				+ ") AS last_update FROM support.bug_tracker_issues"
				+ " WHERE bugtracker = '" + bugTrackerType.name() + "'";

		if(createdExtract != null)
		{
			// Dans le cas où la routine de mise à jour plante, mais qu'une issue a été créée entre le plantage et le redémarrage du serveur,
			// ceci évite de se baser sur la date de l'issue récemment créée et de perdre les mises à jour des autres tickets que la toutine
			// n'a pas pu répliquer.
			// TODO: Stocker explicitement une date de màj côté ENT pour aussi supporter les tickets créés avec plusieurs commentaires
			// dont la date d'enregistrement ferait que la date updated soit différente de created
			query += " AND content" + updatedExtract + " != content" + createdExtract;
		}

		sql.raw(query, validResultHandler(new Handler<Either<String, JsonArray>>()
		{
			@Override
			public void handle(Either<String, JsonArray> res)
			{
				if(res.isLeft())
					handler.handle(new Either.Left<String, String>(res.left().getValue()));
				else
				{
					JsonObject r = res.right().getValue().getJsonObject(0);
					handler.handle(new Either.Right<String, String>(r != null ? r.getString("last_update") : null));
				}
			}
		}));
	}

	/**
	 * @inheritDoc
	 */
	@Override
	public void listExistingIssues(Number[] issueIds, Handler<Either<String, List<Issue>>> handler) {
		/* Return for instance :
			[ { "attachment_ids": "[]", "id": 2836 },
			  { "attachment_ids": "[931, 932, 933, 934, 935, 937, 936]", "id": 2876 } ]
		 */
		StringBuilder query = new StringBuilder("SELECT i.id,")
			.append(" i.content").append(bugTrackerType.getLastIssueUpdateFromPostgresqlJson()).append(" AS last_update, ")
			.append(" CASE WHEN COUNT(a.id) = 0 THEN '[]'")
			.append(" ELSE json_agg(a.id)")
			.append(" END AS attachment_ids");

		query.append(" FROM support.bug_tracker_issues AS i")
			.append(" LEFT JOIN support.bug_tracker_attachments AS a")
			.append(" ON a.issue_id = i.id AND a.bugtracker = i.bugtracker");

		query.append(" WHERE i.bugtracker = ? ");

		JsonArray values = new JsonArray();
		values.add(bugTrackerType.name());

		if(issueIds != null && issueIds.length>0) {
			query.append(" AND i.id IN (");
			for (Number id : issueIds) {
				query.append("?,");
				values.add(id);
			}
			query.deleteCharAt(query.length() - 1);
			query.append(")");
		}

		query.append(" GROUP BY i.id, last_update");
		sql.prepared(query.toString(), values, validResultHandler(new Handler<Either<String, JsonArray>>()
		{
			@Override
			public void handle(Either<String, JsonArray> res)
			{
				if(res.isLeft())
					handler.handle(new Either.Left<String, List<Issue>>(res.left().getValue()));
				else
				{
					JsonArray resArr = res.right().getValue();
					List<Issue> existing = new ArrayList<Issue>(resArr.size());
					for(int i = 0; i < resArr.size(); ++i)
					{
						Issue e = new Issue(new Long(resArr.getJsonObject(i).getNumber("id").longValue()));
						e.lastUpdate = resArr.getJsonObject(i).getString("last_update");

						JsonArray attIds = new JsonArray(resArr.getJsonObject(i).getString("attachment_ids"));
						for(int j = 0; j < attIds.size(); ++j)
							e.attachments.add(new Attachment(new Long(attIds.getNumber(j).longValue()), null));
						existing.add(e);
					}
					handler.handle(new Either.Right<String, List<Issue>>(existing));
				}
			}
		}));
	}

	@Override
	public void getIssue(String ticketId, Handler<Either<String, Issue>> handler) {
		/* Field "attachments" will contain for instance :
		 *  [{"id":931,"document_id":null,"gridfs_id":"13237cd7-9567-4810-a85e-39414093e3b5"},
			 {"id":932,"document_id":null,"gridfs_id":"17223f70-d9a8-4983-92b1-d867fc881d44"},
			 {"id":933,"document_id":"c7b27108-8715-40e1-a32f-e90828857c35","gridfs_id":null}]
		 */
		StringBuilder query = new StringBuilder("SELECT i.id, i.content, i.bugtracker,")
			.append(" CASE WHEN COUNT(a.id) = 0 THEN '[]'")
			.append(" ELSE json_agg((a.*))")
			.append(" END AS attachments")
			.append(" FROM support.bug_tracker_issues AS i")
			.append(" LEFT JOIN support.bug_tracker_attachments AS a ON i.id = a.issue_id AND i.bugtracker = a.bugtracker")
			.append(" WHERE i.ticket_id = ?")
			.append(" GROUP BY i.id, i.bugtracker");
		JsonArray values = new JsonArray().add(parseId(ticketId));

		sql.prepared(query.toString(), values, validUniqueResultHandler(this.toIssueHandler(handler)));
	}

	private Handler<Either<String, JsonObject>> toIssueHandler(Handler<Either<String, Issue>> handler)
	{
		return new Handler<Either<String, JsonObject>>()
		{
			@Override
			public void handle(Either<String, JsonObject> result)
			{
				if(result.isLeft() == true)
					handler.handle(new Either.Left<String, Issue>(result.left().getValue()));
				else
				{
					JsonObject sqlIssue = result.right().getValue();
					Long id = sqlIssue.getLong("id");
					if(id == null)
					{
						handler.handle(new Either.Left<String, Issue>("No issue found"));
						return;
					}

					String content = sqlIssue.getString("content");
					Issue issue = new Issue(id, content == null ? null : new JsonObject(content));

					JsonArray attachments = new JsonArray(sqlIssue.getString("attachments", "[]"));
					for(int i = 0; i < attachments.size(); ++i)
					{
						JsonObject a = attachments.getJsonObject(i);
						issue.attachments.add(new Attachment(a.getLong("id"), a.getString("name"), null, a.getInteger("size"), a.getString("created"), a.getString("document_id"), a.getString("gridfs_id")));
					}

					handler.handle(new Either.Right<String, Issue>(issue));
				}
			}
		};
	}

	@Override
	public void getIssueAttachmentName(Id<Ticket, ?> ticketId, String gridfsId, Handler<Either<String, JsonObject>> handler) {
		String query = "SELECT a.name FROM support.bug_tracker_attachments a " +
										"RIGHT JOIN support.bug_tracker_issues i ON (i.bugtracker = a.bugtracker AND i.id = a.issue_id) " +
										"WHERE a.gridfs_id = ? AND i.ticket_id = ?";
		JsonArray values = new JsonArray().add(gridfsId).add(ticketId.get());
		sql.prepared(query, values, validUniqueResultHandler(handler));
	};

	@Override
	public void insertIssueAttachment(Id<Issue, ? extends Number> issueId, Attachment attachment, Handler<Either<String, Void>> handler)
	{
		List<Attachment> atts = new ArrayList<Attachment>();
		atts.add(attachment);
		this.insertIssueAttachments(issueId, atts, handler);
	}

	@Override
	public void insertIssueAttachments(Id<Issue, ? extends Number> issueId, List<Attachment> attachments, Handler<Either<String, Void>> handler)
	{
		SqlStatementsBuilder statements = new SqlStatementsBuilder();
		this.insertIssueAttachments(issueId, attachments, statements);
		sql.transaction(statements.build(), new Handler<Message<JsonObject>>()
		{
			@Override
			public void handle(Message<JsonObject> result)
			{
				if("ok".equals(result.body().getString("status")))
					handler.handle(new Either.Right<String, Void>(null));
				else
					handler.handle(new Either.Left<String, Void>(result.body().getString("error", result.body().getString("message"))));
			}
		});
	}

	private void insertIssueAttachments(Id<Issue, ? extends Number> issueId, List<Attachment> attachments, SqlStatementsBuilder statements)
	{
		if((issueId != null && issueId.get() != null) && attachments != null)
		{
			// Old "doc" I'm too scared to remove (:
			/*
			 * Example of "attachments" array with one attachment :
			 *
				"attachments":[
					{
						"id": 784,
						"filename": "test_pj.png",
						"filesize": 118639,
						"content_type": "image/png",
						"description": "descriptionpj",
						"content_url": "http: //support.web-education.net/attachments/download/784/test_pj.png"
					}
				]
			 */
			StringBuilder attachmentsQuery = new StringBuilder();
			attachmentsQuery.append("SELECT ");

			JsonArray attachmentsValues = new fr.wseduc.webutils.collections.JsonArray();

			for (Attachment attachment : attachments)
			{
				if(attachment.bugTrackerId == null)
					continue;
				Long attachmentIdInBugTracker = new Long(attachment.bugTrackerId);

				String docOrFsId = null;
				if(attachment.documentId != null)
				{
					attachmentsQuery.append("support.merge_attachment_bydoc(?, ?, ?, ?, ?, ?),");
					docOrFsId = attachment.documentId;
				}
				else if(attachment.fileSystemId != null)
				{
					attachmentsQuery.append("support.merge_attachment_bygridfs(?, ?, ?, ?, ?, ?),");
					docOrFsId = attachment.fileSystemId;
				}
				else
					continue;

				attachmentsValues.add(attachmentIdInBugTracker)
					.add(issueId.get())
					.add(bugTrackerType.name())
					.add(docOrFsId)
					.add(attachment.name)
					.add(attachment.size);
			}
			// remove trailing comma
			attachmentsQuery.deleteCharAt(attachmentsQuery.length() - 1);

			if(attachmentsValues.size() > 0)
				statements.prepared(attachmentsQuery.toString(), attachmentsValues);
		}
	}

    /**
     * Increase the event_count field of ticket table. It means an update has been done.
     *
     * @param ticketId
     * @param handler
     */
    public void updateEventCount(String ticketId, Handler<Either<String, Void>> handler) {
        String query = "UPDATE support.tickets"
                + " SET event_count = event_count + 1 "
                + " WHERE id = ?";

        JsonArray values = new JsonArray()
                .add(parseId(ticketId));

        sql.prepared(query, values, validUniqueResultHandler(new Handler<Either<String, JsonObject>>()
		{
			@Override
			public void handle(Either<String, JsonObject> res)
			{
				if(res.isLeft())
					handler.handle(new Either.Left<String, Void>(res.left().getValue()));
				else
					handler.handle(new Either.Right<String ,Void>(null));
			}
		}));
    }

    /**
     * Updating mass modification of tickets status
     *
     * @param newStatus : new status of tickets
     * @param idList    : list of the ids that will be modified
     * @param handler
     */
    public void updateTicketStatus(Integer newStatus, List<Integer> idList, Handler<Either<String, JsonObject>> handler) {
        StringBuilder query = new StringBuilder();
        query.append("UPDATE support.tickets");
        query.append(" SET status = ?, event_count = event_count + 1 ");
        query.append(" WHERE id in ( ");

        JsonArray values = new JsonArray();
        values.add(newStatus);

        for (Integer id : idList) {
            query.append("?,");
            values.add(id);
        }
        query.deleteCharAt(query.length() - 1);
        query.append(")");

        sql.prepared(query.toString(), values, validUniqueResultHandler(handler));
    }


    /**
     * Aim to convert listEvents in Future behaviour
     *
     * @param ticketId : ticket id from which we want to list the history
     */
    @Override
    public Future<List<Event>> getlistEvents(String ticketId) {
        Promise<List<Event>> promise = Promise.promise();
        String query = "SELECT username, event, th.status, event_date, user_id, event_type, t.school_id FROM support.tickets_histo th " +
                " left outer join support.users u on u.id = th.user_id " +
                " left outer join support.tickets t on th.ticket_id = t.id" +
                " WHERE ticket_id = ? ";
        JsonArray values = new JsonArray().add(parseId(ticketId));
        String errorMessage = String.format("[Support@%s::listEvent] Fail to list event", this.getClass().getSimpleName());
        sql.prepared(query, values, SqlResult.validResultHandler(IModelHelper.sqlResultToIModel(promise, Event.class, errorMessage)));
        return promise.future();
    }

    /**
     * @param issueId : bug tracker number from which we want the linked ticket
     * @param handler
     */
    public void getTicketFromIssueId(String issueId, String bugtracker, Handler<Either<String, Ticket>> handler) {
        String query = "SELECT t.* " +
                " from support.tickets t" +
                " inner join support.bug_tracker_issues bti on bti.ticket_id = t.id" +
                " WHERE bti.id = ? AND bti.bugtracker = ?";
        JsonArray values = new JsonArray().add(parseId(issueId)).add(bugtracker);
        sql.prepared(query, values, validUniqueResultHandler(toTicketHandler(handler)));
    }

    /**
     * Updates the ticket table, sets the issueUpdateDate field to the last update date managed
     *
     * @param ticketId
     * @param updateDate
     */
    public void updateTicketIssueUpdateDateAndStatus(Long ticketId, String updateDate, Long status, Handler<Either<String, Void>> handler){
        String query = "update support.tickets set issue_update_date = to_timestamp(?,?)::timestamp, status = ?, "+
			" modified = timezone('UTC', NOW()), event_count = event_count + 1 "+
			" where id = ? ";
        JsonArray values = new JsonArray();
        final DateFormat df = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'");
        df.setTimeZone(TimeZone.getTimeZone("GMT"));
        Date d = null;
        try {
            d = df.parse(updateDate);
        } catch (ParseException e) {
            e.printStackTrace();
        }
        Format formatter = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");

        values.add(formatter.format(d));
        values.add("YYYY-MM-dd HH24:MI:SS");
        values.add(status);
        values.add(ticketId);

        sql.prepared(query, values, validUniqueResultHandler(new Handler<Either<String, JsonObject>>()
		{
			@Override
			public void handle(Either<String, JsonObject> res)
			{
				if(res.isLeft())
					handler.handle(new Either.Left<String, Void>(res.left().getValue()));
				else
					handler.handle(new Either.Right<String, Void>(null));
			}
		}));
    }

    /**
	 * @param ticketId  : id of the ticket historized
	 * @param event     : description of the event
	 * @param status    : status after the event
	 * @param userid    : user that made de creation / modification
	 * @param histoType 1 : new ticket /
	 *                  2 : ticket updated /
	 *                  3 : new comment /
	 *                  4 : ticket escalated to bug-tracker /
	 *                  5 : new comment from bug-tracker /
	 *                  6 : bug-tracker updated.
	 * @param handler
	 */
    public void createTicketHisto(String ticketId, String event, int status, String userid, TicketHisto histoType, Handler<Either<String, Void>> handler) {
        String query = "INSERT INTO support.tickets_histo( ticket_id, event, status, user_id, event_type) "
                + " values( ?, ?, ?, ?, ? )";

        JsonArray values = new fr.wseduc.webutils.collections.JsonArray()
                .add(parseId(ticketId))
                .add(event)
                .add(status)
                .add(userid)
                .add(histoType.eventType());

        sql.prepared(query, values, validUniqueResultHandler(new Handler<Either<String, JsonObject>>()
		{
			@Override
			public void handle(Either<String, JsonObject> res)
			{
				if(res.isLeft())
					handler.handle(new Either.Left<String, Void>(res.left().getValue()));
				else
					handler.handle(new Either.Right<String ,Void>(null));
			}
		}));
    }

	/**
	 * @param ticketId  : id of the ticket historized
	 * @param comment   : the comment (including event comment)
	 * @param status    : status after the event
	 * @param userId    : user that made de creation / modification
	 * @param histoType 1 : new ticket /
	 *                  2 : ticket updated /
	 *                  3 : new comment /
	 *                  4 : ticket escalated to bug-tracker /
	 *                  5 : new comment from bug-tracker /
	 *                  6 : bug-tracker updated.
	 * @param handler
	 */
	public void createTicketHistoZendesk(String ticketId, ZendeskComment comment, int status, String userId, TicketHisto histoType, Handler<Either<String, Void>> handler) {
		// First we are checking if there is already a similar entry in the tickets_histo table
		// If there is, it means that the comment has already been added (this is done to avoid duplicates)
		// Duplicates can happen if the comment as already been added using manual refresh and when the synchronisation runs afterward

		// SELECT 1 simply returns 1 if the entry exists: it's an optimized way to check for existence
		String selectQuery = "SELECT 1 FROM support.tickets_histo " + "WHERE ticket_id = ? AND event = ? AND event_date = ? AND event_type = ?";
		JsonArray selectValues = new JsonArray()
				.add(parseId(ticketId))
				.add(comment.content)
				.add(comment.created)
				.add(histoType.eventType());

		sql.prepared(selectQuery, selectValues, validUniqueResultHandler(res -> {
			if (res.isRight() && !res.right().getValue().isEmpty()) {
				handler.handle(new Either.Right<>(null));
			} else {
				// If there is no similar entry, we proceed to insert the new comment
				String insertQuery = "INSERT INTO support.tickets_histo(ticket_id, event, event_date, status, user_id, event_type) "
						+ "VALUES(?, ?, ?, ?, ?, ?)";
				JsonArray insertValues = new JsonArray()
						.add(parseId(ticketId))
						.add(comment.content)
						.add(comment.created)
						.add(status)
						.add(userId)
						.add(histoType.eventType());

				sql.prepared(insertQuery, insertValues, validUniqueResultHandler(insertRes -> {
					if (insertRes.isLeft()) {
						handler.handle(new Either.Left<>(insertRes.left().getValue()));
					} else {
						handler.handle(new Either.Right<>(null));
					}
				}));
			}
		}));
	}

	public Future<Long> getLastSynchroEpoch()
	{
		Promise<Long> promise = Promise.promise();

		String query = "SELECT last_synchro_epoch AS last_update FROM support.synchro"
						+ " WHERE bugtracker = '" + bugTrackerType.name() + "'";

		sql.raw(query, validResultHandler(new Handler<Either<String, JsonArray>>()
		{
			@Override
			public void handle(Either<String, JsonArray> res)
			{
				if(res.isLeft())
					promise.fail(res.left().getValue());
				else
				{
					JsonArray r = res.right().getValue();
					if(r.size() > 0)
					{
						JsonObject rr = r.getJsonObject(0);
						promise.complete(r != null ? rr.getLong("last_update") : null);
					}
					else
						promise.complete(null);
				}
			}
		}));

		return promise.future();
	}
	public Future<Void> setLastSynchroEpoch(Long epoch)
	{
		Promise<Void> promise = Promise.promise();

		String query = "INSERT INTO support.synchro(bugtracker, last_synchro_epoch) " +
						"VALUES(?, ?) " +
						"ON CONFLICT (bugtracker) DO UPDATE SET last_synchro_epoch = EXCLUDED.last_synchro_epoch";

		JsonArray values = new JsonArray().add(bugTrackerType.name()).add(epoch);
		sql.prepared(query, values, validUniqueResultHandler(new Handler<Either<String, JsonObject>>()
		{
			@Override
			public void handle(Either<String, JsonObject> res)
			{
				if(res.isLeft())
					promise.fail(res.left().getValue());
				else
					promise.complete(null);
			}
		}));

		return promise.future();
	}

    @Override
    public Future<Void> updateTicketAssignee(String ticketId, String assigneeId, String assigneeName, UserInfos user,
                                             String histoEvent, int status) {
        SqlStatementsBuilder s = new SqlStatementsBuilder();
        s.prepared(UPSERT_USER_QUERY, new JsonArray().add(user.getUserId()).add(user.getUsername()));

        if (assigneeId == null) {
            s.prepared("DELETE FROM support.tickets_assignees WHERE ticket_id = ?",
                    new JsonArray().add(parseId(ticketId)));
        } else {
            // The assignee may never have used the support app: the ticket detail needs their name.
            s.prepared(UPSERT_USER_QUERY, new JsonArray().add(assigneeId).add(assigneeName));
            s.prepared("INSERT INTO support.tickets_assignees (ticket_id, user_id) VALUES (?, ?)" +
                            " ON CONFLICT (ticket_id) DO UPDATE SET user_id = EXCLUDED.user_id",
                    new JsonArray().add(parseId(ticketId)).add(assigneeId));
        }

        s.prepared("INSERT INTO support.tickets_histo (ticket_id, event, status, user_id, event_type) VALUES (?, ?, ?, ?, ?)",
                new JsonArray().add(parseId(ticketId)).add(histoEvent).add(status).add(user.getUserId())
                        .add(TicketHisto.ASSIGNED.eventType()));

        Promise<Void> promise = Promise.promise();
        sql.transaction(s.build(), SqlResult.validResultsHandler(result -> {
            if (result.isLeft()) {
                promise.fail(result.left().getValue());
            } else {
                promise.complete();
            }
        }));
        return promise.future();
    }

    /**
     * @param idList : list of ticket ids I want to retrieve
     * @return {@link Future} of {@link JsonArray}
     **/
    @Override
    public Future<JsonArray> getTicketsFromListId(List<String> idList) {
        Promise<JsonArray> promise = Promise.promise();
        String query = "SELECT * FROM support.tickets" +
                " WHERE id IN " + Sql.listPrepared(idList);
        JsonArray values = new JsonArray(idList);
        sql.prepared(query, values, validResultHandler(PromiseHelper.handler(promise)));
        return promise.future();
    }

    /**
     * @param user     : used to get user structures
     * @param schoolId : id the structure you want to count
     * @return {@link Future} of {@link JsonObject}
     **/
    @Override
    public Future<JsonObject> countTickets(UserInfos user, JsonObject schoolId) {
        Promise<JsonObject> promise = Promise.promise();

        StringBuilder query = new StringBuilder();
        query.append("SELECT COUNT(*) FROM support.tickets WHERE school_id IN ");
        JsonArray values = new JsonArray();

        JsonArray structureIds = schoolId.getJsonArray(JiraTicket.STRUCTUREIDS);

        if (structureIds == null) {
            query.append(Sql.listPrepared(user.getStructures()));
            values.addAll(new JsonArray(user.getStructures()));
        } else {
            List<String> listIdStructure = structureIds.stream()
                    .filter(String.class::isInstance)
                    .map(Object::toString)
                    .collect(Collectors.toList());
            query.append(Sql.listPrepared(listIdStructure));
            values.addAll(new JsonArray(listIdStructure));
        }

        sql.prepared(query.toString(), values, validUniqueResultHandler(PromiseHelper.handler(promise)));

        return promise.future();
    }

    /**
     * @param user : used to get user structures
     * @return {@link Future} of {@link JsonArray}
     **/
    @Override
    public Future<List<TicketModel>> getUserTickets(UserInfos user) {
        Promise<List<TicketModel>> promise = Promise.promise();
        JsonArray values = new JsonArray();
        Function adminLocal = user.getFunctions().get(DefaultFunctions.ADMIN_LOCAL);
        StringBuilder query = new StringBuilder();
        query.append("SELECT * FROM support.tickets WHERE school_id IN ");
        if (adminLocal != null) {
            List<String> scopesList = adminLocal.getScope();
            if (scopesList != null && !scopesList.isEmpty()) {
                query.append(Sql.listPrepared(scopesList));
                values.addAll(new JsonArray(scopesList));
            }
        } else {
            query.append(Sql.listPrepared(user.getStructures()));
            values.addAll(new JsonArray(user.getStructures()));
        }
        query.append(" ORDER BY tickets.id");
        String errorMessage = String.format("[Support@%s::getUserTickets] Fail to get user tickets", this.getClass().getSimpleName());
        sql.prepared(query.toString(), values, SqlResult.validResultHandler(IModelHelper.sqlResultToIModel(promise, TicketModel.class, errorMessage)));

        return promise.future();
    }

    /**
     * @param idList : list of structure ids I want to retrieve
     * @return {@link Future} of {@link JsonArray}
     **/
    @Override
    public Future<JsonArray> getTicketsFromStructureIds(JsonObject idList) {
        Promise<JsonArray> promise = Promise.promise();
        StringBuilder query = new StringBuilder();
        List<String> listIdStructure = idList.getJsonArray(JiraTicket.STRUCTUREIDS)
                .stream()
                .filter(String.class::isInstance)
                .map(Object::toString)
                .collect(Collectors.toList());
        if (listIdStructure != null && !listIdStructure.isEmpty()) {
            query.append("SELECT * FROM support.tickets WHERE school_id IN " + Sql.listPrepared(listIdStructure)
                    + " ORDER BY tickets.id");
        }
        JsonArray values = idList.getJsonArray(JiraTicket.STRUCTUREIDS);
        sql.prepared(query.toString(), values, validResultHandler(PromiseHelper.handler(promise)));
        return promise.future();
    }

    @Override
    public Future<List<String>> listTicketsOwnerIds(List<String> structureIds) {
        Promise<JsonArray> promiseRequest = Promise.promise();
        Promise<List<String>> promise = Promise.promise();
        StringBuilder query = new StringBuilder();
        if (structureIds != null && !structureIds.isEmpty())
            query.append("SELECT DISTINCT owner FROM support.tickets WHERE school_id IN ")
                    .append(Sql.listPrepared(structureIds));

        JsonArray params = structureIds != null ? new JsonArray(structureIds) : new JsonArray();

        sql.prepared(query.toString(), params, validResultHandler(PromiseHelper.handler(promiseRequest,
                "Fail to get owners from tickets")));

        promiseRequest.future()
                .onFailure(promise::fail)
                .onSuccess(tickets ->
                        promise.complete(
                                tickets.stream()
                                        .filter(JsonObject.class::isInstance)
                                        .map(JsonObject.class::cast)
                                        .map(ticket -> ticket.getString(JiraTicket.OWNER))
                                        .collect(Collectors.toList())
                        )
                );

        return promise.future();
    }

	@Override
	public Future<JsonArray> listAllWithoutCategoryLabel() {
		Promise<JsonArray> promise = Promise.promise();

		String query = "SELECT * FROM support.tickets WHERE category_label IS NULL;";

		String errorMessage = "[Support@TicketServiceSqlImpl::listAllWithoutCategoryLabel] Fail list tickets without category_label : ";
		sql.prepared(query, new JsonArray(), validResultHandler(PromiseHelper.handler(promise, errorMessage)));

		return promise.future();
	}

	@Override
	public Future<Integer> updateAllTicketsWithoutCategoryLabel(Map<Integer, String> idCategoryLabelMap) {
		Promise<Integer> promise = Promise.promise();

		List<TransactionElement> transactionElements = new ArrayList<>();

		String query = "UPDATE support.tickets SET category_label = ? WHERE id = ?;";

		idCategoryLabelMap.forEach((id, categoryLabel) -> {
			JsonArray params = new JsonArray().add(categoryLabel).add(id);
			transactionElements.add(new TransactionElement(query, params));
		});

		String errorMessage = "[Support@TicketServiceSqlImpl::updateAllTicketsWithoutCategoryLabel] Fail to update tickets without category_label : ";
		TransactionHelper.executeTransactionAndGetJsonObjectResults(transactionElements, errorMessage)
			.onSuccess(result -> promise.complete(transactionElements.size()))
			.onFailure(err -> promise.fail(err.getMessage()));

		return promise.future();
	}
}
