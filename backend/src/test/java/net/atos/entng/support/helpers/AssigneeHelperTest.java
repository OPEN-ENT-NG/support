package net.atos.entng.support.helpers;

import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class AssigneeHelperTest {

    private static final JsonArray ADMINS = new JsonArray()
            .add(new JsonObject().put("id", "adml-1").put("username", "Hélène MARTIN"))
            .add("not an admin object")
            .add(new JsonObject().put("id", "adml-2").put("username", "Paul DURAND"));

    @Test
    public void findsTheAdminOfTheTicket() {
        assertEquals("Paul DURAND", AssigneeHelper.findTicketAdmin(ADMINS, "adml-2").getString("username"));
    }

    @Test
    public void refusesAUserWhoIsNotAnAdminOfTheTicket() {
        assertNull(AssigneeHelper.findTicketAdmin(ADMINS, "teacher-1"));
    }

    @Test
    public void refusesWhenTheIdOrTheAdminsAreMissing() {
        assertNull(AssigneeHelper.findTicketAdmin(ADMINS, null));
        assertNull(AssigneeHelper.findTicketAdmin(null, "adml-1"));
    }
}
