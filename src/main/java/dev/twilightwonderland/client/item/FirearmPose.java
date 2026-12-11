package dev.twilightwonderland.client.item;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.client.revolver.GunAttachmentClient;
import dev.twilightwonderland.combat.revolver.Cartridge;
import dev.twilightwonderland.combat.revolver.CylinderData;
import dev.twilightwonderland.combat.revolver.FirearmItem;
import dev.twilightwonderland.combat.revolver.RevolverItem;
import dev.twilightwonderland.combat.revolver.RevolverTiming;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.jetbrains.annotations.Nullable;

@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT)
public final class FirearmPose {
    private static final HandMotion MAIN = new HandMotion();
    private static final HandMotion OFF = new HandMotion();
    private static final RevolverLocomotion.Tracker LOCOMOTION = new RevolverLocomotion.Tracker();
    private static LocalPlayer owner;
    private static ClientLevel level;
    private static long ticks;

    @SubscribeEvent
    public static void sample(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        updateOwner(mc);
        LocalPlayer player = mc.player;
        if (player == null || !player.isAlive() || mc.isPaused()) return;
        ticks++;
        long time = player.level().getGameTime();
        LOCOMOTION.tick(player);
        MAIN.sample(player, InteractionHand.MAIN_HAND, player.getMainHandItem(), time, ticks);
        OFF.sample(player, InteractionHand.OFF_HAND, player.getOffhandItem(), time, ticks);
    }

    public static float cylinderOpen(ItemStack stack, @Nullable LivingEntity entity) {
        if (entity == null || !entity.isUsingItem() || entity.getItemInHand(entity.getUsedItemHand()) != stack) return 0.0F;
        if (entity != Minecraft.getInstance().player) return 1.0F;
        return RevolverTiming.cylinderOpen(entity.getTicksUsingItem(), stack.getUseDuration()) >= 0.5F ? 1.0F : 0.0F;
    }

    private static boolean reloading(LocalPlayer player, InteractionHand hand, ItemStack stack) {
        return player.isUsingItem() && player.getUsedItemHand() == hand && player.getUseItem().is(stack.getItem());
    }

    @Nullable
    static HandFrame capture(LocalPlayer player, InteractionHand hand, ItemStack drawn, float partialTick) {
        if (!(drawn.getItem() instanceof RevolverItem revolver)) return null;
        updateOwner(Minecraft.getInstance());
        ItemStack stack = player.getItemInHand(hand);
        if (!stack.is(revolver)) return null;
        HumanoidArm arm = hand == InteractionHand.MAIN_HAND ? player.getMainArm() : player.getMainArm().getOpposite();
        float side = arm == HumanoidArm.RIGHT ? 1.0F : -1.0F;
        float spareSide = -side;
        HandMotion motion = hand == InteractionHand.MAIN_HAND ? MAIN : OFF;
        int currentSlot = slot(player, hand);
        boolean matches = motion.matches(stack, currentSlot);
        if (!matches) motion.reload.reset();
        double now = ticks + (double) partialTick;
        long gameTime = player.level().getGameTime();
        float age = motion.shotAge(stack, currentSlot, gameTime, now, side);
        float dryAge = motion.dryAge(stack, currentSlot, gameTime, now);
        CylinderData chambers = revolver.cylinder(stack);
        int first = chambers.index();
        int loaded = chambers.loaded();
        var frame = RevolverReloadMotion.idle(first, loaded, spareSide);
        boolean using = reloading(player, hand, stack);
        float opening = 0.0F;
        if (using || motion.reload.returning(now)) {
            float elapsed = using ? player.getTicksUsingItem() + partialTick : -1.0F;
            if (using) {
                opening = RevolverTiming.openingProgress(elapsed);
                frame = RevolverReloadMotion.keyframe(elapsed, player.getUseItem().getUseDuration(),
                        first, loaded, revolver.reloadCommitted(stack), spareSide);
            }
            frame = motion.reload.sample(frame, elapsed, now);
        } else {
            motion.reload.reset();
        }
        float strength = !using && age < RevolverRecoil.SETTLE_TICKS
                ? revolver.tuning(stack).recoil() * (1.0F - frame.open()) : 0.0F;
        Cartridge firedCartridge = FirearmItem.lastShotCartridge(stack);
        var recoil = RevolverRecoil.sample(age, strength, firedCartridge);
        if (!using && frame.open() < 0.05F && dryAge < RevolverRecoil.DRY_TICKS) {
            recoil = recoil.add(RevolverRecoil.dryFire(dryAge));
        }
        float inward = GunAttachmentClient.selfPose(player, hand, partialTick);
        float time = gameTime % 128 + partialTick;
        var mechanism = RevolverMechanism.sample(loaded > 0, frame.open(), using ? Float.POSITIVE_INFINITY : age,
                using ? Float.POSITIVE_INFINITY : dryAge, inward, time);
        boolean suppressSprint = using || frame.animated() || inward > 0.01F
                || age < 10.0F || dryAge < RevolverRecoil.DRY_TICKS;
        boolean suppressSway = using || frame.animated() || inward > 0.01F;
        var locomotion = LOCOMOTION.sample(partialTick, side, suppressSprint, suppressSway);
        return new HandFrame(drawn, arm, frame, chambers, FirearmItem.selectedCartridge(stack),
                recoil, RevolverDrum.sample(FirearmItem.shotSequence(stack), age),
                mechanism, opening, locomotion);
    }

