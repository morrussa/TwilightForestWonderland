package dev.twilightwonderland.client.grapple;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.bond.NpcBondManager;
import dev.twilightwonderland.bond.WonderlandNpc;
import dev.twilightwonderland.grapple.GrappleBonuses;
import dev.twilightwonderland.grapple.BossPin;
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
        private boolean retracting;

        Entry(int entityId) {
            this.entityId = entityId;
        }

        void updateAnchor(GrappleManager.Phase phase, Vec3 pos, Direction face) {
            // Keep the last attachment for the returning claw, including subsequent idle/cooldown packets.
            if (phase != GrappleManager.Phase.IDLE) {
                anchorPos = pos;
                anchorFace = face;
            }
        }

        boolean deployed(float pt) {
            return phase != GrappleManager.Phase.IDLE || (retracting && ticksInPhase + pt < HarpoonMotion.RETURN);
        }

        HarpoonMotion motion(float pt) {
            float age = ticksInPhase + pt;
            if (phase == GrappleManager.Phase.IDLE) return retracting ? HarpoonMotion.retract(age) : HarpoonMotion.REST;
            return HarpoonMotion.cast(age, tension, phase.pulling());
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

    // Local HUD reticle aim preview
    private static boolean aimValid;
    private static boolean aimLedgeReady;
    private static double aimDistance;

    public static void applyHatterBond(int bond) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) return;
        var record = NpcBondManager.get(player, WonderlandNpc.MAD_HATTER);
        record.setBond(bond);
        NpcBondManager.save(player, WonderlandNpc.MAD_HATTER, record);
    }

    public static void applySync(int entityId, GrappleManager.Phase phase, GrappleMode mode,
                                 Vec3 anchorPos, Direction anchorFace, double ropeLength,
                                 double maxTetherLength, int cooldownTicks, int maxCooldownTicks,
                                 boolean rightArm, float tension) {
        Entry e = ENTRIES.computeIfAbsent(entityId, Entry::new);
        if (e.phase != phase) {
            e.ticksInPhase = 0;
            e.retracting = phase == GrappleManager.Phase.IDLE;
        }
        e.phase = phase;
        e.mode = mode;
        e.updateAnchor(phase, anchorPos, anchorFace);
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
        return Mth.rotLerp(partialTick, prevWinchDeg, winchDeg);
    }

    public static float spoolAngle(float partialTick) {
        return Mth.rotLerp(partialTick, prevSpoolDeg, spoolDeg);
    }

    public static float modeTilt(float partialTick) {
        return Mth.lerp(partialTick, prevModeTilt, modeTilt);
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

        Entry local = ENTRIES.get(player.getId());
        ItemStack stack = HatterGrappleHookItem.findInHotbarOrHands(player);
        GrappleMode mode = stack.isEmpty() ? GrappleMode.SWING : HatterGrappleHookItem.getMode(stack);

        float targetTilt = mode == GrappleMode.SEAT_ANCHOR ? 1.0F : 0.0F;
        modeTilt += (targetTilt - modeTilt) * 0.25F;

        if (local != null && local.phase == GrappleManager.Phase.SWINGING) {
            winchDeg = (winchDeg + 28.0F + local.tension * 26.0F) % 360.0F;
        } else if (local != null && local.phase.pulling()) {
            spoolDeg = (spoolDeg + 42.0F) % 360.0F;
            winchDeg = (winchDeg + 14.0F) % 360.0F;
        } else if (local != null && (local.phase == GrappleManager.Phase.SEAT_ANCHORED || local.phase.boss())) {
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
            var target = mode == GrappleMode.SEAT_ANCHOR && !player.isShiftKeyDown() && !isLocalActive()
                    ? BossPin.pick(player, range) : null;
            if (target != null) {
                aimValid = BossPin.eligible(player, target.getEntity());
                aimDistance = aimValid ? player.getEyePosition().distanceTo(target.getLocation()) : 0;
                aimLedgeReady = false;
                return;
            }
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
