package dev.twilightwonderland.charcoal;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.companion.CompanionVessel;
import dev.twilightwonderland.companion.SevenCursesWatch;
import dev.twilightwonderland.item.AliceArmorEffects;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import dev.twilightwonderland.sound.WonderlandSounds;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import twilightforest.entity.boss.Lich;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import static dev.twilightwonderland.charcoal.CharcoalNetwork.Phase;

@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID)
public final class PainterCharcoalItem extends Item {
    private static final String USED = "TWCharcoalUsed";
    private static final Map<ServerPlayer, Drawing> DRAWINGS = new IdentityHashMap<>();

    private static final class Drawing {
        final CharcoalTarget target;
        final ItemStack stack;
        float beforeHit;

        Drawing(CharcoalTarget target, ItemStack stack) {
            this.target = target;
            this.stack = stack;
        }
    }

    public PainterCharcoalItem() {
        super(new Properties().stacksTo(1).rarity(Rarity.RARE));
    }

    @Override
    public int getUseDuration(ItemStack stack) {
        return 72000;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player user, InteractionHand hand) {
        ItemStack stack = user.getItemInHand(hand);
        if (user.isUsingItem() || user.isSpectator() || !user.isAlive() || user instanceof FakePlayer) {
            return InteractionResultHolder.fail(stack);
        }
        if (user instanceof ServerPlayer player) {
            String failure = unavailable(player);
            CharcoalTarget target = failure == null ? CharcoalTarget.pick(player) : null;
            if (target == null) {
                cancel(player, failure == null ? "aim" : failure);
                return InteractionResultHolder.fail(stack);
            }
            player.startUsingItem(hand);
            if (!player.isUsingItem()) {
                cancel(player, "interrupted");
                return InteractionResultHolder.fail(stack);
            }
            DRAWINGS.put(player, new Drawing(target, stack));
            CharcoalNetwork.send(player, Phase.LOCK, target.owner(), 0, player.getAbsorptionAmount());
            message(player, "lock");
        } else {
            user.startUsingItem(hand);
        }
        return InteractionResultHolder.consume(stack);
    }

    private static String unavailable(ServerPlayer player) {
        if (!player.isAlive() || player.isSpectator() || !SevenCursesWatch.isWatchActive(player)) return "absent";
        float amount = player.getAbsorptionAmount();
        return amount > 0 && Float.isFinite(amount) ? null : "empty";
    }

    @Override
    public void onUseTick(Level level, LivingEntity user, ItemStack stack, int remainingTicks) {
        if (!(user instanceof ServerPlayer player)) return;
        Drawing drawing = DRAWINGS.get(player);
        String failure = unavailable(player);
        if (failure != null || drawing == null || drawing.stack != stack || !drawing.target.owner().isAlive()) {
            cancel(player, failure == null ? "lost" : failure);
        }
    }

    @Override
    public void releaseUsing(ItemStack stack, Level level, LivingEntity user, int remainingTicks) {
        if (!(user instanceof ServerPlayer player)) return;
        Drawing drawing = DRAWINGS.remove(player);
        if (drawing == null) return;
        int ticks = getUseDuration(stack) - remainingTicks;
        String failure = unavailable(player);
        if (failure == null && Identification.percent(ticks) == 0) failure = "early";
        if (failure == null && (drawing.stack != stack || player.getItemInHand(player.getUsedItemHand()) != stack
                || !drawing.target.visible(player))) failure = "lost";
        if (failure != null) {
            cancel(player, failure);
            return;
        }

        Identification hit = Identification.quote(ticks, player.getAbsorptionAmount());
        // Commit before hurt: shield, i-frames, thorns or a clone vanishing must not refund a stroke.
        AliceArmorEffects.onAbsorptionSpent(player, hit.remaining());
        player.setAbsorptionAmount(hit.remaining());
        var record = CompanionVessel.record(player);
        record.setWatchTempHpPool(Math.min(record.watchTempHpPool(), hit.remaining()));
        if (!player.getPersistentData().getBoolean(USED)) player.getPersistentData().putBoolean(USED, true);
        LivingEntity target = drawing.target.owner();
        boolean clone = target instanceof Lich lich && lich.isShadowClone();
        CharcoalNetwork.send(player, Phase.RELEASE, target, ticks, hit.damage());
        level.playSound(null, player.blockPosition(), WonderlandSounds.CHARCOAL_TEAR.get(), SoundSource.PLAYERS, .78F, 1F);
        boolean accepted = drawing.target.part().hurt(new CharcoalDamage(player), hit.damage());
        message(player, clone ? "clone" : accepted ? "strike" : "defended");
    }

    @Override
    public void onStopUsing(ItemStack stack, LivingEntity user, int remainingTicks) {
        if (user instanceof ServerPlayer player && DRAWINGS.remove(player) != null) {
            CharcoalNetwork.send(player, Phase.CANCEL, null, 0, 0);
        }
    }

    // Forge may skip LivingDamage entirely when the yellow pool absorbs the whole hit.
    public static void absorbed(ServerPlayer player, float remaining) {
        if (remaining < player.getAbsorptionAmount() && DRAWINGS.containsKey(player)) cancel(player, "interrupted");
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void beforeArmor(LivingHurtEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            Drawing drawing = DRAWINGS.get(player);
            if (drawing != null) drawing.beforeHit = player.getAbsorptionAmount();
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public static void afterArmor(LivingDamageEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        Drawing drawing = DRAWINGS.get(player);
        if (drawing != null && ((!event.isCanceled() && event.getAmount() > 0)
                || player.getAbsorptionAmount() < drawing.beforeHit)) cancel(player, "interrupted");
    }

    private static void cancel(ServerPlayer player, String reason) {
        DRAWINGS.remove(player);
        if (player.getUseItem().getItem() instanceof PainterCharcoalItem) player.stopUsingItem();
        CharcoalNetwork.send(player, Phase.CANCEL, null, 0, 0);
        message(player, reason);
    }

    private static void message(ServerPlayer player, String key) {
        player.displayClientMessage(Component.translatable("message.twilight_wonderland.charcoal." + key), true);
    }

    @SubscribeEvent
    public static void leave(EntityLeaveLevelEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) DRAWINGS.remove(player);
    }

    @SubscribeEvent
    public static void clonePlayer(PlayerEvent.Clone event) {
        if (event.getOriginal().getPersistentData().getBoolean(USED)) event.getEntity().getPersistentData().putBoolean(USED, true);
    }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent event) {
        DRAWINGS.clear();
    }

    @Override
    public void appendHoverText(ItemStack stack, Level level, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("tooltip.twilight_wonderland.charcoal.use").withStyle(ChatFormatting.AQUA));
        lines.add(Component.translatable("tooltip.twilight_wonderland.charcoal.cost").withStyle(ChatFormatting.GOLD));
        lines.add(Component.translatable("tooltip.twilight_wonderland.charcoal.risk").withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable("tooltip.twilight_wonderland.charcoal.lore1").withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC));
        lines.add(Component.translatable("tooltip.twilight_wonderland.charcoal.lore2").withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC));
    }
}
