package dev.twilightwonderland.worldgen;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.narrative.WonderlandArchiveBooks;
import dev.twilightwonderland.narrative.WonderlandBiomeWhispers;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

final class DarkFairyTaleStructuresTest {
    private static final Path RESOURCES = Path.of("src/main/resources");

    @Test
    void localToWorldTransformMatchesCardinalFacings() {
        BlockPos anchor = new BlockPos(100, 31, -200);
        for (Direction facing : new Direction[]{Direction.NORTH, Direction.SOUTH, Direction.EAST, Direction.WEST}) {
            BlockPos forward = WonderlandStructureHelper.worldPos(anchor, facing, 0, 2, 5);
            assertEquals(anchor.getX() + facing.getStepX() * 5, forward.getX(), "forward X for " + facing);
            assertEquals(anchor.getY() + 2, forward.getY(), "forward Y for " + facing);
            assertEquals(anchor.getZ() + facing.getStepZ() * 5, forward.getZ(), "forward Z for " + facing);

            double wx = WonderlandStructureHelper.worldX(anchor, facing, 0.0D, 5.0D);
            double wz = WonderlandStructureHelper.worldZ(anchor, facing, 0.0D, 5.0D);
            assertEquals(forward.getX() + 0.5D, wx, 1e-6, "double forward X for " + facing);
            assertEquals(forward.getZ() + 0.5D, wz, 1e-6, "double forward Z for " + facing);

            Direction rotatedEast = WonderlandStructureHelper.rotationFor(facing).rotate(Direction.EAST);
            BlockPos side = WonderlandStructureHelper.worldPos(anchor, facing, 3, 0, 0);
            assertEquals(anchor.getX() + rotatedEast.getStepX() * 3, side.getX(), "east X for " + facing);
            assertEquals(anchor.getZ() + rotatedEast.getStepZ() * 3, side.getZ(), "east Z for " + facing);
        }
    }

    @Test
    void narrativeHooksCoverLakeOfTearsAndNewChestLootTables() {
        assertEquals(WonderlandBiomeWhispers.Chapter.RIVERBANK,
                WonderlandBiomeWhispers.chapterForBiome(
                        new ResourceLocation(TwilightWonderland.MOD_ID, "lake_of_tears")).orElseThrow());
        assertEquals(WonderlandArchiveBooks.Folio.RABBIT_HOLE,
                WonderlandArchiveBooks.lootMapping(
                        new ResourceLocation(TwilightWonderland.MOD_ID, "chests/paper_boat_jetty"))
                        .orElseThrow().folio());
        assertEquals(WonderlandArchiveBooks.Folio.TEA_PARTY,
                WonderlandArchiveBooks.lootMapping(
                        new ResourceLocation(TwilightWonderland.MOD_ID, "chests/broken_swing_memorial"))
                        .orElseThrow().folio());
    }

