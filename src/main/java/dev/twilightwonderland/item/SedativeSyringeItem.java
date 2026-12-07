package dev.twilightwonderland.item;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.twilightwonderland.companion.CompanionRecord;
import dev.twilightwonderland.companion.CompanionSync;
import dev.twilightwonderland.companion.CompanionVessel;
import dev.twilightwonderland.companion.SevenCursesWatch;
import dev.twilightwonderland.config.WonderlandClientConfig;
import dev.twilightwonderland.sen.PlayerSen;
import net.minecraft.ChatFormatting;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;

import javax.annotation.Nullable;
import java.util.List;
import java.util.function.Consumer;

/**
 * Clinical sedative syringe used to temporarily suppress the "Future Rabbit" mental pollution
 * (shortens remaining meltdown time by 40% once per incident and suppresses Tier-2 hallucinations
 * for 2 minutes, at a mild physical sting). Includes a toggleable custom first-person self-injection
 * animation for maximum modpack compatibility.
 */
public final class SedativeSyringeItem extends Item {
    public static final int USE_DURATION_TICKS = 24;

    public SedativeSyringeItem() {
        super(new Properties().stacksTo(8).rarity(Rarity.UNCOMMON));
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        return ItemUtils.startUsingInstantly(level, player, hand);
    }

    @Override
    public int getUseDuration(ItemStack stack) {
        return USE_DURATION_TICKS;
    }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return WonderlandClientConfig.customFirstPersonAnimationsEnabled() ? UseAnim.NONE : UseAnim.BOW;
    }

    @Override
    public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity entity) {
        if (!level.isClientSide && entity instanceof ServerPlayer player) {
            CompanionVessel.SedationResult result = CompanionVessel.applySedativeSuppression(player);
            int senBefore = PlayerSen.get(player);

            if (result == CompanionVessel.SedationResult.CALM_USE) {
                PlayerSen.set(player, senBefore + 15);
                applyNonLethalSting(player, 1.0F);
                player.playNotifySound(SoundEvents.BREWING_STAND_BREW, SoundSource.PLAYERS, 0.55F, 1.45F);
                player.displayClientMessage(Component.translatable("message.twilight_wonderland.sedative_calm_use",
                        PlayerSen.get(player)).withStyle(ChatFormatting.GRAY), true);
                if (SevenCursesWatch.isEquipped(player)) {
                    CompanionSync.sendRabbitLine(player, Component.translatable(
                            "dialogue.twilight_wonderland.companion.sedative_calm")
                            .withStyle(ChatFormatting.WHITE));
                }
            } else {
                PlayerSen.set(player, senBefore + 10);
                applyNonLethalSting(player, 2.0F);
                player.addEffect(new MobEffectInstance(MobEffects.CONFUSION, 45, 0, true, false, true));
                player.playNotifySound(SoundEvents.BREWING_STAND_BREW, SoundSource.PLAYERS, 0.75F, 0.85F);
                player.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.55F, 0.65F);

                if (player.level() instanceof ServerLevel server) {
                    server.sendParticles(ParticleTypes.ASH,
                            player.getX(), player.getY() + 1.1, player.getZ(),
                            14, 0.35, 0.35, 0.35, 0.02);
                    server.sendParticles(ParticleTypes.REVERSE_PORTAL,
                            player.getX(), player.getY() + 1.0, player.getZ(),
                            10, 0.3, 0.4, 0.3, 0.03);
                }

                CompanionRecord rec = CompanionVessel.record(player);
                int sec = Math.max(1, (rec.rewindTicks() + 19) / 20);
                String clock = "%02d:%02d".formatted(sec / 60, sec % 60);
                String key = result == CompanionVessel.SedationResult.SHORTENED_AND_SEDATED
                        ? "message.twilight_wonderland.sedative_shortened"
                        : "message.twilight_wonderland.sedative_refreshed";
                player.sendSystemMessage(Component.translatable(key, clock).withStyle(ChatFormatting.AQUA));
            }

            player.getCooldowns().addCooldown(this, 60);
            if (!player.getAbilities().instabuild) {
                stack.shrink(1);
            }
        }
        return stack;
    }

    private static void applyNonLethalSting(ServerPlayer player, float damage) {
        if (player.isCreative() || player.isInvulnerable()) return;
        float hp = player.getHealth();
        if (hp > 1.0F) {
            player.setHealth(Math.max(1.0F, hp - damage));
            player.hurtMarked = true;
            player.playNotifySound(SoundEvents.PLAYER_HURT, SoundSource.PLAYERS, 0.55F, 1.25F);
        }
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("tooltip.twilight_wonderland.sedative_syringe.1")
                .withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable("tooltip.twilight_wonderland.sedative_syringe.2")
                .withStyle(ChatFormatting.DARK_PURPLE, ChatFormatting.ITALIC));
    }

    @Override
    public void initializeClient(Consumer<IClientItemExtensions> consumer) {
        consumer.accept(new IClientItemExtensions() {
            @Override
            public boolean applyForgeHandTransform(PoseStack poseStack, LocalPlayer player, HumanoidArm arm,
                                                   ItemStack itemInHand, float partialTick,
                                                   float equipProcess, float swingProcess) {
                if (!WonderlandClientConfig.customFirstPersonAnimationsEnabled()) {
                    return false;
                }
                if (!player.isUsingItem() || player.getUseItem() != itemInHand || player.getUseItemRemainingTicks() <= 0) {
                    return false;
                }

                float side = arm == HumanoidArm.RIGHT ? 1.0F : -1.0F;
                float elapsed = (USE_DURATION_TICKS - player.getUseItemRemainingTicks()) + partialTick;
                float progress = Mth.clamp(elapsed / (float) USE_DURATION_TICKS, 0.0F, 1.0F);

                // Phase 1 (0..0.35): raise & rotate needle inward toward forearm/chest
                float raise = Mth.clamp(progress / 0.35F, 0.0F, 1.0F);
                float smoothRaise = raise * raise * (3.0F - 2.0F * raise);

                // Phase 2 (0.35..0.72): steady jab inward with faint clinical tremor
                float jab = Mth.clamp((progress - 0.35F) / 0.37F, 0.0F, 1.0F);
                float smoothJab = jab * jab * (3.0F - 2.0F * jab);

                // Phase 3 (0.72..1.0): plunger push-in & recoil
                float push = Mth.clamp((progress - 0.72F) / 0.28F, 0.0F, 1.0F);
                float tremor = (progress > 0.35F && progress < 0.92F)
                        ? Mth.sin(elapsed * 2.6F) * 0.008F
                        : 0.0F;

                double tx = side * (0.56 - smoothRaise * 0.26 - smoothJab * 0.14 + push * 0.03) + tremor;
                double ty = -0.52 + smoothRaise * 0.24 - smoothJab * 0.05 - push * 0.06;
                double tz = -0.72 + smoothRaise * 0.06 - smoothJab * 0.12 + push * 0.05;
                poseStack.translate(tx, ty, tz);

                // Rotate syringe so the +Y needle points inward/slightly downward toward the player's arm/chest
                poseStack.mulPose(Axis.YP.rotationDegrees(side * (smoothRaise * 42.0F + smoothJab * 14.0F)));
                poseStack.mulPose(Axis.ZP.rotationDegrees(side * (smoothRaise * 74.0F + smoothJab * 18.0F - push * 8.0F)));
                poseStack.mulPose(Axis.XP.rotationDegrees(-smoothRaise * 22.0F + smoothJab * 16.0F + push * 10.0F));
                return true;
            }
        });
    }
}
