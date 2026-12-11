package dev.twilightwonderland;

import com.mojang.logging.LogUtils;
import dev.twilightwonderland.client.revolver.GunAttachmentClient;
import dev.twilightwonderland.client.revolver.GunAttachmentScreen;
import dev.twilightwonderland.combat.revolver.Cartridge;
import dev.twilightwonderland.combat.revolver.FirearmItem;
import dev.twilightwonderland.combat.revolver.RevolverItem;
import dev.twilightwonderland.combat.revolver.RevolverTiming;
import dev.twilightwonderland.combat.revolver.menu.GunAttachmentMenu;
import dev.twilightwonderland.item.WonderlandItems;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;

/** The opt-in fixture's second phase: real input, real menus, and the same framebuffer recorder. */
final class RevolverControlsFixture {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int GUN_SLOT = 0;
    private static final int AWAY_SLOT = 1;
    private static final List<Cartridge> WHEEL_AMMO = List.of(Cartridge.STANDARD, Cartridge.TRACER, Cartridge.SCATTER, Cartridge.BLANK);
    private static final List<Cartridge> LOAD_ORDER = List.of(Cartridge.BLANK, Cartridge.TRACER, Cartridge.SCATTER);
    private static final List<Integer> INITIAL_RESERVE = List.of(0, 1, 1, 1);
    private static final long STAGE_TIMEOUT = TimeUnit.SECONDS.toNanos(12);

    private enum Stage {
        JOIN, TAP_OPEN, TAP_CLOSE, WHEEL, APPLY_AMMO, CROUCH, RELOAD, STAND,
        PREPARE_SELF, CANCEL_SLOT, RESTORE_SLOT, CANCEL_V, RELEASE_OLD_USE, GALLERY, SHOT,
        SELF_LIVE_SEED, SELF_LIVE_WHEEL, SELF_LIVE_PREPARE, SELF_LIVE_SHOT
    }

    private enum Trial { CANCEL_SLOT, CANCEL_V, CONFIRM }

    // The integrated server publishes a snapshot; all other mutable state belongs to the render thread.
    private static volatile View serverView;
    private static volatile boolean seedSelfLive;
    private static volatile boolean selfLiveSeeded;
    private static Stage stage = Stage.JOIN;
    private static Trial trial = Trial.CANCEL_SLOT;
    private static String clip;
    private static long entered;
    private static long serverAt;
    private static long readyAt = -1;
    private static int age;
    private static int reloadIndex;
    private static int scrolledAt;
    private static int shotAt;
    private static boolean shown;
    private static boolean requestedFocus;
    private static boolean clientStartedReload;
    private static boolean serverStartedReload;
    private static Cartridge wheelCartridge; // null is the Self sector, not an ammunition choice.
    private static Cartridge firing;
    private static float startHealth;
    private static Loadout expected;
    private static Loadout after;

    static void serverTick(ServerPlayer player, boolean seed) {
        if (seed) {
            var inventory = player.getInventory();
            inventory.clearContent();
            inventory.selected = GUN_SLOT;
            inventory.setItem(GUN_SLOT, new ItemStack(WonderlandItems.REVOLVER.get()));
            for (int i = 0; i < LOAD_ORDER.size(); i++) {
                inventory.setItem(9 + i, new ItemStack(LOAD_ORDER.get(i).item()));
            }
            player.level().getGameRules().getRule(GameRules.RULE_NATURAL_REGENERATION).set(false, player.server);
            seedSelfLive = false;
            selfLiveSeeded = false;
        }
        if (seedSelfLive && !selfLiveSeeded) {
            ItemStack gun = new ItemStack(WonderlandItems.REVOLVER.get());
            gun.getOrCreateTag().putInt("Chambers", 1);
            gun.getOrCreateTag().putInt("CylinderIndex", 0);
            player.getInventory().setItem(GUN_SLOT, gun);
            player.setHealth(player.getMaxHealth());
            selfLiveSeeded = true;
        }
        serverView = View.read(player);
    }

