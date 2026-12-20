package dev.twilightwonderland.lake;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.companion.CompanionRecord;
import dev.twilightwonderland.companion.CompanionSync;
import dev.twilightwonderland.companion.CompanionVessel;
import dev.twilightwonderland.companion.PocketWatchSounds;
import dev.twilightwonderland.companion.WonderlandCompanion;
import dev.twilightwonderland.config.WonderlandConfig;
import dev.twilightwonderland.sen.ClientSen;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Rusting Watch of 23:59 ("停在 23:59 的锈蚀怀表"):
 * A waterlogged pewter-bronze timepiece relinquished by the mute Past Rabbit in the Ward-115
 * Hydrotherapy Sanctum. Holding it close holds 00:00 outside the door for 60 seconds — quieting
 * Future Rabbit pollution without syringe sting, pinging sunken relics underwater, and silencing
 * the Zero-Hour White Rabbit herself. She refuses to let it sit inside her satchel.
 */
public final class PastWatchItem extends Item {
    public static final String PAST_FOLIO_MARKER = TwilightWonderland.MOD_ID + ":past_folio";
    public static final int PAST_FOLIO_PAGES = 4;

    public PastWatchItem() {
        super(new Properties().stacksTo(1).rarity(Rarity.EPIC));
    }

    /** True for either the 23:59 Rusting Watch or the waterlogged Case Note -01 folio. */
    public static boolean isPastRelic(ItemStack stack) {
        if (stack.isEmpty()) return false;
        if (stack.getItem() instanceof PastWatchItem) return true;
        return stack.is(Items.WRITTEN_BOOK)
                && stack.hasTag()
                && stack.getTag().getBoolean(PAST_FOLIO_MARKER);
    }

    /** Checks whether the player carries any 23:59 relic in their inventory or offhand. */
    public static boolean playerCarriesPastRelic(Player player) {
        if (player == null) return false;
        if (isPastRelic(player.getOffhandItem())) return true;
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            if (isPastRelic(player.getInventory().getItem(i))) return true;
        }
        return false;
    }

    /** Builds the forbidden waterlogged archive folio "病历 -01" (cannot be archived by White Rabbit). */
    public static ItemStack createPastFolio() {
        ItemStack book = new ItemStack(Items.WRITTEN_BOOK);
        CompoundTag tag = book.getOrCreateTag();
        tag.putBoolean(PAST_FOLIO_MARKER, true);
        tag.putString("title", "23:59 · -01");
        tag.putString("author", "23:59");
        tag.putInt("generation", 2);
        tag.putBoolean("resolved", true);

        ListTag pages = new ListTag();
        for (int page = 1; page <= PAST_FOLIO_PAGES; page++) {
            pages.add(StringTag.valueOf(Component.Serializer.toJson(
                    Component.translatable("book.twilight_wonderland.past_folio.page" + page))));
        }
        tag.put("pages", pages);
        book.setHoverName(Component.translatable("book.twilight_wonderland.past_folio.title")
                .withStyle(style -> style.withItalic(false).withColor(ChatFormatting.DARK_AQUA)));
        return book;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player instanceof ServerPlayer serverPlayer) {
            if (refusedByRabbit(serverPlayer)) return InteractionResultHolder.fail(stack);
            CompanionRecord rec = CompanionVessel.record(serverPlayer);
            rec.setPastWatchMuteTicks(PastRabbitLogic.PAST_WATCH_MUTE_TICKS);
            CompanionVessel.commitChanges(serverPlayer);

            var tickSound = PocketWatchSounds.TICK.isPresent()
                    ? PocketWatchSounds.TICK.get()
                    : SoundEvents.UI_BUTTON_CLICK.value();
            serverPlayer.playNotifySound(tickSound, SoundSource.PLAYERS, 0.48F, 0.56F);
            serverPlayer.playNotifySound(SoundEvents.BUBBLE_COLUMN_UPWARDS_INSIDE, SoundSource.PLAYERS, 0.34F, 0.68F);

            if (serverPlayer.isInWaterOrRain() && serverPlayer.level() instanceof ServerLevel serverLevel) {
                serverPlayer.addEffect(new MobEffectInstance(MobEffects.WATER_BREATHING, PastRabbitLogic.PAST_WATCH_MUTE_TICKS, 0, true, false, true));
                serverPlayer.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, PastRabbitLogic.PAST_WATCH_MUTE_TICKS, 0, true, false, true));
                LakeSonarNetwork.triggerPastWatchSonar(serverLevel, serverPlayer);
            }

            WonderlandCompanion companion = CompanionVessel.active(serverPlayer);
            if (companion != null && companion.level() == serverPlayer.level()
                    && companion.distanceToSqr(serverPlayer) <= 18.0D * 18.0D) {
                companion.gestureTalk(45);
                CompanionSync.sendRabbitLine(serverPlayer, companion,
                        Component.translatable("dialogue.twilight_wonderland.companion.past_watch_silence")
                                .withStyle(ChatFormatting.DARK_AQUA));
            }

            serverPlayer.displayClientMessage(
                    Component.translatable("message.twilight_wonderland.past_watch_used")
                            .withStyle(ChatFormatting.AQUA, ChatFormatting.ITALIC),
                    true);
            serverPlayer.getCooldowns().addCooldown(this, PastRabbitLogic.PAST_WATCH_COOLDOWN_TICKS);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    static boolean refusedByRabbit(ServerPlayer player) {
        if (!CompanionVessel.isEmbodiedAsRabbit(player)) return false;
        player.displayClientMessage(Component.translatable("message.twilight_wonderland.past_watch.embodied")
                .withStyle(ChatFormatting.DARK_AQUA), true);
        return true;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("tooltip.twilight_wonderland.past_watch.1").withStyle(ChatFormatting.AQUA));
        lines.add(Component.translatable("tooltip.twilight_wonderland.past_watch.rewind",
                Component.keybind("key.twilight_wonderland.past_watch")).withStyle(ChatFormatting.DARK_AQUA));
        lines.add(Component.translatable("tooltip.twilight_wonderland.past_watch.2").withStyle(ChatFormatting.GRAY));
        boolean lowSen = level != null && level.isClientSide && WonderlandConfig.SPEC.isLoaded()
                && ClientSen.get() <= WonderlandConfig.LOW_SEN_THRESHOLD.get();
        if (lowSen) {
            lines.add(Component.translatable("tooltip.twilight_wonderland.past_watch.low")
                    .withStyle(ChatFormatting.DARK_AQUA, ChatFormatting.ITALIC));
        } else {
            lines.add(Component.translatable("tooltip.twilight_wonderland.past_watch.lore")
                    .withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC));
        }
    }
}
