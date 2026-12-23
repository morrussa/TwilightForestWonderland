package dev.twilightwonderland.town;

import com.google.gson.JsonParser;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;

import static dev.twilightwonderland.town.TownAddress.Activity.*;
import static org.junit.jupiter.api.Assertions.*;

final class CapfolkTest {
    private static final Path ASSETS = Path.of("src/main/resources/assets/twilight_wonderland");

    @Test void eachShopHasItsOwnSkinAndBilingualGreetings() throws IOException {
        var names = new HashSet<String>();
        for (var shop : TownAddress.values()) {
            var id = shop.getSerializedName();
            assertTrue(names.add(id));
            assertSame(shop, TownAddress.byId(id));
            var image = ImageIO.read(ASSETS.resolve("textures/entity/capfolk/" + id + ".png").toFile());
            assertEquals(128, image.getWidth());
            assertEquals(64, image.getHeight());
            assertNotEquals(0, image.getRGB(70, 12) >>> 24);
        }
        for (var lang : List.of("zh_cn", "en_us")) {
            var labels = JsonParser.parseString(Files.readString(ASSETS.resolve("lang/" + lang + ".json"))).getAsJsonObject();
            for (var shop : TownAddress.values()) {
                String key = shop.key();
                for (String suffix : List.of("", ".hello", ".low")) {
                    assertTrue(labels.has(key + suffix), key + suffix);
                    assertFalse(labels.get(key + suffix).getAsString().isBlank());
                }
                assertNotEquals(labels.get(key + ".hello"), labels.get(key + ".low"));
            }
        }
    }

    @Test void shiftsDoNotDependOnDaylightOrShareAStandingPlace() {
        for (int t = 0; t < TownAddress.CYCLE; t += 20) {
            int working = 0;
            var places = new HashSet<BlockPos>();
            for (var shop : TownAddress.values()) {
                var job = shop.activity(t, false);
                assertSame(job, shop.activity(t + TownAddress.CYCLE, false));
                assertSame(SHELTER, shop.activity(t, true));
                assertEquals(shop.shop(), shop.destination(SHELTER));
                assertTrue(places.add(shop.destination(job)), "Collision at tick " + t);
                if (job == WORK) working++;
                if (job == VISIT) {
                    var to = shop.destination(job);
                    var host = java.util.Arrays.stream(TownAddress.values()).filter(other ->
                            other.floor() == to.getY() / 9).findFirst().orElseThrow();
                    assertNotSame(shop, host);
                    assertSame(WORK, host.activity(t, false), "Closed shop: " + host);
                }
            }
            assertTrue(working >= 2);
        }
    }
}
