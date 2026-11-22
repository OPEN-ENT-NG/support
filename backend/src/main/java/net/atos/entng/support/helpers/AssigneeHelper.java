package net.atos.entng.support.helpers;

import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;

public class AssigneeHelper {

    private AssigneeHelper() {
        throw new IllegalStateException("Utility class");
    }

    /**
     * A ticket can only be assigned to a local admin of its school.
     *
     * @param ticketAdmins local admins of the ticket's school, as returned by the directory (objects with an "id")
     * @param userId       id of the user to assign the ticket to
     * @return the admin with this id, or null when the user is not one of the ticket's admins
     */
    public static JsonObject findTicketAdmin(JsonArray ticketAdmins, String userId) {
        if (ticketAdmins == null || userId == null) {
            return null;
        }
        for (Object admin : ticketAdmins) {
            if (admin instanceof JsonObject && userId.equals(((JsonObject) admin).getString("id"))) {
                return (JsonObject) admin;
            }
        }
        return null;
    }
}
