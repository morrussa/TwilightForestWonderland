package dev.twilightwonderland.item;

import dev.twilightwonderland.TwilightWonderland;
import net.minecraft.ChatFormatting;
import net.minecraft.advancements.CriteriaTriggers;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * A small time loan. Damage is delayed for a short grace period, then paid back
 * in ordinary-sized installments. It never cancels a lethal hit and cannot be
 * cleared by leaving Wonderland or removing the watch.
 */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID)
public final class FutureSugarItem extends Item {
    private static final int USE_TICKS = 32;
    private static final float LOAN_CAP = 12.0F;
    private static final int GRACE_TICKS = 100;
    private static final int REPAY_INTERVAL = 20;
    private static final float REPAY_PER_INTERVAL = 2.0F;
    private static final String DEBT_KEY = "futureSugarDebt";
    private static final String GRACE_KEY = "futureSugarGrace";
    private static final Map<UUID, State> STATES = new HashMap<>();

    private static final class State {
        float debt;
        long graceUntil;
        long nextRepay;
    }

    public FutureSugarItem() {
        super(new Properties().stacksTo(8).rarity(Rarity.UNCOMMON)
                .food(new FoodProperties.Builder().nutrition(2).saturationMod(0.15F).alwaysEat().build()));
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        if (player instanceof ServerPlayer serverPlayer) {
            State state = state(serverPlayer);
            long now = now(serverPlayer);
            if (now < state.graceUntil || state.debt >= LOAN_CAP) {
                return InteractionResultHolder.fail(player.getItemInHand(hand));
            }
        }
        return ItemUtils.startUsingInstantly(level, player, hand);
    }

    @Override
    public int getUseDuration(ItemStack stack) {
        return USE_TICKS;
    }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return UseAnim.EAT;
    }

    @Override
    public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity entity) {
        if (entity instanceof ServerPlayer player) {
            State state = state(player);
            long now = now(player);
            state.graceUntil = Math.max(state.graceUntil, now + GRACE_TICKS);
            state.nextRepay = Math.max(state.nextRepay, state.graceUntil + REPAY_INTERVAL);
            save(player, state);
            CriteriaTriggers.CONSUME_ITEM.trigger(player, stack);
            player.awardStat(Stats.ITEM_USED.get(this));
            player.playNotifySound(SoundEvents.GENERIC_EAT, SoundSource.PLAYERS, 0.72F, 0.72F);
            player.displayClientMessage(Component.translatable(
                    "message.twilight_wonderland.future_sugar_used").withStyle(ChatFormatting.LIGHT_PURPLE), true);
        }
        return super.finishUsingItem(stack, level, entity);
    }

    /**
     * Only normal post-armor damage can be deferred. Bypass-invulnerability and
     * already-cancelled damage remain outside the loan.
     */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void deferDamage(LivingHurtEvent event) {
        if (event.isCanceled() || event.getAmount() <= 0.0F
                || !(event.getEntity() instanceof ServerPlayer player)
                || player.isCreative() || player.isSpectator()
                || event.getSource().is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) return;
        State state = state(player);
        long now = now(player);
        if (now > state.graceUntil || state.debt >= LOAN_CAP) return;

        float room = Math.max(0.0F, LOAN_CAP - state.debt);
        // The cube buys time, not an extra life. Leave a lethal remainder in
        // the current hit instead of converting death into a delayed wound.
        float survivable = Math.max(0.0F, player.getHealth() - 0.01F);
        float deferred = Math.min(room, Math.min(event.getAmount(), survivable));
        if (deferred <= 0.0F) return;
        state.debt += deferred;
        state.nextRepay = Math.max(state.nextRepay, state.graceUntil + REPAY_INTERVAL);
        event.setAmount(event.getAmount() - deferred);
        save(player, state);
        player.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.18F, 1.65F);
    }

    @SubscribeEvent
    public static void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player)
                || !player.isAlive() || player.isCreative() || player.isSpectator()) return;
        State state = state(player);
        long now = now(player);
        if (state.debt <= 0.0F) {
            if (state.graceUntil != 0L && now < state.graceUntil) return;
            if (state.graceUntil != 0L || state.nextRepay != 0L) {
                state.graceUntil = 0L;
                state.nextRepay = 0L;
                save(player, state);
            }
            return;
        }
        if (now <= state.graceUntil || now < state.nextRepay) return;

        float installment = Math.min(REPAY_PER_INTERVAL, state.debt);
        state.nextRepay = now + REPAY_INTERVAL;
        save(player, state);
        // Use the vanilla damage pipeline so armor, absorption and other mods
        // still decide what a repayment actually costs.
        if (!player.hurt(player.damageSources().generic(), installment)) return;
        state.debt = Math.max(0.0F, state.debt - installment);
        save(player, state);
        player.displayClientMessage(Component.translatable(
                "message.twilight_wonderland.future_sugar_repaid", Math.round(installment))
                .withStyle(ChatFormatting.DARK_PURPLE), true);
    }

    @SubscribeEvent
    public static void clone(PlayerEvent.Clone event) {
        if (!(event.getOriginal() instanceof ServerPlayer old)
                || !(event.getEntity() instanceof ServerPlayer replacement)) return;
        if (event.isWasDeath()) {
            STATES.remove(old.getUUID());
            var data = replacement.getPersistentData().getCompound(TwilightWonderland.MOD_ID);
            data.remove(DEBT_KEY);
            data.remove(GRACE_KEY);
            data.remove(GRACE_KEY + "Next");
            replacement.getPersistentData().put(TwilightWonderland.MOD_ID, data);
            return;
        }
        State state = STATES.get(old.getUUID());
        if (state == null) state = state(old);
        if (state == null) return;
        save(replacement, state);
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            save(player, state(player));
            STATES.remove(player.getUUID());
        }
    }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent event) {
        STATES.clear();
    }

    public static float debt(ServerPlayer player) {
        return state(player).debt;
    }

    private static State state(ServerPlayer player) {
        return STATES.computeIfAbsent(player.getUUID(), ignored -> {
            State state = new State();
            var data = player.getPersistentData().getCompound(TwilightWonderland.MOD_ID);
            state.debt = Math.max(0.0F, data.getFloat(DEBT_KEY));
            state.graceUntil = data.getLong(GRACE_KEY);
            state.nextRepay = data.getLong(GRACE_KEY + "Next");
            return state;
        });
    }

    private static void save(ServerPlayer player, State state) {
        var data = player.getPersistentData().getCompound(TwilightWonderland.MOD_ID);
        data.putFloat(DEBT_KEY, Math.max(0.0F, state.debt));
        data.putLong(GRACE_KEY, state.graceUntil);
        data.putLong(GRACE_KEY + "Next", state.nextRepay);
        player.getPersistentData().put(TwilightWonderland.MOD_ID, data);
    }

    private static long now(ServerPlayer player) {
        return player.server.overworld().getGameTime();
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("tooltip.twilight_wonderland.future_sugar.1")
                .withStyle(ChatFormatting.LIGHT_PURPLE));
        lines.add(Component.translatable("tooltip.twilight_wonderland.future_sugar.2")
                .withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable("tooltip.twilight_wonderland.future_sugar.lore")
                .withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC));
    }
}