    static RevolverRecoil.Camera cameraKick(LocalPlayer player, float partialTick, float effectScale) {
        if (effectScale <= 0.0F) return RevolverRecoil.Camera.REST;
        double now = ticks + (double) partialTick;
        long gameTime = player.level().getGameTime();
        var total = RevolverRecoil.Camera.REST;
        for (InteractionHand hand : InteractionHand.values()) {
            ItemStack stack = player.getItemInHand(hand);
            if (!(stack.getItem() instanceof RevolverItem revolver)) continue;
            HandMotion motion = hand == InteractionHand.MAIN_HAND ? MAIN : OFF;
            float side = (player.getMainArm() == HumanoidArm.RIGHT) == (hand == InteractionHand.MAIN_HAND) ? 1.0F : -1.0F;
            float age = motion.shotAge(stack, slot(player, hand), gameTime, now, side);
            if (!(age < RevolverRecoil.SETTLE_TICKS)) continue;
            var kick = RevolverRecoil.camera(age, revolver.tuning(stack).recoil() * effectScale,
                    FirearmItem.lastShotCartridge(stack));
            total = total.add(new RevolverRecoil.Camera(kick.pitch(), side * kick.yaw(), side * kick.roll(), kick.fov()));
        }
        return total;
    }

    static RevolverDraw.Offset draw(LocalPlayer player, InteractionHand hand, ItemStack shown, float partialTick) {
        HandMotion motion = hand == InteractionHand.MAIN_HAND ? MAIN : OFF;
        boolean current = shown == player.getItemInHand(hand);
        if (!motion.matches(shown, slot(player, hand))) return current ? RevolverDraw.sample(0) : RevolverDraw.Offset.REST;
        var offset = motion.draw.shown(ticks + (double) partialTick, current);
        if (ticks > 2 && motion.draw.consumeSpinStarted()) {
            RevolverReloadPresentation.INSTANCE.onDrawSpin();
        }
        return offset;
    }

    static void reset() {
        MAIN.reset();
        OFF.reset();
        LOCOMOTION.reset();
        owner = null;
        level = null;
    }

    private static void updateOwner(Minecraft mc) {
        if (owner == mc.player && level == mc.level) return;
        reset();
        owner = mc.player;
        level = mc.level;
    }

    private static int slot(LocalPlayer player, InteractionHand hand) {
        return hand == InteractionHand.MAIN_HAND ? player.getInventory().selected : -1;
    }

    record HandFrame(ItemStack stack, HumanoidArm arm, RevolverReloadMotion.Frame reload, CylinderData chambers,
                     Cartridge loading, RevolverRecoil.State recoil, RevolverDrum drum,
                     RevolverMechanism.State mechanism, float opening, RevolverLocomotion.Pose locomotion) {}

    private static final class HandMotion {
        private final RevolverReloadMotion.Playback reload = new RevolverReloadMotion.Playback();
        private final RevolverDraw.Playback draw = new RevolverDraw.Playback();
        private Item item;
        private int slot;
        private int sequence;
        private double shotStart = Double.NaN;
        private int drySequence;
        private double dryStart = Double.NaN;
        private int idleTicks;