    static boolean clientTick(Minecraft mc, LocalPlayer player) {
        if (entered == 0) entered = System.nanoTime();
        View server = serverView;
        View client = View.read(player);
        if (System.nanoTime() - entered > STAGE_TIMEOUT) {
            throw new IllegalStateException("Revolver controls timed out in " + stage + " (" + trial
                    + ", choice=" + wheelCartridge + ", focus=" + mc.isWindowActive() + ", screen=" + mc.screen
                    + ", client=" + client + ", server=" + server + ", expected=" + expected + ", after=" + after + ")");
        }
        if (stage == Stage.JOIN) {
            if (!mc.isWindowActive()) {
                if (!requestedFocus) GLFW.glfwFocusWindow(mc.getWindow().getWindow());
                requestedFocus = true;
                return false;
            }
            if (mc.screen != null) return false;
            if (!mc.mouseHandler.isMouseGrabbed()) mc.mouseHandler.grabMouse();
            if (server == null || !player.onGround() || !idle(client) || !idle(server)
                    || client.slot != GUN_SLOT || server.slot != GUN_SLOT || !initial(client) || !initial(server)
                    || !client.loadout.equals(server.loadout) || GunAttachmentClient.controlsOpen()
                    || client.health <= 0.0F || client.health != server.health || client.hurt != 0 || server.hurt != 0) {
                age = 0;
                return false;
            }
            if (++age < 20) return false;
            mc.options.discreteMouseScroll().set(true);
            mc.options.mouseWheelSensitivity().set(1.0D);
            mc.options.particles().set(ParticleStatus.ALL);
            startHealth = client.health;
            expected = client.loadout;
            beginClip(mc, "cartridge_controls");
            enter(Stage.TAP_OPEN, server);
            return false;
        }

        age++;
        require(mc.isWindowActive(), "Lost the isolated client window's focus");
        boolean liveSelfStage = stage == Stage.SELF_LIVE_SEED || stage == Stage.SELF_LIVE_WHEEL
                || stage == Stage.SELF_LIVE_PREPARE || stage == Stage.SELF_LIVE_SHOT;
        if (!liveSelfStage) {
            require(healthy(client) && healthy(server), "Player health/hurt changed: " + client + " / " + server);
        }
        if (stage != Stage.TAP_OPEN && stage != Stage.TAP_CLOSE) {
            require(mc.screen == null && !client.attachment && !server.attachment, "Unexpected attachment or other screen");
        }
        if (stage != Stage.CANCEL_SLOT && stage != Stage.RESTORE_SLOT) {
            require(client.slot == GUN_SLOT && server.slot == GUN_SLOT, "Input changed the held slot: " + client.slot + " / " + server.slot);
        }
        if (stage != Stage.RELOAD) require(!client.using && !server.using, "Unexpected item use");

        switch (stage) {
            case TAP_OPEN -> {
                unchanged(client, server);
                require(!GunAttachmentClient.controlsOpen() && pose(player, 1.0F) == 0.0F, "Short V tap triggered revolver controls");
                if (age == 8) {
                    tapKey(mc, GLFW.GLFW_KEY_V);
                    mark("input short V");
                }
                if (shown && age >= 22 && attachmentScreen(mc) && client.attachment && server.attachment) {
                    mark("attachment menu verified on both sides");
                    tapKey(mc, GLFW.GLFW_KEY_ESCAPE);
                    enter(Stage.TAP_CLOSE, server);
                }
            }
            case TAP_CLOSE -> {
                unchanged(client, server);
                if (age >= 8 && mc.screen == null && !client.attachment && !server.attachment
                        && mc.mouseHandler.isMouseGrabbed()) startWheel(mc, server, LOAD_ORDER.get(reloadIndex));
            }
            case WHEEL -> {
                unchanged(client, server);
                if (scrolledAt < 0 && GunAttachmentClient.controlsOpen()) {
                    scroll(mc, notches(expected.gun.selection, wheelCartridge));
                    scrolledAt = age;
                    mark("wheel selected " + (wheelCartridge == null ? "Self" : wheelCartridge));
                    if (wheelCartridge == null && trial != Trial.CANCEL_SLOT) {
                        binding(mc, mc.options.keyUse, GLFW.GLFW_PRESS);
                        mark("Use held before readiness; must not confirm");
                    }
                }
                if (scrolledAt >= 0 && age - scrolledAt >= 8 && shown) {
                    key(mc, GLFW.GLFW_KEY_V, GLFW.GLFW_RELEASE);
                    if (wheelCartridge == null) {
                        mark("release V to prepare Self (" + trial + ")");
                        enter(Stage.PREPARE_SELF, server);
                    } else {
                        after = new Loadout(expected.gun.select(wheelCartridge), expected.reserve);
                        mark("release V to apply " + wheelCartridge);
                        enter(Stage.APPLY_AMMO, server);
                    }
                }
            }
            case APPLY_AMMO -> {
                transitionOnly(client, server);
                if (age >= 8 && reached(client, server) && !GunAttachmentClient.controlsOpen()) {
                    expected = after;
                    mark("selection verified on both sides: " + expected.gun.selection);
                    if (reloadIndex == 0) {
                        finishClip();
                        beginClip(mc, "mixed_reload");
                    }
                    binding(mc, mc.options.keyShift, GLFW.GLFW_PRESS);
                    enter(Stage.CROUCH, server);
                }
            }
            case CROUCH -> {
                unchanged(client, server);
                if (age >= 8 && client.crouching && server.crouching) {
                    after = expected.seat(wheelCartridge);
                    clientStartedReload = serverStartedReload = false;
                    binding(mc, mc.options.keyUse, GLFW.GLFW_PRESS);
                    mark("input crouch + Use to load " + wheelCartridge);
                    enter(Stage.RELOAD, server);
                }
            }
            case RELOAD -> {
                transitionOnly(client, server);
                clientStartedReload |= client.using;
                serverStartedReload |= server.using;
                if (clientStartedReload && !client.using && mc.options.keyUse.isDown()) {
                    binding(mc, mc.options.keyUse, GLFW.GLFW_RELEASE);
                }
                if (age >= RevolverTiming.reloadDuration(1) + 8 && clientStartedReload && serverStartedReload
                        && reached(client, server) && !client.using && !server.using) {
                    expected = after;
                    mark("seated " + wheelCartridge + " on both sides: " + expected.gun.chambers);
                    binding(mc, mc.options.keyShift, GLFW.GLFW_RELEASE);
                    enter(Stage.STAND, server);
                }
            }
            case STAND -> {
                unchanged(client, server);
                if (age >= 8 && idle(client) && idle(server)) {
                    if (++reloadIndex < LOAD_ORDER.size()) startWheel(mc, server, LOAD_ORDER.get(reloadIndex));
                    else {
                        finishClip();
                        beginClip(mc, "self_blank");
                        startWheel(mc, server, null);
                    }
                }
            }
            case PREPARE_SELF -> {
                unchanged(client, server);
                if (pose(player, 1.0F) >= 0.95F) {
                    if (readyAt < 0) {
                        readyAt = server.tick;
                        mark("self pose ready without taking a round (" + trial + ")");
                    }
                    if (shown && server.tick - readyAt >= 12) {
                        switch (trial) {
                            case CANCEL_SLOT -> {
                                tapBinding(mc, mc.options.keyHotbarSlots[AWAY_SLOT]);
                                mark("input switch to slot 2");
                                enter(Stage.CANCEL_SLOT, server);
                            }
                            case CANCEL_V -> {
                                tapKey(mc, GLFW.GLFW_KEY_V);
                                mark("input V to cancel Self");
                                enter(Stage.CANCEL_V, server);
                            }
                            case CONFIRM -> {
                                require(mc.options.keyUse.isDown(), "Test did not hold the old Use input");
                                binding(mc, mc.options.keyUse, GLFW.GLFW_RELEASE);
                                mark("old held Use did not confirm; release it");
                                enter(Stage.RELEASE_OLD_USE, server);
                            }
                        }
                    }
                }
            }
            case CANCEL_SLOT -> {
                unchanged(client, server);
                if (age >= 12 && server.tick - serverAt >= 8 && client.slot == AWAY_SLOT && server.slot == AWAY_SLOT
                        && !GunAttachmentClient.controlsOpen()) {
                    mark("slot cancellation verified; no shot");
                    tapBinding(mc, mc.options.keyHotbarSlots[GUN_SLOT]);
                    enter(Stage.RESTORE_SLOT, server);
                }
            }
            case RESTORE_SLOT -> {
                unchanged(client, server);
                if (age >= 20 && client.slot == GUN_SLOT && server.slot == GUN_SLOT && !GunAttachmentClient.controlsOpen()) {
                    trial = Trial.CANCEL_V;
                    startWheel(mc, server, null);
                }
            }
            case CANCEL_V -> {
                unchanged(client, server);
                if (age >= 12 && server.tick - serverAt >= 8 && !GunAttachmentClient.controlsOpen() && pose(player, 1.0F) == 0.0F) {
                    require(mc.options.keyUse.isDown(), "Use was not held across V cancellation");
                    binding(mc, mc.options.keyUse, GLFW.GLFW_RELEASE);
                    mark("V cancellation verified with held Use; no shot or attachment screen");
                    trial = Trial.CONFIRM;
                    startWheel(mc, server, null);
                }
            }
            case RELEASE_OLD_USE -> {
                unchanged(client, server);
                if (age >= 4 && !mc.options.keyUse.isDown() && pose(player, 1.0F) >= 0.95F) startShot(mc, server, Cartridge.BLANK);
            }
            case GALLERY -> {
                unchanged(client, server);
                if (age >= 10) startShot(mc, server, Cartridge.TRACER);
            }
            case SHOT -> {
                transitionOnly(client, server);
                if (age == 3) binding(mc, mc.options.keyUse, GLFW.GLFW_RELEASE);
                if (shotAt < 0 && client.loadout.equals(after)) {
                    if (firing == Cartridge.BLANK) {
                        require(pose(player, 1.0F) >= 0.7F, "Blank fired without the prepared self pose");
                    }
                    shotAt = age;
                    mark("shot_sync " + firing);
                    // Move off the tracer's ray only after firing, so the trail is visible against the wall.
                    if (firing == Cartridge.TRACER) binding(mc, mc.options.keyRight, GLFW.GLFW_PRESS);
                }
                if (firing == Cartridge.TRACER && shotAt > 0 && age == shotAt + 7) {
                    binding(mc, mc.options.keyRight, GLFW.GLFW_RELEASE);
                }
                if (firing == Cartridge.BLANK && shotAt > 0 && age - shotAt == RevolverTiming.SETTLE_TICKS + 4) {
                    require(shown && !GunAttachmentClient.controlsOpen(), "Blank lacked a captured self shot or its prompt did not close");
                }
                if (shotAt > 0 && age - shotAt >= RevolverTiming.SETTLE_TICKS + 4 && reached(client, server)
                        && idle(client) && idle(server) && !GunAttachmentClient.controlsOpen()) {
                    expected = after;
                    mark("verified " + firing + ": exactly one chamber consumed, health " + client.health + ", shots " + expected.gun.shots);
                    if (firing == Cartridge.BLANK) {
                        finishClip();
                        beginClip(mc, "tracer_scatter");
                        enter(Stage.GALLERY, server);
                    } else if (firing == Cartridge.TRACER) startShot(mc, server, Cartridge.SCATTER);
                    else {
                        finishClip();
                        seedSelfLive = true;
                        enter(Stage.SELF_LIVE_SEED, server);
                    }
                }
            }
            case SELF_LIVE_SEED -> {
                if (selfLiveSeeded && client.loadout != null && server.loadout != null
                        && client.loadout.gun.chambers.get(0) == Cartridge.STANDARD
                        && server.loadout.gun.chambers.get(0) == Cartridge.STANDARD
                        && client.loadout.gun.shots == 0 && server.loadout.gun.shots == 0
                        && idle(client) && idle(server) && age >= 12) {
                    expected = client.loadout;
                    beginClip(mc, "self_live");
                    scrolledAt = -1;
                    enter(Stage.SELF_LIVE_WHEEL, server);
                    key(mc, GLFW.GLFW_KEY_V, GLFW.GLFW_PRESS);
                    mark("input hold V for live Self shot");
                }
            }
            case SELF_LIVE_WHEEL -> {
                if (scrolledAt < 0 && GunAttachmentClient.controlsOpen()) {
                    scroll(mc, notches(expected.gun.selection, null));
                    scrolledAt = age;
                    mark("wheel selected Self (live)");
                }
                if (scrolledAt >= 0 && age - scrolledAt >= 8 && shown) {
                    key(mc, GLFW.GLFW_KEY_V, GLFW.GLFW_RELEASE);
                    mark("release V to prepare live Self");
                    enter(Stage.SELF_LIVE_PREPARE, server);
                }
            }
            case SELF_LIVE_PREPARE -> {
                if (pose(player, 1.0F) >= 0.95F) {
                    if (readyAt < 0) {
                        readyAt = server.tick;
                        mark("live self pose ready");
                    }
                    if (shown && server.tick - readyAt >= 18) {
                        after = new Loadout(expected.gun.fire(), expected.reserve);
                        shotAt = -1;
                        enter(Stage.SELF_LIVE_SHOT, server);
                        binding(mc, mc.options.keyUse, GLFW.GLFW_PRESS);
                        mark("input fresh Use to confirm live Self shot");
                    }
                }
            }
            case SELF_LIVE_SHOT -> {
                if (age == 3) binding(mc, mc.options.keyUse, GLFW.GLFW_RELEASE);
                if (shotAt < 0 && client.loadout.equals(after)) {
                    shotAt = age;
                    mark("shot_sync live Self (health=" + client.health + ")");
                }
                if (shotAt > 0 && age - shotAt >= 74 && reached(client, server)) {
                    require(server.health < startHealth && client.health < startHealth,
                            "Live self shot must deal damage: " + client.health + " / " + server.health);
                    expected = after;
                    mark("verified live Self shot: health " + client.health);
                    finishClip();
                    return true;
                }
            }
            default -> throw new IllegalStateException("Unexpected revolver stage " + stage);
        }
        return false;
    }

