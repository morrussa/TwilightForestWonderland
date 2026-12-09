package dev.twilightwonderland.client.item;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.combat.revolver.FirearmItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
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
    private static final Recoil MAIN = new Recoil();
    private static final Recoil OFF = new Recoil();
    private static LocalPlayer owner;

    @SubscribeEvent
    public static void sample(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        LocalPlayer player = Minecraft.getInstance().player;
        if (owner != player) {
            MAIN.reset();
            OFF.reset();
            owner = player;
        }
        if (player == null) return;
        MAIN.sample(player.getMainHandItem(), player.getInventory().selected);
        OFF.sample(player.getOffhandItem(), -1);
    }

    public static float cylinderOpen(ItemStack stack, @Nullable LivingEntity entity) {
        if (entity == null || !entity.isUsingItem() || entity.getUseItem() != stack) return 0.0F;
        int elapsed = entity.getTicksUsingItem();
        return elapsed >= 5 && stack.getUseDuration() - elapsed > 5 ? 1.0F : 0.0F;
    }

    public static void apply(PoseStack pose, AbstractClientPlayer player, InteractionHand hand, ItemStack stack, float partialTick) {
        if (!(stack.getItem() instanceof FirearmItem firearm)) return;
        HumanoidArm arm = hand == InteractionHand.MAIN_HAND ? player.getMainArm() : player.getMainArm().getOpposite();
        int side = arm == HumanoidArm.RIGHT ? 1 : -1;
        Recoil recoil = hand == InteractionHand.MAIN_HAND ? MAIN : OFF;
        float kick = Mth.lerp(partialTick, recoil.previous, recoil.current) * firearm.tuning(stack).recoil();
        if (player.isUsingItem() && player.getUsedItemHand() == hand) {
            float elapsed = player.getTicksUsingItem() + partialTick;
            float ease = Mth.clamp(Math.min(elapsed, stack.getUseDuration() - elapsed) / 6.0F, 0.0F, 1.0F);
            ease *= ease * (3.0F - 2.0F * ease);
            pose.translate(-0.045F * side * ease, -0.078F * ease, 0.034F * ease);
            pose.mulPose(Axis.XP.rotationDegrees(9.0F * ease));
            pose.mulPose(Axis.YP.rotationDegrees(-14.0F * side * ease));
            pose.mulPose(Axis.ZP.rotationDegrees(-13.0F * side * ease));
        } else if (kick > 0.001F) {
            pose.translate(0.0F, 0.018F * kick, 0.086F * kick);
            pose.mulPose(Axis.XP.rotationDegrees(9.0F * kick));
            pose.mulPose(Axis.ZP.rotationDegrees(2.2F * side * kick));
        }
    }

    private static final class Recoil {
        private Item item;
        private int slot;
        private int sequence;
        private float previous;
        private float current;

        private void sample(ItemStack stack, int slot) {
            if (!(stack.getItem() instanceof FirearmItem)) {
                reset();
                return;
            }
            int next = FirearmItem.shotSequence(stack);
            previous = current;
            current = item == stack.getItem() && this.slot == slot && next == sequence + 1 ? 1.0F : current * 0.52F;
            item = stack.getItem();
            this.slot = slot;
            sequence = next;
        }

        private void reset() {
            item = null;
            previous = current = 0.0F;
        }
    }

    private FirearmPose() {}
}
