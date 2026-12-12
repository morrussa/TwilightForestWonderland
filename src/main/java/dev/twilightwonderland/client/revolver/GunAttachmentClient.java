package dev.twilightwonderland.client.revolver;

import com.mojang.blaze3d.platform.InputConstants;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.client.guillotine.GuillotineCinematicClient;
import dev.twilightwonderland.client.revolver.RevolverInputState.Feedback;
import dev.twilightwonderland.client.revolver.RevolverInputState.Phase;
import dev.twilightwonderland.combat.revolver.Cartridge;
import dev.twilightwonderland.combat.revolver.FirearmItem;
import dev.twilightwonderland.combat.revolver.GunAttachments;
import dev.twilightwonderland.combat.revolver.RevolverSounds;
import dev.twilightwonderland.combat.revolver.menu.GunAttachmentMenus;
import dev.twilightwonderland.combat.revolver.menu.GunAttachmentNetwork;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.client.settings.KeyConflictContext;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import org.lwjgl.glfw.GLFW;

import java.util.List;
import java.util.UUID;

@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT)
public final class GunAttachmentClient {
    private static final KeyMapping OPEN_ATTACHMENTS = new KeyMapping("key.twilight_wonderland.gun_attachments",
            KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_V, KeyMapping.CATEGORY_INVENTORY);
    static final List<Cartridge> CARTRIDGES = List.of(Cartridge.STANDARD, Cartridge.TRACER, Cartridge.BRINE, Cartridge.SCATTER, Cartridge.BLANK);
    private static final int WHEEL_TIMEOUT = 120;
    private static final int PREPARE_TIMEOUT = 80;
    private static final int CONFIRM_TIMEOUT = 40;
    private static final RevolverInputState INPUT = new RevolverInputState();
    private static long ticks;
    private static long nextRequest;
    private static long request;
    private static UUID authorization;
    private static HeldGun gun;
    private static boolean allowShotSync;

    @Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class Registration {
        @SubscribeEvent
        public static void registerKeys(RegisterKeyMappingsEvent event) {
            event.register(OPEN_ATTACHMENTS);
        }

        @SubscribeEvent
        public static void clientSetup(FMLClientSetupEvent event) {
            event.enqueueWork(() -> MenuScreens.register(GunAttachmentMenus.GUN_ATTACHMENTS.get(), GunAttachmentScreen::new));
        }
    }

    @SubscribeEvent
    public static void keyboard(InputEvent.Key event) {
        input(InputConstants.getKey(event.getKey(), event.getScanCode()), event.getAction());
    }

    @SubscribeEvent
    public static void mouseButton(InputEvent.MouseButton.Post event) {
        if (event.getAction() != GLFW.GLFW_RELEASE) {
            input(InputConstants.Type.MOUSE.getOrCreate(event.getButton()), event.getAction());
        }
    }

    @SubscribeEvent(receiveCanceled = true)
    public static void mouseRelease(InputEvent.MouseButton.Pre event) {
        if (event.getAction() == GLFW.GLFW_RELEASE) {
            input(InputConstants.Type.MOUSE.getOrCreate(event.getButton()), event.getAction());
        }
    }

    private static void input(InputConstants.Key key, int action) {
        if (key.equals(InputConstants.UNKNOWN)) return;
        Minecraft mc = Minecraft.getInstance();
        validate(mc);
        KeyMapping use = mc.options.keyUse;
        if (action == GLFW.GLFW_RELEASE) {
            if (key.equals(use.getKey())) releaseUse(use);
            if (key.equals(OPEN_ATTACHMENTS.getKey())) INPUT.releaseMenu();
            return;
        }
        if (action == GLFW.GLFW_REPEAT) {
            if (key.equals(use.getKey()) && INPUT.blocksUse()) {
                INPUT.fenceUse(use.isDown());
                drainClicks(use);
            }
            return;
        }
        if (action != GLFW.GLFW_PRESS) return;

        // Vanilla applies hotbar, drop and swap clicks later in handleKeybinds. Revoke first, even
        // if two inputs in the same frame would switch back before the next inventory snapshot.
        boolean switching = INPUT.active() && changesHeldItem(mc, key);
        if (switching) stop(mc, Feedback.NONE);
        boolean menuClaimed = !switching && OPEN_ATTACHMENTS.isDown() && OPEN_ATTACHMENTS.isActiveAndMatches(key) && pressMenu(mc);
        if (use.isDown() && use.isActiveAndMatches(key)) {
            if (menuClaimed || switching) {
                INPUT.fenceUse(true);
                drainClicks(use);
            } else if (INPUT.pressUse()) {
                drainClicks(use);
            }
        }
    }