    static boolean attachmentScreen(Minecraft mc) {
        return mc.screen instanceof GunAttachmentScreen;
    }

    /** Gate the next gesture on an actual framebuffer from each menu / prepared pose. */
    static void frameCaptured(Minecraft mc, LocalPlayer player, float partialTick) {
        shown |= switch (stage) {
            case TAP_OPEN -> attachmentScreen(mc);
            case WHEEL, SELF_LIVE_WHEEL -> scrolledAt >= 0 && GunAttachmentClient.controlsOpen();
            case PREPARE_SELF, SELF_LIVE_PREPARE -> pose(player, partialTick) >= 0.95F;
            case SHOT -> firing == Cartridge.BLANK && shotAt > 0 && pose(player, partialTick) >= 0.7F;
            default -> false;
        };
    }

    private static float pose(LocalPlayer player, float partialTick) {
        return GunAttachmentClient.selfPose(player, InteractionHand.MAIN_HAND, partialTick);
    }

    private static void startWheel(Minecraft mc, View server, Cartridge choice) {
        require(!GunAttachmentClient.controlsOpen() && mc.mouseHandler.isMouseGrabbed(), "Cannot start a fresh V hold");
        wheelCartridge = choice;
        scrolledAt = -1;
        enter(Stage.WHEEL, server);
        key(mc, GLFW.GLFW_KEY_V, GLFW.GLFW_PRESS);
        mark("input hold V");
    }

