package dev.twilightwonderland.hatter;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;
import software.bernie.geckolib.loading.json.raw.Model;
import software.bernie.geckolib.loading.object.BakedAnimations;
import software.bernie.geckolib.loading.object.BakedModelFactory;
import software.bernie.geckolib.loading.object.GeometryTree;
import software.bernie.geckolib.util.JsonUtil;

import javax.imageio.ImageIO;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Resource integrity & GeckoLib baking tests for Mad Hatter, the redesigned Seat-Pin Grapple Hook,
 * exclusive bond keepsake charms, Curios tags, and ZH/EN localization parity.
 */
class MadHatterResourcesTest {
    private static final String ASSETS = "/assets/twilight_wonderland/";

    @Test
    void madHatterGeoTextureAndAllSixAnimationClipsBakeCleanly() throws IOException {
        var model = JsonUtil.GEO_GSON.fromJson(assetJson("geo/mad_hatter.geo.json"), Model.class);
        var tree = GeometryTree.fromModel(model);
        var rig = BakedModelFactory.DEFAULT_FACTORY.constructGeoModel(tree);

        // Verify key character + redesigned grapple bones remain intact
        for (String bone : List.of("Head", "MadTopHat", "HatPriceCard", "LeftArm", "RightArm",
                "GrappleLauncher", "GrappleReel", "GrappleClaw", "Hip_Grapple_Spool")) {
            assertTrue(rig.getBone(bone).isPresent(), "Missing expected bone in mad_hatter.geo.json: " + bone);
        }

        try (var stream = getClass().getResourceAsStream(ASSETS + "textures/entity/mad_hatter.png")) {
            assertNotNull(stream, "Missing textures/entity/mad_hatter.png");
            var img = ImageIO.read(stream);
            assertEquals(tree.properties().textureWidth(), img.getWidth());
            assertEquals(tree.properties().textureHeight(), img.getHeight());
        }

        var clips = assetJson("animations/mad_hatter.animation.json").getAsJsonObject("animations");
        var baked = JsonUtil.GEO_GSON.fromJson(clips, BakedAnimations.class);
        Set<String> expectedClips = Set.of(
                "animation.mad_hatter.idle",
                "animation.mad_hatter.walk",
                "animation.mad_hatter.talk",
                "animation.mad_hatter.offer_tea",
                "animation.mad_hatter.happy",
                "animation.mad_hatter.embrace_tea"
        );
        assertEquals(expectedClips, baked.animations().keySet());

        for (var clip : baked.animations().values()) {
            assertTrue(clip.boneAnimations().length > 0, "Empty clip: " + clip.name());
            for (var track : clip.boneAnimations()) {
                assertTrue(rig.getBone(track.boneName()).isPresent(),
                        "Animation " + clip.name() + " references missing bone: " + track.boneName());
            }
        }
    }

    @Test
    void grappleHookSeparateTransformsSubModelsAndTexturesAreValid() throws IOException {
        var root = assetJson("models/item/hatter_grapple_hook.json");
        assertEquals("forge:separate_transforms", root.get("loader").getAsString());
        assertTrue(root.has("base"));
        assertTrue(root.has("perspectives"));

        for (String part : List.of(
                "models/item/hatter_grapple_hook_chassis.json",
                "models/item/hatter_grapple_hook_reel.json",
                "models/item/hatter_grapple_hook_spool.json",
                "models/item/hatter_grapple_hook_claw.json")) {
            var json = assetJson(part);
            assertTrue(json.has("elements") && json.getAsJsonArray("elements").size() > 0, "Empty elements in " + part);
        }

        try (var atlas = getClass().getResourceAsStream(ASSETS + "textures/item/hatter_grapple_hook.png");
             var icon = getClass().getResourceAsStream(ASSETS + "textures/item/hatter_grapple_hook_icon.png")) {
            assertNotNull(atlas, "Missing grapple atlas");
            assertNotNull(icon, "Missing grapple icon");
            var aImg = ImageIO.read(atlas);
            var iImg = ImageIO.read(icon);
            assertEquals(64, aImg.getWidth());
            assertEquals(64, aImg.getHeight());
            assertEquals(32, iImg.getWidth());
            assertEquals(32, iImg.getHeight());
        }
    }

