package dev.twilightwonderland.item;

import dev.twilightwonderland.companion.CompanionRecord;
import dev.twilightwonderland.companion.CompanionVessel;
import dev.twilightwonderland.sen.PlayerSen;
import net.minecraft.ChatFormatting;
import net.minecraft.advancements.CriteriaTriggers;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gameevent.GameEvent;

import javax.annotation.Nullable;
import java.util.List;

/** Both treatments commit on the server only after uninterrupted use. */
public class SedativeItem extends Item {
    public static final int TABLET_DOSES = 5;
    private final boolean injection;

    public SedativeItem(boolean injection) {
        super(injection
                ? new Properties().stacksTo(8).rarity(Rarity.UNCOMMON)
                : new Properties().durability(TABLET_DOSES).setNoRepair().rarity(Rarity.UNCOMMON));
        this.injection = injection;
    }

    public boolean isInjection() {
        return injection;
    }

    @Override
    public boolean isEnchantable(ItemStack stack) {
        return false;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        return ItemUtils.startUsingInstantly(level, player, hand);
    }

    @Override
    public int getUseDuration(ItemStack stack) {
        return injection ? SedativeSyringeItem.USE_DURATION_TICKS : 40;
    }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return injection ? UseAnim.BOW : UseAnim.DRINK;
    }

    @Override
    public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity entity) {
        if (!(entity instanceof ServerPlayer player)) return stack;
        CriteriaTriggers.CONSUME_ITEM.trigger(player, stack);
        player.awardStat(Stats.ITEM_USED.get(this));
        CompanionVessel.SedationResult result = CompanionVessel.applySedativeSuppression(player, injection);
        boolean revertedBody = injection && CompanionVessel.revertFromRabbitBody(player, true);
        boolean suppressed = result != CompanionVessel.SedationResult.CALM_USE || revertedBody;
        PlayerSen.set(player, PlayerSen.get(player) + (injection && !suppressed ? 15 : 10));
        if (injection && !player.isCreative() && !player.isInvulnerable()) {
            applyNonLethalSting(player, suppressed ? 2.0F : 1.0F);
        }
        AliceArmorEffects.onWonderlandConsumableUsed(player);
        dev.twilightwonderland.lake.DrownedLocketItem.onConsumableUsed(player);
        CompanionRecord rec = CompanionVessel.record(player);
        if (!revertedBody) {
            if (rec.rewinding()) {
                int seconds = (rec.rewindTicks() + 19) / 20;
                player.displayClientMessage(Component.translatable("message.twilight_wonderland.medicine_suppressed",
                        "%02d:%02d".formatted(seconds / 60, seconds % 60)), true);
            } else if (rec.sedated()) {
                int seconds = (rec.sedationTicks() + 19) / 20;
                player.displayClientMessage(Component.translatable("message.twilight_wonderland.medicine_hallucination_suppressed",
                        "%02d:%02d".formatted(seconds / 60, seconds % 60)), true);
            }
        }
        MedicineNetwork.finished(player, suppressed, injection);
        player.getCooldowns().addCooldown(WonderlandItems.SEDATIVE_SYRINGE.get(), 60);
        player.getCooldowns().addCooldown(WonderlandItems.SEDATIVE_TABLETS.get(), 60);
        entity.gameEvent(GameEvent.DRINK);
        if (!player.getAbilities().instabuild) {
            if (injection) {
                stack.shrink(1);
            } else {
                int nextDamage = stack.getDamageValue() + 1;
                if (nextDamage >= stack.getMaxDamage()) {
                    stack.shrink(1);
                } else {
                    stack.setDamageValue(nextDamage);
                }
            }
        }
        return stack;
    }

    /** Deducts sting from temporary absorption first, then base health, never dropping base health below 1. */
    private static void applyNonLethalSting(ServerPlayer player, float sting) {
        if (sting <= 0.0F) return;
        float remaining = sting;
        float absorption = player.getAbsorptionAmount();
        if (absorption > 0.0F) {
            float absorbed = Math.min(absorption, remaining);
            player.setAbsorptionAmount(absorption - absorbed);
            remaining -= absorbed;
            CompanionRecord rec = CompanionVessel.record(player);
            if (rec.watchTempHpPool() > 0.0F) {
                rec.setWatchTempHpPool(Math.max(0.0F, rec.watchTempHpPool() - absorbed));
            }
        }
        if (remaining > 0.0F && player.getHealth() > 1.0F) {
            player.setHealth(Math.max(1.0F, player.getHealth() - remaining));
        }
        player.hurtMarked = true;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> lines, TooltipFlag flag) {
        String key = injection ? "sedative_syringe" : "sedative_tablets";
        lines.add(Component.translatable("tooltip.twilight_wonderland." + key + ".1").withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable("tooltip.twilight_wonderland." + key + ".2").withStyle(ChatFormatting.DARK_GRAY));
        if (injection) {
            lines.add(Component.translatable("tooltip.twilight_wonderland.sedative_syringe.revert")
                    .withStyle(ChatFormatting.DARK_AQUA, ChatFormatting.ITALIC));
        } else {
            int remaining = Math.max(0, stack.getMaxDamage() - stack.getDamageValue());
            lines.add(Component.translatable("tooltip.twilight_wonderland.sedative_tablets.doses",
                    remaining, stack.getMaxDamage()).withStyle(ChatFormatting.AQUA));
        }
    }
}
