package dev.twilightwonderland.client.item;

import dev.twilightwonderland.TwilightWonderland;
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
        MAIN.sample(player, InteractionHand.MAIN_HAND, player.getMainHandItem(), time);
        OFF.sample(player, InteractionHand.OFF_HAND, player.getOffhandItem(), time);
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
        float spareSide = arm == HumanoidArm.RIGHT ? -1.0F : 1.0F;
        HandMotion motion = hand == InteractionHand.MAIN_HAND ? MAIN : OFF;
        boolean matches = motion.matches(stack, slot(player, hand));
        if (!matches) motion.reload.reset();
        float age = motion.shotAge(stack, slot(player, hand), partialTick);
        int first = revolver.cylinderIndex(stack);
        int loaded = revolver.loaded(stack);
        var frame = RevolverReloadMotion.idle(first, loaded, spareSide);
        boolean using = reloading(player, hand, stack);
        double now = ticks + (double) partialTick;
        if (using || motion.reload.returning(now)) {
            float elapsed = using ? player.getTicksUsingItem() + partialTick : -1.0F;
            if (using) frame = RevolverReloadMotion.keyframe(elapsed, player.getUseItem().getUseDuration(),
                    first, loaded, revolver.reloadCommitted(stack), spareSide);
            frame = motion.reload.sample(frame, elapsed, now);
        } else {
            motion.reload.reset();
        }
        float strength = !using && age < RevolverRecoil.SETTLE_TICKS ? revolver.tuning(stack).recoil() * (1.0F - frame.open()) : 0.0F;
        return new HandFrame(drawn, arm, frame, RevolverRecoil.sample(age, strength));
    }

    static float shotAge(LocalPlayer player, InteractionHand hand, float partialTick) {
        return (hand == InteractionHand.MAIN_HAND ? MAIN : OFF).shotAge(player.getItemInHand(hand), slot(player, hand), partialTick);
    }

    static RevolverDraw.Offset draw(LocalPlayer player, InteractionHand hand, ItemStack shown, float partialTick) {
        HandMotion motion = hand == InteractionHand.MAIN_HAND ? MAIN : OFF;
        boolean current = shown == player.getItemInHand(hand);
        if (!motion.matches(shown, slot(player, hand))) return current ? RevolverDraw.sample(0) : RevolverDraw.Offset.REST;
        return motion.draw.shown(ticks + (double) partialTick, current);
    }

    static void reset() {
        MAIN.reset();
        OFF.reset();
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

    record HandFrame(ItemStack stack, HumanoidArm arm, RevolverReloadMotion.Frame reload, RevolverRecoil.State recoil) {}

    private static final class HandMotion {
        private final RevolverReloadMotion.Playback reload = new RevolverReloadMotion.Playback();
        private final RevolverDraw.Playback draw = new RevolverDraw.Playback();
        private Item item;
        private int slot;
        private int sequence;
        private float shotAge = Float.POSITIVE_INFINITY;
        private int idleTicks;

        private void sample(LocalPlayer player, InteractionHand hand, ItemStack stack, long time) {
            if (!(stack.getItem() instanceof RevolverItem)) {
                reset();
                return;
            }
            int currentSlot = FirearmPose.slot(player, hand);
            int next = FirearmItem.shotSequence(stack);
            if (!matches(stack, currentSlot)) {
                reset();
            } else if (next != sequence) {
                shotAge = next == sequence + 1 && FirearmItem.shotAge(stack, time, 0.0F) < 10.0F
                        ? 0.0F : Float.POSITIVE_INFINITY;
            } else {
                shotAge = shotAge < RevolverRecoil.SETTLE_TICKS ? shotAge + 1.0F : Float.POSITIVE_INFINITY;
            }
            item = stack.getItem();
            slot = currentSlot;
            sequence = next;
            if (reloading(player, hand, stack)) {
                idleTicks = 0;
            } else if (idleTicks <= RevolverReloadMotion.RETURN_TICKS && ++idleTicks > RevolverReloadMotion.RETURN_TICKS) {
                reload.reset();
            }
        }

        private boolean matches(ItemStack stack, int slot) {
            return item == stack.getItem() && this.slot == slot;
        }

        private float shotAge(ItemStack stack, int slot, float partialTick) {
            return matches(stack, slot) && sequence == FirearmItem.shotSequence(stack)
                    ? shotAge + partialTick : Float.POSITIVE_INFINITY;
        }

        private void reset() {
            item = null;
            shotAge = Float.POSITIVE_INFINITY;
            draw.reset();
            idleTicks = 0;
            reload.reset();
        }
    }

    private FirearmPose() {}
}
