package dev.twilightwonderland.combat.lich;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.twilightwonderland.cognitive.LichCognitivePerception;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

final class LichPainterResourcesTest {
    private static final Path ASSETS = Path.of("src/main/resources/assets/twilight_wonderland");

    @Test
    void painterGeoHasSharedCrownAndRequiredBones() throws Exception {
        Path geoPath = ASSETS.resolve("geo/wonderland_lich_painter.geo.json");
        assertTrue(Files.exists(geoPath), "Missing Painter geo model");
        JsonObject root = JsonParser.parseString(Files.readString(geoPath)).getAsJsonObject();
        var bones = root.getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject().getAsJsonArray("bones");

        List<String> names = new java.util.ArrayList<>();
        int crownCubes = 0;
        for (var el : bones) {
            JsonObject b = el.getAsJsonObject();
            String name = b.get("name").getAsString();
            names.add(name);
            if ("crown".equals(name)) {
                crownCubes = b.getAsJsonArray("cubes").size();
            }
        }
        assertTrue(names.containsAll(List.of("root", "body_root", "torso", "head", "crown", "paintbrush", "palette")),
                "Missing required Painter bones: " + names);
        assertEquals(21, crownCubes, "Painter crown must preserve all 21 cubes from the Beast Lich crown");
    }

    @Test
    void painterAndBeastAnimationsContainAllCognitiveClips() throws Exception {
        JsonObject painterAnims = JsonParser.parseString(
                Files.readString(ASSETS.resolve("animations/wonderland_lich_painter.animation.json")))
                .getAsJsonObject().getAsJsonObject("animations");

        for (String clip : List.of(
                LichCognitivePerception.ANIM_IDLE,
                LichCognitivePerception.ANIM_PAINT,
                LichCognitivePerception.ANIM_SIDE_GLANCE,
                LichCognitivePerception.ANIM_STAGGER_KNEEL,
                LichCognitivePerception.ANIM_PHASE_ECHO,
                LichCognitivePerception.ANIM_GRAB_GAZE,
                LichCognitivePerception.ANIM_DEATH_KNEEL)) {
            assertTrue(painterAnims.has(clip), "Missing Painter animation clip: " + clip);
        }

        JsonObject beastAnims = JsonParser.parseString(
                Files.readString(ASSETS.resolve("animations/wonderland_lich.animation.json")))
                .getAsJsonObject().getAsJsonObject("animations");
        assertTrue(beastAnims.has(LichAction.AWAKEN_DRAW_SWORD.animationName),
                "Missing Beast Lich sword-draw clip: " + LichAction.AWAKEN_DRAW_SWORD.animationName);
    }

    @Test
    void texturesAndStudioBlockstatesExist() throws Exception {
        for (String rel : List.of(
                "textures/entity/wonderland_lich_painter.png",
                "textures/entity/wonderland_lich_flesh_face.png",
                "textures/block/lich_alice_naga_painting.png",
                "textures/block/lich_studio_props.png",
                "blockstates/lich_studio_anchor.json",
                "blockstates/lich_studio_easel.json",
                "blockstates/lich_studio_stool.json",
                "blockstates/lich_studio_sword.json",
                "blockstates/lich_chandelier.json",
                "models/block/lich_studio_easel_painting.json",
                "models/block/lich_studio_easel_toppled.json",
                "models/block/lich_studio_easel_revealed.json",
                "models/block/lich_chandelier_core_unlit.json",
                "models/block/lich_chandelier_sconce_unlit.json")) {
            Path p = ASSETS.resolve(rel);
            assertTrue(Files.exists(p) && Files.size(p) > 64, "Missing or empty asset: " + rel);
        }
    }
}
