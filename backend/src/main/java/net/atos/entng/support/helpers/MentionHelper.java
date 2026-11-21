package net.atos.entng.support.helpers;

import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;

import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Set;

public class MentionHelper {

    private MentionHelper() {
        throw new IllegalStateException("Utility class");
    }

    /**
     * Keeps the mentioned users who are local admins of the ticket's school, except the comment author:
     * any other id sent by the client is ignored.
     *
     * @param mentions     ids sent by the client
     * @param ticketAdmins local admins of the ticket's school, as returned by the directory (objects with an "id")
     * @param authorId     id of the comment author
     */
    public static Set<String> getMentionedAdminIds(JsonArray mentions, JsonArray ticketAdmins, String authorId) {
        if (mentions == null || ticketAdmins == null) {
            return Collections.emptySet();
        }

        Set<String> adminIds = new HashSet<>();
        for (Object admin : ticketAdmins) {
            if (admin instanceof JsonObject) {
                adminIds.add(((JsonObject) admin).getString("id"));
            }
        }

        Set<String> mentionedAdminIds = new LinkedHashSet<>();
        for (Object mention : mentions) {
            if (mention instanceof String && adminIds.contains(mention) && !mention.equals(authorId)) {
                mentionedAdminIds.add((String) mention);
            }
        }
        return mentionedAdminIds;
    }
}