        private void sample(LocalPlayer player, InteractionHand hand, ItemStack stack, long time, double now) {
            if (!(stack.getItem() instanceof RevolverItem)) {
                reset();
                return;
            }
            int currentSlot = FirearmPose.slot(player, hand);
            int next = FirearmItem.shotSequence(stack);
            int nextDry = FirearmItem.drySequence(stack);
            if (!matches(stack, currentSlot)) {
                reset();
                sequence = next;
                drySequence = nextDry;
            } else {
                if (next != sequence) {
                    float side = (player.getMainArm() == HumanoidArm.RIGHT) == (hand == InteractionHand.MAIN_HAND) ? 1.0F : -1.0F;
                    latchShot(stack, next, time, now, side);
                } else if (!Double.isNaN(shotStart) && now - shotStart >= RevolverRecoil.SETTLE_TICKS) {
                    shotStart = Double.NaN;
                }
                if (nextDry != drySequence) {
                    dryStart = freshDry(stack, nextDry, time) ? now : Double.NaN;
                    drySequence = nextDry;
                } else if (!Double.isNaN(dryStart) && now - dryStart >= RevolverRecoil.DRY_TICKS) {
                    dryStart = Double.NaN;
                }
            }
            item = stack.getItem();
            slot = currentSlot;
            if (reloading(player, hand, stack)) {
                idleTicks = 0;
            } else if (idleTicks <= RevolverReloadMotion.RETURN_TICKS && ++idleTicks > RevolverReloadMotion.RETURN_TICKS) {
                reload.reset();
            }
        }

        private boolean matches(ItemStack stack, int slot) {
            return item == stack.getItem() && this.slot == slot;
        }

        private boolean freshShot(ItemStack stack, int next, long time) {
            return next == sequence + 1 && FirearmItem.shotAge(stack, time, 0.0F) < 10.0F;
        }

        private boolean freshDry(ItemStack stack, int next, long time) {
            return next == drySequence + 1 && FirearmItem.dryAge(stack, time, 0.0F) < 8.0F;
        }

        private void latchShot(ItemStack stack, int next, long time, double now, float side) {
            boolean fresh = freshShot(stack, next, time);
            sequence = next;
            shotStart = fresh ? now : Double.NaN;
            if (fresh && FirearmItem.lastShotSelf(stack)) {
                RevolverReloadPresentation.INSTANCE.onSelfShot(FirearmItem.lastShotCartridge(stack), side);
            }
        }

        private float shotAge(ItemStack stack, int slot, long time, double now, float side) {
            if (!matches(stack, slot)) return Float.POSITIVE_INFINITY;
            int next = FirearmItem.shotSequence(stack);
            if (next != sequence) {
                // Start the sub-tick shot clock on the very first render frame after sync so flash and recoil never freeze.
                latchShot(stack, next, time, now, side);
                return Double.isNaN(shotStart) ? Float.POSITIVE_INFINITY : 0.0F;
            }
            if (Double.isNaN(shotStart)) return Float.POSITIVE_INFINITY;
            float age = (float) (now - shotStart);
            return age >= 0.0F && age < RevolverRecoil.SETTLE_TICKS ? age : Float.POSITIVE_INFINITY;
        }

        private float dryAge(ItemStack stack, int slot, long time, double now) {
            if (!matches(stack, slot)) return Float.POSITIVE_INFINITY;
            int next = FirearmItem.drySequence(stack);
            if (next != drySequence) {
                if (freshDry(stack, next, time)) {
                    drySequence = next;
                    dryStart = now;
                    return 0.0F;
                }
                drySequence = next;
                dryStart = Double.NaN;
                return Float.POSITIVE_INFINITY;
            }
            if (Double.isNaN(dryStart)) return Float.POSITIVE_INFINITY;
            float age = (float) (now - dryStart);
            return age >= 0.0F && age < RevolverRecoil.DRY_TICKS ? age : Float.POSITIVE_INFINITY;
        }

        private void reset() {
            item = null;
            shotStart = Double.NaN;
            dryStart = Double.NaN;
            draw.reset();
            idleTicks = 0;
            reload.reset();
        }
    }

    private FirearmPose() {}
}