    private static void startShot(Minecraft mc, View server, Cartridge round) {
        require(expected.gun.chambers.get(expected.gun.index) == round, "Unexpected next chamber for " + round + ": " + expected);
        firing = round;
        after = new Loadout(expected.gun.fire(), expected.reserve);
        shotAt = -1;
        enter(Stage.SHOT, server);
        binding(mc, mc.options.keyUse, GLFW.GLFW_PRESS);
        mark("input fresh Use " + (round == Cartridge.BLANK ? "to confirm Self with " : "to fire ") + round);
    }

    private static int notches(Cartridge from, Cartridge to) {
        // Slots in the visible wheel: Standard, Tracer, Scatter, Blank, Self. One signed notch per event.
        int count = WHEEL_AMMO.size() + 1;
        int target = to == null ? WHEEL_AMMO.size() : WHEEL_AMMO.indexOf(to);
        int ahead = Math.floorMod(target - WHEEL_AMMO.indexOf(from), count);
        return ahead > count / 2 ? ahead - count : ahead;
    }

    private static void key(Minecraft mc, int key, int action) {
        mc.keyboardHandler.keyPress(mc.getWindow().getWindow(), key, GLFW.glfwGetKeyScancode(key), action, 0);
    }

    private static void tapKey(Minecraft mc, int key) {
        key(mc, key, GLFW.GLFW_PRESS);
        key(mc, key, GLFW.GLFW_RELEASE);
    }

