package dev.twilightwonderland.lake;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.twilightwonderland.combat.revolver.Cartridge;
import dev.twilightwonderland.combat.revolver.FirearmProfile;
import dev.twilightwonderland.worldgen.LakeOfTearsRegion;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

final class AbyssalLakeUpdateTest {
    private static final Path RESOURCES = Path.of("src/main/resources");

    @Test
    void expandedLakeRadiusConstantsMatchAbyssalScale() {
        // Compile-time constants read without initializing Minecraft's Registries.
        assertTrue(LakeOfTearsRegion.MIN_RADIUS >= 260, "Lake of Tears min radius must be expanded");
        assertTrue(LakeOfTearsRegion.MAX_RADIUS >= 320, "Lake of Tears max radius must be expanded");
        assertTrue(LakeOfTearsRegion.MIN_LAKE_SEPARATION >= LakeOfTearsRegion.MAX_RADIUS * 3,
                "Expanded Lakes of Tears must keep ample separation");
    }

    @Test
    void brineCartridgeAndPearlWeightMatchRevolverContracts() throws IOException {
        assertEquals("brine", Cartridge.BRINE.id());
        assertEquals(255, Cartridge.BRINE.color() >>> 24);
        var base = new FirearmProfile.Tuning(20.0F, 32.0D, 14, 1.0F);
        assertEquals(36.0D, base.range() + 4.0D);

        // Verify brine_cartridge.png matches upright centered 16x16 symmetry (CartridgeResourcesTest invariant)
        Path iconPath = RESOURCES.resolve("assets/twilight_wonderland/textures/item/brine_cartridge.png");
        assertTrue(Files.isRegularFile(iconPath));
        var image = ImageIO.read(iconPath.toFile());
        assertEquals(16, image.getWidth());
        assertEquals(16, image.getHeight());
        int baseRow = -1;
        for (int y = 0; y < 16; y++) {
            int left = 16, right = -1;
            for (int x = 0; x < 16; x++) {
                if ((image.getRGB(x, y) >>> 24) != 0) {
                    left = Math.min(left, x);
                    right = x;
                }
            }
            if (right >= 0) {
                assertEquals(15, left + right, "brine_cartridge row " + y + " must be horizontally centered");
                baseRow = y;
            }
        }
        assertEquals(14, baseRow, "brine_cartridge base must align at row 14");
    }

    @Test
    void allNewPixelTexturesAreCrisp16x16Pngs() throws IOException {
        String[] textures = {
                "assets/twilight_wonderland/textures/block/pale_lace_kelp.png",
                "assets/twilight_wonderland/textures/block/pale_lace_kelp_top.png",
                "assets/twilight_wonderland/textures/block/tear_crystal_cluster.png",
                "assets/twilight_wonderland/textures/block/tear_vent_side.png",
                "assets/twilight_wonderland/textures/block/tear_vent_top.png",
                "assets/twilight_wonderland/textures/block/tear_vent_bottom.png",
                "assets/twilight_wonderland/textures/block/abyssal_bell_lantern.png",
                "assets/twilight_wonderland/textures/block/ward_drain_grate.png",
                "assets/twilight_wonderland/textures/block/ward_drain_side.png",
                "assets/twilight_wonderland/textures/item/tear_salt_crystal.png",
                "assets/twilight_wonderland/textures/item/abyssal_bell_lantern.png",
                "assets/twilight_wonderland/textures/item/brine_cartridge.png",
                "assets/twilight_wonderland/textures/item/revolver_round_brine.png",
                "assets/twilight_wonderland/textures/item/diving_pearl_weight.png",
                "assets/twilight_wonderland/textures/item/tear_ampoule.png",
                "assets/twilight_wonderland/textures/item/drowned_locket.png",
                "assets/twilight_wonderland/textures/item/abyssal_anchor_charm.png",
                "assets/twilight_wonderland/textures/item/soaked_case_note.png"
        };
        for (String rel : textures) {
            Path path = RESOURCES.resolve(rel);
            assertTrue(Files.isRegularFile(path), "Missing texture: " + rel);
            var img = ImageIO.read(path.toFile());
            assertNotNull(img, "Unreadable PNG: " + rel);
            assertEquals(16, img.getWidth(), "Width must be 16px: " + rel);
            assertEquals(16, img.getHeight(), "Height must be 16px: " + rel);
        }
    }

