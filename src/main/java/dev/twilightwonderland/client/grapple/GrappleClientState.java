package dev.twilightwonderland.client.grapple;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.grapple.GrappleBonuses;
import dev.twilightwonderland.grapple.GrappleManager;
import dev.twilightwonderland.grapple.GrappleMode;
import dev.twilightwonderland.grapple.HatterGrappleHookItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.Collection;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Client mirror of active grapples (local + remote players), aim-target telemetry, and smooth mechanical spin state. */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT)
public final class GrappleClientState {

    public static final class Entry {
        public final int entityId;
        public GrappleManager.Phase phase = GrappleManager.Phase.IDLE;
        public GrappleMode mode = GrappleMode.SWING;
        public Vec3 anchorPos = Vec3.ZERO;
        public Direction anchorFace = Direction.UP;
        public double ropeLength;
        public double maxTetherLength = 24.0D;
        public int cooldownTicks;
        public int maxCooldownTicks = 1;
        public boolean rightArm = true;
        public float tension;
        public int ticksInPhase;

        Entry(int entityId) {
            this.entityId = entityId;
        }
    }

    private static final Map<Integer, Entry> ENTRIES = new ConcurrentHashMap<>();

    // Local first-person visual animation state
    private static float prevWinchDeg;
    private static float winchDeg;
    private static float prevSpoolDeg;
    private static float spoolDeg;
    private static float prevModeTilt;
    private static float modeTilt;
    private static float prevClawRecoil;
    private static float clawRecoil;

    // Local HUD reticle aim preview
    private static boolean aimValid;
    private static boolean aimLedgeReady;
    private static double aimDistance;

    public static void applySync(int entityId, GrappleManager.Phase phase, GrappleMode mode,
                                 Vec3 anchorPos, Direction anchorFace, double ropeLength,
                                 double maxTetherLength, int cooldownTicks, int maxCooldownTicks,
                                 boolean rightArm, float tension) {
        Entry e = ENTRIES.computeIfAbsent(entityId, Entry::new);
        boolean wasActive = e.phase != GrappleManager.Phase.IDLE;
        if (e.phase != phase) {
            e.ticksInPhase = 0;
            Minecraft mc = Minecraft.getInstance();
            if (mc.player != null && mc.player.getId() == entityId) {
                if (wasActive && phase == GrappleManager.Phase.IDLE) {
                    clawRecoil = 1.0F; // Crisp snap-back recoil into socket
                }
            }
        }
        e.phase = phase;
        e.mode = mode;
        e.anchorPos = anchorPos;
        e.anchorFace = anchorFace;
        e.ropeLength = ropeLength;
        e.maxTetherLength = maxTetherLength;
        e.cooldownTicks = cooldownTicks;
        e.maxCooldownTicks = Math.max(1, maxCooldownTicks);
        e.rightArm = rightArm;
        e.tension = tension;
    }

    public static Collection<Entry> entries() {
        return ENTRIES.values();
    }

    @Nullable
    public static Entry localEntry() {
        LocalPlayer player = Minecraft.getInstance().player;
        return player == null ? null : ENTRIES.get(player.getId());
    }

    public static boolean isLocalActive() {
        Entry e = localEntry();
        return e != null && e.phase != GrappleManager.Phase.IDLE;
    }

    public static boolean isLocalSwinging() {
        Entry e = localEntry();
        return e != null && e.phase == GrappleManager.Phase.SWINGING;
    }

    public static boolean isLocalSeatAnchored() {
        Entry e = localEntry();
        return e != null && e.phase == GrappleManager.Phase.SEAT_ANCHORED;
    }

    public static float winchAngle(float partialTick) {
        return Mth.lerp(partialTick, prevWinchDeg, winchDeg);
    }

    public static float spoolAngle(float partialTick) {
        return Mth.lerp(partialTick, prevSpoolDeg, spoolDeg);
    }

    public static float modeTilt(float partialTick) {
        return Mth.lerp(partialTick, prevModeTilt, modeTilt);
    }

    public static float clawRecoil(float partialTick) {
        return Mth.lerp(partialTick, prevClawRecoil, clawRecoil);
    }

    public static boolean aimValid() {
        return aimValid;
    }

    public static boolean aimLedgeReady() {
        return aimLedgeReady;
    }

    public static double aimDistance() {
        return aimDistance;
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) {
            ENTRIES.clear();
            return;
        }

        for (Entry e : ENTRIES.values()) {
            e.ticksInPhase++;
            if (e.cooldownTicks > 0) e.cooldownTicks--;
        }

        prevWinchDeg = winchDeg;
        prevSpoolDeg = spoolDeg;
        prevModeTilt = modeTilt;
        prevClawRecoil = clawRecoil;

        Entry local = ENTRIES.get(player.getId());
        ItemStack stack = HatterGrappleHookItem.findInHotbarOrHands(player);
        GrappleMode mode = stack.isEmpty() ? GrappleMode.SWING : HatterGrappleHookItem.getMode(stack);

        float targetTilt = mode == GrappleMode.SEAT_ANCHOR ? 1.0F : 0.0F;
        modeTilt += (targetTilt - modeTilt) * 0.25F;
        clawRecoil *= 0.62F;
        if (clawRecoil < 0.01F) clawRecoil = 0.0F;

        if (local != null && local.phase == GrappleManager.Phase.SWINGING) {
            winchDeg = (winchDeg + 28.0F + local.tension * 26.0F) % 360.0F;
        } else if (local != null && local.phase == GrappleManager.Phase.SEAT_PULLING) {
            spoolDeg = (spoolDeg + 42.0F) % 360.0F;
            winchDeg = (winchDeg + 14.0F) % 360.0F;
        } else if (local != null && local.phase == GrappleManager.Phase.SEAT_ANCHORED) {
            spoolDeg = (spoolDeg + 3.5F + local.tension * 10.0F) % 360.0F;
        } else if (mode == GrappleMode.SWING) {
            winchDeg = (winchDeg + 1.2F) % 360.0F;
        } else {
            spoolDeg = (spoolDeg + 1.5F) % 360.0F;
        }

        // Update live crosshair solid-block aim telemetry when holding the hook
        if (HatterGrappleHookItem.heldHand(player) != null) {
            double range = mode == GrappleMode.SWING
                    ? GrappleBonuses.swingRange(player)
                    : GrappleBonuses.seatPlantRange(player);
            BlockHitResult hit = GrappleManager.raycastSolidBlock(player, range);
            if (hit != null) {
                aimValid = true;
                aimDistance = player.getEyePosition().distanceTo(hit.getLocation());
                aimLedgeReady = mode == GrappleMode.SWING && GrappleManager.isLedgeClear(player, hit.getBlockPos());
            } else {
                aimValid = false;
                aimLedgeReady = false;
                aimDistance = 0.0D;
            }
        } else {
            aimValid = false;
            aimLedgeReady = false;
            aimDistance = 0.0D;
        }
    }

    @SubscribeEvent
    public static void onDisconnect(ClientPlayerNetworkEvent.LoggingOut event) {
        ENTRIES.clear();
    }

    @SubscribeEvent
    public static void onLevelUnload(LevelEvent.Unload event) {
        ENTRIES.clear();
    }

    private GrappleClientState() {}
}