    private static void tapBinding(Minecraft mc, KeyMapping binding) {
        binding(mc, binding, GLFW.GLFW_PRESS);
        binding(mc, binding, GLFW.GLFW_RELEASE);
    }

    private static void binding(Minecraft mc, KeyMapping binding, int action) {
        require(!binding.isUnbound(), "Unbound fixture control " + binding.getName());
        var input = binding.getKey();
        long window = mc.getWindow().getWindow();
        switch (input.getType()) {
            case KEYSYM -> key(mc, input.getValue(), action);
            case SCANCODE -> mc.keyboardHandler.keyPress(window, GLFW.GLFW_KEY_UNKNOWN, input.getValue(), action, 0);
            case MOUSE -> {
                // The raw button event is needed for a fresh Use edge; vanilla mapping clicks alone cannot confirm.
                var callback = GLFW.glfwSetMouseButtonCallback(window, null);
                require(callback != null, "Minecraft mouse button callback is not installed");
                GLFW.glfwSetMouseButtonCallback(window, callback);
                callback.invoke(window, input.getValue(), action, 0);
            }
        }
    }

    private static void scroll(Minecraft mc, int notches) {
        long window = mc.getWindow().getWindow();
        // GLFW has no getter. Restore immediately and invoke Minecraft's actual registered callback.
        var callback = GLFW.glfwSetScrollCallback(window, null);
        require(callback != null, "Minecraft scroll callback is not installed");
        GLFW.glfwSetScrollCallback(window, callback);
        for (int i = 0; i < Math.abs(notches); i++) callback.invoke(window, 0.0D, Integer.signum(notches));
    }