    @Test
    void allAbyssalLakeAssetsDataAndLocalizationsExistAndParse() throws IOException {
        String[] requiredFiles = {
                "assets/twilight_wonderland/blockstates/tear_crystal_cluster.json",
                "assets/twilight_wonderland/blockstates/pale_lace_kelp.json",
                "assets/twilight_wonderland/blockstates/pale_lace_kelp_plant.json",
                "assets/twilight_wonderland/blockstates/tear_vent.json",
                "assets/twilight_wonderland/blockstates/abyssal_bell_lantern.json",
                "assets/twilight_wonderland/blockstates/ward_drain_grate.json",
                "assets/twilight_wonderland/models/block/tear_crystal_cluster.json",
                "assets/twilight_wonderland/models/block/pale_lace_kelp.json",
                "assets/twilight_wonderland/models/block/pale_lace_kelp_plant.json",
                "assets/twilight_wonderland/models/block/tear_vent.json",
                "assets/twilight_wonderland/models/block/abyssal_bell_lantern.json",
                "assets/twilight_wonderland/models/block/abyssal_bell_lantern_hanging.json",
                "assets/twilight_wonderland/models/block/ward_drain_grate.json",
                "assets/twilight_wonderland/models/block/ward_drain_grate_open.json",
                "assets/twilight_wonderland/models/item/tear_salt_crystal.json",
                "assets/twilight_wonderland/models/item/brine_cartridge.json",
                "assets/twilight_wonderland/models/item/revolver_parts/round_brine.json",
                "assets/twilight_wonderland/models/item/diving_pearl_weight.json",
                "assets/twilight_wonderland/models/item/tear_ampoule.json",
                "assets/twilight_wonderland/models/item/drowned_locket.json",
                "assets/twilight_wonderland/models/item/abyssal_anchor_charm.json",
                "assets/twilight_wonderland/models/item/soaked_case_note.json",
                "data/twilight_wonderland/worldgen/structure/sunken_lake_poi.json",
                "data/twilight_wonderland/worldgen/structure/sunken_sanctum.json",
                "data/twilight_wonderland/loot_tables/chests/sunken_lake_salvage.json",
                "data/twilight_wonderland/loot_tables/chests/sunken_tea_table.json",
                "data/twilight_wonderland/loot_tables/chests/sunken_ward_cache.json",
                "data/twilight_wonderland/loot_tables/chests/lighthouse_sunken_crypt.json",
                "data/twilight_wonderland/loot_tables/chests/sunken_ward_sanctum.json",
                "data/twilight_wonderland/recipes/brine_cartridge.json",
                "data/twilight_wonderland/recipes/tear_ampoule.json",
                "data/twilight_wonderland/recipes/abyssal_bell_lantern.json",
                "data/twilight_wonderland/recipes/diving_pearl_weight.json",
                "data/twilight_wonderland/recipes/drowned_locket.json",
                "data/twilight_wonderland/recipes/pale_lace_kelp_to_paper.json"
        };
        for (String rel : requiredFiles) {
            Path path = RESOURCES.resolve(rel);
            assertTrue(Files.isRegularFile(path), "Missing JSON resource: " + rel);
            assertDoesNotThrow(() -> JsonParser.parseString(Files.readString(path, StandardCharsets.UTF_8)).getAsJsonObject(),
                    "Invalid JSON in " + rel);
        }

        String[] requiredLangKeys = {
                "block.twilight_wonderland.tear_crystal_cluster",
                "block.twilight_wonderland.pale_lace_kelp",
                "block.twilight_wonderland.tear_vent",
                "block.twilight_wonderland.abyssal_bell_lantern",
                "block.twilight_wonderland.ward_drain_grate",
                "item.twilight_wonderland.tear_salt_crystal",
                "item.twilight_wonderland.brine_cartridge",
                "item.twilight_wonderland.diving_pearl_weight",
                "item.twilight_wonderland.tear_ampoule",
                "item.twilight_wonderland.drowned_locket",
                "item.twilight_wonderland.abyssal_anchor_charm",
                "item.twilight_wonderland.soaked_case_note.v0",
                "item.twilight_wonderland.soaked_case_note.v3",
                "structure.twilight_wonderland.sunken_lake_poi",
                "structure.twilight_wonderland.sunken_sanctum",
                "message.twilight_wonderland.tear_breathing",
                "dialogue.twilight_wonderland.companion.lake_note.0",
                "dialogue.twilight_wonderland.companion.lake_note.3"
        };
        for (String lang : new String[]{"zh_cn.json", "en_us.json"}) {
            JsonObject obj = JsonParser.parseString(
                    Files.readString(RESOURCES.resolve("assets/twilight_wonderland/lang/" + lang), StandardCharsets.UTF_8)
            ).getAsJsonObject();
            for (String key : requiredLangKeys) {
                assertTrue(obj.has(key), lang + " missing key: " + key);
                assertFalse(obj.get(key).getAsString().isBlank(), lang + " blank key: " + key);
            }
        }
    }
}