    @Test
    void castDropsOnlyTheHarpoonAndKeepsAllThreeArmParts() throws IOException {
        for (String suffix : List.of("", "_deployed")) {
            var base = assetJson("models/item/hatter_grapple_hook" + suffix + ".json").getAsJsonObject("base");
            var children = base.getAsJsonObject("children");
            for (String part : List.of("reel", "spool", "chassis")) {
                assertEquals("twilight_wonderland:item/hatter_grapple_hook_" + part,
                        children.getAsJsonObject(part).get("parent").getAsString());
            }
            assertEquals(suffix.isEmpty(), children.has("claw"));
        }
    }

    @Test
    void sharedCeramicItemMatchesTheHandAndLipAnchors() throws IOException {
        var cup = assetJson("models/item/hatter_teacup.json");
        assertEquals("twilight_wonderland:item/hatter_teacup", cup.getAsJsonObject("textures").get("0").getAsString());
        double bottom = 16, top = 0, front = 0;
        for (var part : cup.getAsJsonArray("elements")) {
            var from = part.getAsJsonObject().getAsJsonArray("from");
            var to = part.getAsJsonObject().getAsJsonArray("to");
            bottom = Math.min(bottom, from.get(1).getAsDouble());
            top = Math.max(top, to.get(1).getAsDouble());
            front = Math.max(front, to.get(2).getAsDouble());
        }
        assertEquals(8, (top + bottom) / 2, 1e-6);
        assertEquals(dev.twilightwonderland.client.hatter.MadHatterTeaTimeline.HEIGHT, (top - bottom) / 64, 1e-6);
        assertEquals(dev.twilightwonderland.client.hatter.MadHatterTeaTimeline.RIM, (front - 8) / 64, 1e-6);
        for (String language : List.of("zh_cn", "en_us")) {
            assertTrue(assetJson("lang/" + language + ".json").has("item.twilight_wonderland.hatter_teacup"));
        }
        try (var stream = getClass().getResourceAsStream(ASSETS + "textures/item/hatter_teacup.png")) {
            assertNotNull(stream);
            var image = ImageIO.read(stream);
            assertEquals(32, image.getWidth());
            assertEquals(32, image.getHeight());
        }
    }

    @Test
    void bondKeepsakeModelsTexturesAndCuriosTagArePresent() throws IOException {
        for (String id : List.of("seat_tag_brooch", "brine_tear_keepsake")) {
            var model = assetJson("models/item/" + id + ".json");
            assertEquals("minecraft:item/generated", model.get("parent").getAsString());
            try (var tex = getClass().getResourceAsStream(ASSETS + "textures/item/" + id + ".png")) {
                assertNotNull(tex, "Missing texture for " + id);
                var img = ImageIO.read(tex);
                assertEquals(16, img.getWidth());
                assertEquals(16, img.getHeight());
            }
        }

        try (var stream = getClass().getResourceAsStream("/data/curios/tags/items/charm.json")) {
            assertNotNull(stream, "Missing curios charm tag");
            var tag = JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
            var values = tag.getAsJsonArray("values");
            List<String> entries = new java.util.ArrayList<>();
            for (JsonElement el : values) entries.add(el.getAsString());
            assertTrue(entries.contains("twilight_wonderland:seat_tag_brooch"));
            assertTrue(entries.contains("twilight_wonderland:brine_tear_keepsake"));
        }
    }

