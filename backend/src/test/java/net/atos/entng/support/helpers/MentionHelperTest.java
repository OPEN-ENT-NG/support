package net.atos.entng.support.helpers;

import io.vertx.core.json.JsonArray;
import io.vertx.core.json.JsonObject;
import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class MentionHelperTest {

    private static final String AUTHOR_ID = "author";

    private static JsonArray admins(String... ids) {
        JsonArray admins = new JsonArray();
        for (String id : ids) {
            admins.add(new JsonObject().put("id", id).put("username", "Admin " + id));
        }
        return admins;
    }

    @Test
    public void keepsTheMentionedAdminsOfTheTicket() {
        JsonArray mentions = new JsonArray().add("adml-1").add("adml-2");

        assertEquals(new HashSet<>(Arrays.asList("adml-1", "adml-2")),
                MentionHelper.getMentionedAdminIds(mentions, admins("adml-1", "adml-2", "adml-3"), AUTHOR_ID));
    }

    @Test
    public void ignoresIdsThatAreNotAdminsOfTheTicket() {
        JsonArray mentions = new JsonArray().add("adml-1").add("teacher").add(42);

        assertEquals(Collections.singleton("adml-1"),
                MentionHelper.getMentionedAdminIds(mentions, admins("adml-1"), AUTHOR_ID));
    }

    @Test
    public void ignoresTheCommentAuthor() {
        JsonArray mentions = new JsonArray().add(AUTHOR_ID).add("adml-1");

        assertEquals(Collections.singleton("adml-1"),
                MentionHelper.getMentionedAdminIds(mentions, admins(AUTHOR_ID, "adml-1"), AUTHOR_ID));
    }

    @Test
    public void returnsNothingWithoutMentionsOrAdmins() {
        assertTrue(MentionHelper.getMentionedAdminIds(null, admins("adml-1"), AUTHOR_ID).isEmpty());
        assertTrue(MentionHelper.getMentionedAdminIds(new JsonArray().add("adml-1"), null, AUTHOR_ID).isEmpty());
    }
}
