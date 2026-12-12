package dev.twilightwonderland.lake;

import dev.twilightwonderland.companion.CompanionVessel;
import dev.twilightwonderland.item.AliceArmorEffects;
import dev.twilightwonderland.sen.PlayerSen;
import net.minecraft.ChatFormatting;
import net.minecraft.advancements.CriteriaTriggers;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gameevent.GameEvent;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Distilled Tear Ampoule ("蒸馏泪晶安瓿"):
 * Refined from Abyssal Tear Salt Crystals and Tear Reeds. Restores +35 SEN, suppresses hallucinations
 * without needle sting, grants 3 minutes of Water Breathing & Night Vision, and feeds Alice/Locket shields.
 */
public final class TearAmpouleItem extends Item {
    private static final int USE_TICKS = 28;
    private static final int SEN_RESTORE = 35;
    private static final int EFFECT_TICKS = 20 * 180; // 3 minutes

    public TearAmpouleItem() {
        super(new Properties().stacksTo(16).rarity(Rarity.UNCOMMON));
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        return ItemUtils.startUsingInstantly(level, player, hand);
    }

    @Override
    public int getUseDuration(ItemStack stack) {
        return USE_TICKS;
    }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return UseAnim.DRINK;
    }

    @Override
    public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity entity) {
        if (entity instanceof ServerPlayer player) {
            CriteriaTriggers.CONSUME_ITEM.trigger(player, stack);
            player.awardStat(Stats.ITEM_USED.get(this));
            PlayerSen.set(player, PlayerSen.get(player) + SEN_RESTORE);
            CompanionVessel.applySedativeSuppression(player, false);
            player.addEffect(new MobEffectInstance(MobEffects.WATER_BREATHING, EFFECT_TICKS, 0, false, true, true));
            player.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, EFFECT_TICKS, 0, false, false, true));
            AliceArmorEffects.onWonderlandConsumableUsed(player);
            DrownedLocketItem.onConsumableUsed(player);
            player.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.72F, 1.32F);
            player.displayClientMessage(Component.translatable("message.twilight_wonderland.tear_ampoule_used")
                    .withStyle(ChatFormatting.AQUA), true);
            if (level instanceof ServerLevel server) {
                server.sendParticles(ParticleTypes.GLOW,
                        player.getX(), player.getY() + 1.1D, player.getZ(),
                        14, 0.35D, 0.4D, 0.35D, 0.02D);
            }
            entity.gameEvent(GameEvent.DRINK);
            if (!player.getAbilities().instabuild) {
                stack.shrink(1);
                ItemStack bottle = new ItemStack(Items.GLASS_BOTTLE);
                if (stack.isEmpty()) return bottle;
                if (!player.getInventory().add(bottle)) {
                    player.drop(bottle, false);
                }
            }
        }
        return stack;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("tooltip.twilight_wonderland.tear_ampoule.1").withStyle(ChatFormatting.AQUA));
        lines.add(Component.translatable("tooltip.twilight_wonderland.tear_ampoule.2").withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable("tooltip.twilight_wonderland.tear_ampoule.lore").withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC));
    }
}