    @Test
    void allNewLocalizationKeysExistInBothZhAndEnWithMatchingPlaceholders() throws IOException {
        var zh = assetJson("lang/zh_cn.json");
        var en = assetJson("lang/en_us.json");

        List<String> requiredKeys = List.of(
                "item.twilight_wonderland.hatter_grapple_hook",
                "item.twilight_wonderland.seat_tag_brooch",
                "item.twilight_wonderland.brine_tear_keepsake",
                "entity.twilight_wonderland.mad_hatter",
                "key.twilight_wonderland.grapple_mode",
                "key.twilight_wonderland.grapple_quick",
                "hud.twilight_wonderland.grapple.mode.swing",
                "hud.twilight_wonderland.grapple.mode.seat_anchor",
                "hud.twilight_wonderland.grapple.seat_status",
                "bond.twilight_wonderland.tier.0",
                "bond.twilight_wonderland.tier.1",
                "bond.twilight_wonderland.tier.2",
                "bond.twilight_wonderland.tier.3",
                "npc.twilight_wonderland.white_rabbit",
                "npc.twilight_wonderland.past_rabbit",
                "npc.twilight_wonderland.mad_hatter",
                "npc.twilight_wonderland.six_oclock_town",
                "command.twilight_wonderland.bond.header",
                "command.twilight_wonderland.bond.entry",
                "command.twilight_wonderland.hatter.summoned",
                "message.twilight_wonderland.town.goodwill_up",
                "dialogue.twilight_wonderland.mad_hatter.greeting.first",
                "dialogue.twilight_wonderland.mad_hatter.grapple.give",
                "dialogue.twilight_wonderland.mad_hatter.chat.warm.0",
                "dialogue.twilight_wonderland.mad_hatter.chat.low_sen.0",
                "cinematic.twilight_wonderland.mad_hatter.whisper",
                "cinematic.twilight_wonderland.mad_hatter.whisper_low",
                "dialogue.twilight_wonderland.past_rabbit.greeting.lv0",
                "dialogue.twilight_wonderland.past_rabbit.greeting.lv3",
                "dialogue.twilight_wonderland.past_rabbit.comfort.lv3",
                "dialogue.twilight_wonderland.past_rabbit.blessing.serve",
                "dialogue.twilight_wonderland.past_rabbit.keepsake.give",
                "cinematic.twilight_wonderland.past_rabbit.embrace",
                "cinematic.twilight_wonderland.past_rabbit.embrace_low"
        );

        for (String key : requiredKeys) {
            assertTrue(zh.has(key), "Missing key in zh_cn.json: " + key);
            assertTrue(en.has(key), "Missing key in en_us.json: " + key);
            assertEquals(countPlaceholders(zh.get(key).getAsString()),
                    countPlaceholders(en.get(key).getAsString()),
                    "Placeholder count mismatch for " + key);
        }
    }

    @Test
    void madHatterNetworkPacketsRoundTripCleanly() {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
        try {
            var dlg = new MadHatterNetwork.OpenDialoguePacket(
                    42, 76, 3, true, true, false, 12, 0, true, "Cookie",
                    Component.literal("This side is still warm."), (byte) 1, true);
            MadHatterNetwork.OpenDialoguePacket.encode(dlg, buf);
            assertEquals(dlg, MadHatterNetwork.OpenDialoguePacket.decode(buf));
            assertEquals(0, buf.readableBytes());

            buf.clear();
            var act = new MadHatterNetwork.DialogueActionPacket(42, MadHatterDialogue.Action.INTIMATE_TEA);
            MadHatterNetwork.DialogueActionPacket.encode(act, buf);
            assertEquals(act, MadHatterNetwork.DialogueActionPacket.decode(buf));
            assertEquals(0, buf.readableBytes());

            buf.clear();
            var scene = new MadHatterNetwork.StartTeaScenePacket(42, 10.5D, 74.0D, -22.25D, true, 92);
            MadHatterNetwork.StartTeaScenePacket.encode(scene, buf);
            assertEquals(scene, MadHatterNetwork.StartTeaScenePacket.decode(buf));
            assertEquals(0, buf.readableBytes());
        } finally {
            buf.release();
        }
    }

    private static int countPlaceholders(String s) {
        int count = 0;
        for (int idx = s.indexOf("%s"); idx >= 0; idx = s.indexOf("%s", idx + 2)) count++;
        return count;
    }

    private static JsonObject assetJson(String path) throws IOException {
        try (var stream = MadHatterResourcesTest.class.getResourceAsStream(ASSETS + path)) {
            assertNotNull(stream, "Missing resource: " + path);
            return JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }
}
