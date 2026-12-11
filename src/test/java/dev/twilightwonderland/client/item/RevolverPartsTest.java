package dev.twilightwonderland.client.item;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class RevolverPartsTest {
    @Test
    void rodIsExportedOncePerWholeModelAndNeverBakedIntoAnAnimatedParent() throws IOException {
        JsonArray rod = model("revolver_parts/ejector_rod").getAsJsonArray("elements");
        assertFalse(rod.isEmpty());
        for (String name : new String[]{"revolver", "revolver_open", "revolver_tied", "revolver_tied_open"}) {
            JsonArray whole = model(name).getAsJsonObject("base").getAsJsonArray("elements");
            for (var piece : rod) {
                assertEquals(1, copies(whole, piece.getAsJsonObject(), name.endsWith("_open")), name);
            }
        }
        for (String name : new String[]{"body", "tied_body", "cylinder", "open_yoke", "hammer", "trigger"}) {
            JsonArray fixed = model("revolver_parts/" + name).getAsJsonArray("elements");
            for (var piece : rod) assertEquals(0, copies(fixed, piece.getAsJsonObject(), false), name);
        }
    }

    @Test
    void hammerAndTriggerAreExportedOncePerWholeModelAndExcludedFromBodies() throws IOException {
        for (String part : new String[]{"hammer", "trigger"}) {
            JsonArray pieces = model("revolver_parts/" + part).getAsJsonArray("elements");
            assertFalse(pieces.isEmpty(), part);
            for (String wholeName : new String[]{"revolver", "revolver_open", "revolver_tied", "revolver_tied_open"}) {
                JsonArray whole = model(wholeName).getAsJsonObject("base").getAsJsonArray("elements");
                for (var piece : pieces) {
                    assertEquals(1, copies(whole, piece.getAsJsonObject(), false), part + " in " + wholeName);
                }
            }
            for (String other : new String[]{"body", "tied_body", "cylinder", "open_yoke", "ejector_rod"}) {
                JsonArray mesh = model("revolver_parts/" + other).getAsJsonArray("elements");
                for (var piece : pieces) {
                    assertEquals(0, copies(mesh, piece.getAsJsonObject(), false), part + " in " + other);
                }
            }
        }
    }

    private static long copies(JsonArray mesh, JsonObject piece, boolean open) {
        int count = 0;
        for (JsonElement element : mesh) {
            JsonObject other = element.getAsJsonObject();
            if (other.get("faces").equals(piece.get("faces"))
                    && sameCorner(piece, other, "from", open) && sameCorner(piece, other, "to", open)) count++;
        }
        return count;
    }

    private static boolean sameCorner(JsonObject a, JsonObject b, String corner, boolean open) {
        var p = a.getAsJsonArray(corner);
        var q = b.getAsJsonArray(corner);
        return Math.abs(q.get(0).getAsDouble() - p.get(0).getAsDouble()) < 0.0001
                && Math.abs(q.get(1).getAsDouble() - p.get(1).getAsDouble() + (open ? 1.46 : 0)) < 0.0001
                && Math.abs(q.get(2).getAsDouble() - p.get(2).getAsDouble() + (open ? 2.98 : 0)) < 0.0001;
    }

    private static JsonObject model(String name) throws IOException {
        String path = "/assets/twilight_wonderland/models/item/" + name + ".json";
        try (var stream = RevolverPartsTest.class.getResourceAsStream(path)) {
            assertNotNull(stream, path);
            return JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }
}
