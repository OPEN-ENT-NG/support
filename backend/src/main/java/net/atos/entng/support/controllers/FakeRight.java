package net.atos.entng.support.controllers;

import fr.wseduc.rs.Get;
import fr.wseduc.security.SecuredAction;
import io.vertx.core.http.HttpServerRequest;
import net.atos.entng.support.constants.JiraTicket;
import org.entcore.common.controller.ControllerHelper;

public class FakeRight extends ControllerHelper {
    /** Workflow action names, as found in the user's authorized actions: "class|method" of the routes below. */
    public static final String MENTION_IN_COMMENT_ACTION = FakeRight.class.getName() + "|mentionInComment";
    public static final String ASSIGN_TICKET_ACTION = FakeRight.class.getName() + "|assignTicket";

    public FakeRight() {
        super();
    }

    private void notImplemented(HttpServerRequest request) {
        request.response().setStatusCode(501).end();
    }

    @Get("/rights/support/auto/open")
    @SecuredAction(JiraTicket.AUTO_OPEN_TICKET)
    public void autoOpenTicket(HttpServerRequest request) {
        notImplemented(request);
    }

    @Get("/rights/support/reopen/on/comment")
    @SecuredAction(JiraTicket.REOPEN_TICKET_ON_COMMENT)
    public void reopenTicketOnComment(HttpServerRequest request) {
        notImplemented(request);
    }

    @Get("/rights/support/ticket/mention")
    @SecuredAction(JiraTicket.MENTION_IN_COMMENT)
    public void mentionInComment(HttpServerRequest request) {
        notImplemented(request);
    }

    @Get("/rights/support/ticket/assign")
    @SecuredAction(JiraTicket.ASSIGN_TICKET)
    public void assignTicket(HttpServerRequest request) {
        notImplemented(request);
    }
}