    private static boolean pressMenu(Minecraft mc) {
        if (INPUT.active()) {
            stop(mc, Feedback.NONE);
            return true;
        }
        if (!inGame(mc)) return false;
        ItemStack stack = mc.player.getMainHandItem();
        if (stack.getCount() != 1 || !(stack.getItem() instanceof FirearmItem)) return false;
        gun = new HeldGun(mc.player, mc.level, mc.player.getInventory().selected, stack, FirearmItem.shotSequence(stack));
        allowShotSync = false;
        INPUT.pressMenu(ticks);
        fenceUse(mc.options.keyUse);
        return true;
    }

    private static boolean changesHeldItem(Minecraft mc, InputConstants.Key key) {
        if (mc.options.keyDrop.isActiveAndMatches(key) || mc.options.keySwapOffhand.isActiveAndMatches(key)) return true;
        for (int i = 0; i < mc.options.keyHotbarSlots.length; i++) {
            if (i != gun.slot && mc.options.keyHotbarSlots[i].isActiveAndMatches(key)) return true;
        }
        return false;
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void scroll(InputEvent.MouseScrollingEvent event) {
        Minecraft mc = Minecraft.getInstance();
        validate(mc);
        double delta = event.getScrollDelta();
        if (INPUT.scroll(delta, CARTRIDGES.size() + 1)) {
            if (mc.player != null && RevolverSounds.WHEEL_TICK.isPresent()) {
                mc.player.playSound(RevolverSounds.WHEEL_TICK.get(), 0.42F, 1.04F);
            }
            event.setCanceled(true);
        } else if (INPUT.active() && delta != 0) stop(mc, Feedback.NONE);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void blockVanillaUse(InputEvent.InteractionKeyMappingTriggered event) {
        if (event.isUseItem() && INPUT.blocksUse()) {
            // Also catches held-Use dispatch and any queued use not produced by a native press.
            event.setCanceled(true);
            event.setSwingHand(false);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void screenOpening(ScreenEvent.Opening event) {
        stop(Minecraft.getInstance(), Feedback.NONE);
    }

    @SubscribeEvent(receiveCanceled = true)
    public static void releaseInScreen(ScreenEvent.KeyReleased.Pre event) {
        KeyMapping use = Minecraft.getInstance().options.keyUse;
        if (use.matches(event.getKeyCode(), event.getScanCode())) releaseUse(use);
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        clearRequest();
        INPUT.cancel();
        INPUT.releaseUse();
        INPUT.clearPose();
        gun = null;
    }

    @SubscribeEvent
    public static void clientTick(TickEvent.ClientTickEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (event.phase == TickEvent.Phase.START) {
            validate(mc);
            drainClicks(OPEN_ATTACHMENTS);
            if (INPUT.blocksUse()) fenceUse(mc.options.keyUse);
            return;
        }

        ticks++;
        // Run commits after vanilla has applied hotbar/screen input for this tick.
        validate(mc);
        if (INPUT.wheelDue(ticks)) {
            if (mc.player.isUsingItem()) {
                stop(mc, Feedback.NONE);
            } else {
                int current = CARTRIDGES.indexOf(FirearmItem.selectedCartridge(gun.stack));
                INPUT.openWheel(Math.max(0, current), ticks + WHEEL_TIMEOUT);
                if (RevolverSounds.WHEEL_TICK.isPresent()) {
                    mc.player.playSound(RevolverSounds.WHEEL_TICK.get(), 0.40F, 0.92F);
                }
                request = ++nextRequest;
                GunAttachmentNetwork.sendWheelStart(request, gun.slot);
            }
        }
        switch (INPUT.phase()) {
            case TAP_RELEASED -> {
                int slot = gun.slot;
                boolean hasMounts = !GunAttachments.slots(gun.stack).isEmpty();
                INPUT.cancel();
                if (hasMounts) GunAttachmentNetwork.sendOpenRequest(slot);
            }
            case CHOICE_RELEASED -> applyChoice(mc);
            case CONFIRM_PRESSED -> {
                INPUT.confirmationSent(ticks + CONFIRM_TIMEOUT);
                allowShotSync = true;
                GunAttachmentNetwork.sendSelfConfirmation(request, authorization);
            }
            default -> {}
        }
        INPUT.tickPose(ticks);
        if (!INPUT.active() && !INPUT.hasPose() && INPUT.feedback() == Feedback.NONE) gun = null;
    }

    private static void applyChoice(Minecraft mc) {
        if (INPUT.choice() == CARTRIDGES.size()) {
            if (mc.options.keyUse.isUnbound()) {
                stop(mc, Feedback.UNAVAILABLE);
                return;
            }
            INPUT.prepare(ticks + PREPARE_TIMEOUT);
            GunAttachmentNetwork.sendPrepareSelf(request);
        } else {
            GunAttachmentNetwork.sendCartridgeChoice(request, CARTRIDGES.get(INPUT.choice()));
            clearRequest();
            INPUT.cancel();
        }
    }

    public static void receiveStatus(long id, GunAttachmentNetwork.Status status, UUID token) {
        Minecraft mc = Minecraft.getInstance();
        validate(mc);
        if (id == 0 || id != request) return;
        switch (status) {
            case PREPARED -> {
                if (token != null && INPUT.authorize()) authorization = token;
            }
            case FIRED -> {
                if (INPUT.phase() != Phase.CONFIRMING) return;
                clearRequest();
                INPUT.finish(Feedback.FIRED, ticks);
            }
            case REJECTED -> {
                clearRequest();
                if (INPUT.selfAction()) INPUT.finish(Feedback.UNAVAILABLE, ticks);
                else INPUT.cancel();
            }
        }
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void renderControls(RenderGuiEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (!inGame(mc) || gun == null || !gun.matches(mc.player, allowShotSync)) return;
        var menuKey = OPEN_ATTACHMENTS.getTranslatedKeyMessage();
        if (INPUT.phase() == Phase.WHEEL) {
            Cartridge current = FirearmItem.selectedCartridge(gun.stack);
            RevolverControlOverlay.wheel(event.getGuiGraphics(), mc.font, INPUT.choice(), current, menuKey);
        } else {
            RevolverControlOverlay.selfPrompt(event.getGuiGraphics(), mc.font, INPUT, menuKey,
                    mc.options.keyUse.getTranslatedKeyMessage());
        }
    }

    /** First-person blend for the main-hand self-action pose, including its feedback and return. */
    public static float selfPose(LocalPlayer player, InteractionHand hand, float partialTick) {
        if (hand != InteractionHand.MAIN_HAND || gun == null || !gun.matches(player, allowShotSync)) return 0.0F;
        return INPUT.pose(partialTick);
    }

    /** Whether the wheel, self-action prompt, or its returning pose replaces the extra gun reticle. */
    public static boolean controlsOpen() {
        Minecraft mc = Minecraft.getInstance();
        return inGame(mc) && gun != null && gun.matches(mc.player, allowShotSync)
                && (INPUT.hasPose() || INPUT.feedback() != Feedback.NONE || switch (INPUT.phase()) {
            case WHEEL, CHOICE_RELEASED, PREPARING, READY, CONFIRM_PRESSED, CONFIRMING -> true;
            default -> false;
        });
    }

    private static void validate(Minecraft mc) {
        if (gun == null) return;
        if (!inGame(mc) || !gun.matches(mc.player, allowShotSync)
                || (request != 0 && mc.player.isUsingItem())) {
            stop(mc, Feedback.NONE);
            if (!gun.matches(mc.player, allowShotSync)) {
                INPUT.clearPose();
                gun = null;
            }
        } else if (INPUT.expired(ticks)) {
            stop(mc, INPUT.selfAction() ? Feedback.UNAVAILABLE : Feedback.NONE);
        }
    }

    private static boolean inGame(Minecraft mc) {
        LocalPlayer player = mc.player;
        return player != null && mc.level != null && mc.getConnection() != null && player.isAlive() && !player.isRemoved()
                && !player.isSpectator() && !player.isSleeping() && !player.isHandsBusy()
                && player.containerMenu == player.inventoryMenu && mc.screen == null && mc.getOverlay() == null
                && mc.isWindowActive() && mc.mouseHandler.isMouseGrabbed() && !mc.options.hideGui
                && !GuillotineCinematicClient.isLockingInput();
    }

    private static void stop(Minecraft mc, Feedback feedback) {
        if (INPUT.active()) fenceUse(mc.options.keyUse);
        if (request != 0 && mc.getConnection() != null && mc.getConnection().getConnection().isConnected()) {
            GunAttachmentNetwork.sendCancel(request);
        }
        clearRequest();
        if (feedback == Feedback.NONE) INPUT.cancel();
        else INPUT.finish(feedback, ticks);
    }

    private static void clearRequest() {
        request = 0;
        authorization = null;
    }

    private static void fenceUse(KeyMapping use) {
        INPUT.fenceUse(use.isDown());
        drainClicks(use);
    }

    private static void releaseUse(KeyMapping use) {
        if (INPUT.blocksUse()) use.setDown(false);
        INPUT.releaseUse();
    }

    private static void drainClicks(KeyMapping key) {
        while (key.consumeClick()) {}
    }

    private record HeldGun(LocalPlayer player, ClientLevel level, int slot, ItemStack stack, int shotSequence) {
        boolean matches(LocalPlayer candidate, boolean allowShotSync) {
            if (player != candidate || candidate.level() != level || candidate.getInventory().selected != slot) return false;
            ItemStack held = candidate.getMainHandItem();
            // Only the visual/result phase may survive vanilla's slot update for our acknowledged shot.
            return held.getCount() == 1 && (held == stack || allowShotSync && held.getItem() == stack.getItem()
                    && FirearmItem.shotSequence(held) == shotSequence + 1);
        }
    }

    private GunAttachmentClient() {}
}