    private static void enter(Stage next, View server) {
        stage = next;
        age = 0;
        serverAt = server.tick;
        readyAt = -1;
        shown = false;
        entered = System.nanoTime();
    }

    private static void beginClip(Minecraft mc, String folder) {
        clip = folder;
        RevolverVisualFixture.beginCapture(mc, folder);
    }

    private static void finishClip() {
        RevolverVisualFixture.endCapture(clip);
        mark("verified clip: " + expected);
    }

    private static void mark(String message) {
        LOGGER.info("REVOLVER_VISUAL {} {} at {} ms", clip, message, RevolverVisualFixture.captureMillis());
    }

    private static boolean initial(View view) {
        return view.loadout != null && view.loadout.reserve.equals(INITIAL_RESERVE) && view.loadout.gun.shots == 0
                && view.loadout.gun.selection == Cartridge.STANDARD && view.loadout.gun.index == 0
                && view.loadout.gun.chambers.stream().allMatch(Objects::isNull);
    }

    private static boolean idle(View view) {
        return !view.crouching && !view.using && !view.cooldown && !view.attachment;
    }

    private static boolean healthy(View view) {
        return view.health == startHealth && view.hurt == 0;
    }

    private static void unchanged(View client, View server) {
        require(expected.equals(client.loadout) && expected.equals(server.loadout) && !client.cooldown && !server.cooldown,
                "Input changed the gun or reserve before a reload/shot: " + client + " / " + server + " expected " + expected);
    }

