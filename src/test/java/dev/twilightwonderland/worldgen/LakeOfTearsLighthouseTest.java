package dev.twilightwonderland.worldgen;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

final class LakeOfTearsLighthouseTest {
    private static final Path STRUCTURES = Path.of("src/main/resources/data/twilight_wonderland/structures");
    private static final String MERMAID_NOTICE =
            "这里有小美人鱼，但是我暂时没做她的建模，也没有设计具体的剧情或者战斗或者任何有关的东西";

    @Test
    void allThreeLighthouseTemplatesExistAndParseCleanly() throws IOException {
        assertTrue(Files.isRegularFile(STRUCTURES.resolve("lake_lighthouse.nbt")));
        for (LakeLighthouseStructure.Style style : LakeLighthouseStructure.Style.values()) {
            Path path = STRUCTURES.resolve(style.templateId().getPath() + ".nbt");
            assertTrue(Files.isRegularFile(path), "Missing lighthouse template for style " + style + ": " + path);

            CompoundTag root = NbtIo.readCompressed(path.toFile());
            assertEquals(3465, root.getInt("DataVersion"), "Expected 1.20.1 DataVersion in " + style);

            ListTag size = root.getList("size", Tag.TAG_INT);
            assertEquals(3, size.size());
            assertEquals(35, size.getInt(0), "Width for " + style);
            assertEquals(52, size.getInt(1), "Height for " + style);
            assertEquals(35, size.getInt(2), "Depth for " + style);

            ListTag palette = root.getList("palette", Tag.TAG_COMPOUND);
            ListTag blocks = root.getList("blocks", Tag.TAG_COMPOUND);
            assertTrue(palette.size() >= 80, "Expected rich architectural palette for " + style);
            assertTrue(blocks.size() >= 3500, "Expected detailed structure for " + style);

            String beaconBlock = null;
            Map<Integer, String> signTextByX = new HashMap<>();
            for (int i = 0; i < blocks.size(); i++) {
                CompoundTag entry = blocks.getCompound(i);
                ListTag pos = entry.getList("pos", Tag.TAG_INT);
                int x = pos.getInt(0), y = pos.getInt(1), z = pos.getInt(2);
                String name = palette.getCompound(entry.getInt("state")).getString("Name");
                if (x == 17 && y == 37 && z == 17) {
                    beaconBlock = name;
                }
                if (entry.contains("nbt", Tag.TAG_COMPOUND)) {
                    CompoundTag nbt = entry.getCompound("nbt");
                    if ("minecraft:sign".equals(nbt.getString("id"))) {
                        assertEquals(1, nbt.getByte("is_waxed"), "Notice sign must be waxed in " + style);
                        ListTag messages = nbt.getCompound("front_text").getList("messages", Tag.TAG_STRING);
                        var sb = new StringBuilder();
                        for (int m = 0; m < messages.size(); m++) {
                            String raw = messages.getString(m);
                            int start = raw.indexOf(":\"") + 2;
                            int end = raw.lastIndexOf('"');
                            if (start >= 2 && end >= start) {
                                sb.append(raw, start, end);
                            }
                        }
                        assertEquals(6, y, "Sign Y offset in " + style);
                        assertEquals(12, z, "Sign Z offset in " + style);
                        signTextByX.put(x, sb.toString());
                    }
                }
            }
            assertEquals("minecraft:sea_lantern", beaconBlock, "Beacon core must sit at (17,37,17) in " + style);
            assertEquals(MERMAID_NOTICE, signTextByX.getOrDefault(16, "") + signTextByX.getOrDefault(17, ""),
                    "Original Chinese mermaid notice must be preserved verbatim in " + style);
        }
    }

    @Test
    void styleEnumResolvesAllThreeVariantsSafely() {
        assertEquals(3, LakeLighthouseStructure.Style.values().length);
        assertEquals(LakeLighthouseStructure.Style.GOTHIC, LakeLighthouseStructure.Style.byId("gothic"));
        assertEquals(LakeLighthouseStructure.Style.CLASSIC, LakeLighthouseStructure.Style.byId("classic"));
        assertEquals(LakeLighthouseStructure.Style.RUINED, LakeLighthouseStructure.Style.byId("ruined"));
        assertEquals(LakeLighthouseStructure.Style.CLASSIC, LakeLighthouseStructure.Style.byId("CLASSIC"));
        assertEquals(LakeLighthouseStructure.Style.GOTHIC, LakeLighthouseStructure.Style.byId("unknown"));
        assertEquals(LakeLighthouseStructure.Style.GOTHIC, LakeLighthouseStructure.Style.byId(null));
    }
}