    @Test
    void structureDefinitionsLootTablesAndLocalizationAreComplete() throws IOException {
        JsonObject jettyStruct = readJson(RESOURCES.resolve("data/twilight_wonderland/worldgen/structure/paper_boat_jetty.json"));
        assertEquals("twilight_wonderland:paper_boat_jetty", jettyStruct.get("type").getAsString());
        assertEquals("top_layer_modification", jettyStruct.get("step").getAsString());

        JsonObject swingStruct = readJson(RESOURCES.resolve("data/twilight_wonderland/worldgen/structure/broken_swing_memorial.json"));
        assertEquals("twilight_wonderland:broken_swing_memorial", swingStruct.get("type").getAsString());
        assertEquals("top_layer_modification", swingStruct.get("step").getAsString());

        JsonObject jettyLoot = readJson(RESOURCES.resolve("data/twilight_wonderland/loot_tables/chests/paper_boat_jetty.json"));
        assertTrue(jettyLoot.getAsJsonArray("pools").size() >= 2);
        JsonObject swingLoot = readJson(RESOURCES.resolve("data/twilight_wonderland/loot_tables/chests/broken_swing_memorial.json"));
        assertTrue(swingLoot.getAsJsonArray("pools").size() >= 2);

        // Verify Tear Reeds & Wonderland Swing recipes, blockstates, models, and 16x16 textures
        assertTrue(Files.isRegularFile(RESOURCES.resolve("data/twilight_wonderland/recipes/tear_reeds_to_paper.json")));
        assertTrue(Files.isRegularFile(RESOURCES.resolve("data/twilight_wonderland/recipes/sedative_tablets_from_reeds.json")));
        assertTrue(Files.isRegularFile(RESOURCES.resolve("data/twilight_wonderland/recipes/wonderland_swing.json")));
        assertTrue(Files.isRegularFile(RESOURCES.resolve("data/twilight_wonderland/loot_tables/blocks/tear_reeds.json")));
        assertTrue(Files.isRegularFile(RESOURCES.resolve("data/twilight_wonderland/loot_tables/blocks/wonderland_swing.json")));
        assertTrue(Files.isRegularFile(RESOURCES.resolve("assets/twilight_wonderland/blockstates/tear_reeds.json")));
        assertTrue(Files.isRegularFile(RESOURCES.resolve("assets/twilight_wonderland/blockstates/wonderland_swing.json")));
        assertTrue(Files.isRegularFile(RESOURCES.resolve("assets/twilight_wonderland/models/item/tear_reeds.json")));
        assertTrue(Files.isRegularFile(RESOURCES.resolve("assets/twilight_wonderland/models/item/wonderland_swing.json")));
        for (String tex : new String[]{
                "assets/twilight_wonderland/textures/block/tear_reeds_bottom.png",
                "assets/twilight_wonderland/textures/block/tear_reeds_middle.png",
                "assets/twilight_wonderland/textures/block/tear_reeds_top.png",
                "assets/twilight_wonderland/textures/block/wonderland_swing.png",
                "assets/twilight_wonderland/textures/item/tear_reeds.png"
        }) {
            assertTrue(Files.isRegularFile(RESOURCES.resolve(tex)), "Missing 16x16 texture: " + tex);
        }

        String[] requiredKeys = {
                "structure.twilight_wonderland.paper_boat_jetty",
                "structure.twilight_wonderland.broken_swing_memorial",
                "block.twilight_wonderland.tear_reeds",
                "block.twilight_wonderland.wonderland_swing",
                "entity.twilight_wonderland.swing_seat",
                "message.twilight_wonderland.swing_repaired",
                "message.twilight_wonderland.swing_broken_hint",
                "whisper.twilight_wonderland.reeds.0",
                "whisper.twilight_wonderland.reeds.3",
                "dialogue.twilight_wonderland.companion.swing.0",
                "dialogue.twilight_wonderland.companion.swing.1",
                "sign.twilight_wonderland.jetty.line1",
                "sign.twilight_wonderland.jetty.line2",
                "sign.twilight_wonderland.jetty.line3",
                "sign.twilight_wonderland.jetty.line4",
                "sign.twilight_wonderland.memorial.0.line1",
                "sign.twilight_wonderland.memorial.0.line4",
                "sign.twilight_wonderland.memorial.1.line1",
                "sign.twilight_wonderland.memorial.1.line4",
                "sign.twilight_wonderland.memorial.2.line1",
                "sign.twilight_wonderland.memorial.2.line4"
        };
        for (String lang : new String[]{"zh_cn.json", "en_us.json"}) {
            JsonObject obj = readJson(RESOURCES.resolve("assets/twilight_wonderland/lang/" + lang));
            for (String key : requiredKeys) {
                assertTrue(obj.has(key), lang + " missing key: " + key);
                assertFalse(obj.get(key).getAsString().isBlank(), lang + " blank key: " + key);
            }
        }
    }

    private static JsonObject readJson(Path path) throws IOException {
        assertTrue(Files.isRegularFile(path), "Missing resource file: " + path);
        return JsonParser.parseString(Files.readString(path, StandardCharsets.UTF_8)).getAsJsonObject();
    }
}