    private static boolean reached(View client, View server) {
        return after.equals(client.loadout) && after.equals(server.loadout);
    }

    private static void transitionOnly(View client, View server) {
        for (View view : List.of(client, server)) {
            Loadout seen = view.loadout;
            // Vanilla may deliver the gun and reserve slots separately; each must be either before or after.
            require(seen != null && (seen.gun.equals(expected.gun) || seen.gun.equals(after.gun))
                            && (seen.reserve.equals(expected.reserve) || seen.reserve.equals(after.reserve)),
                    "Unexpected gun/reserve transition: " + view + " expected " + expected + " -> " + after);
        }
    }

    private static void require(boolean condition, String detail) {
        if (!condition) throw new IllegalStateException("Revolver controls " + stage + ": " + detail);
    }

    private record View(long tick, int slot, Loadout loadout, boolean crouching, boolean using, boolean attachment,
                        boolean cooldown, float health, int hurt) {
        static View read(Player player) {
            var inventory = player.getInventory();
            // Always observe the original gun, even after the hotbar actually switches away from it.
            var stack = inventory.getItem(GUN_SLOT);
            Loadout loadout = null;
            if (stack.getItem() instanceof FirearmItem firearm) {
                Gun gun = new Gun(FirearmItem.selectedCartridge(stack), firearm.cylinderIndex(stack), FirearmItem.shotSequence(stack),
                        IntStream.range(0, RevolverItem.CAPACITY).mapToObj(i -> firearm.chamber(stack, i)).toList());
                loadout = new Loadout(gun, WHEEL_AMMO.stream().map(c -> inventory.countItem(c.item())).toList());
            }
            return new View(player.level().getGameTime(), inventory.selected, loadout, player.isShiftKeyDown(), player.isUsingItem(),
                    player.containerMenu instanceof GunAttachmentMenu, player.getCooldowns().isOnCooldown(WonderlandItems.REVOLVER.get()),
                    player.getHealth(), player.hurtTime);
        }
    }

    private record Loadout(Gun gun, List<Integer> reserve) {
        Loadout seat(Cartridge round) {
            int type = WHEEL_AMMO.indexOf(round);
            var newReserve = new ArrayList<>(reserve);
            require(newReserve.get(type) == 1 && gun.selection == round, "Expected one selected reserve round of " + round);
            newReserve.set(type, 0);
            int loaded = (int) gun.chambers.stream().filter(Objects::nonNull).count();
            int slot = (gun.index + loaded) % RevolverItem.CAPACITY;
            return new Loadout(new Gun(round, gun.index, gun.shots, gun.withChamber(slot, round)), List.copyOf(newReserve));
        }
    }

    private record Gun(Cartridge selection, int index, int shots, List<Cartridge> chambers) {
        Gun select(Cartridge round) {
            return new Gun(round, index, shots, chambers);
        }

        Gun fire() {
            return new Gun(selection, (index + 1) % RevolverItem.CAPACITY, shots + 1, withChamber(index, null));
        }

        List<Cartridge> withChamber(int slot, Cartridge round) {
            var copy = new ArrayList<>(chambers);
            copy.set(slot, round);
            return Collections.unmodifiableList(copy);
        }
    }

    private RevolverControlsFixture() {}
}
