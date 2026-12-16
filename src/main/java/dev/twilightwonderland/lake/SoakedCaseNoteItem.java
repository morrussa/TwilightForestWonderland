package dev.twilightwonderland.lake;

import dev.twilightwonderland.companion.CompanionDialogue;
import dev.twilightwonderland.companion.CompanionNetwork;
import dev.twilightwonderland.companion.CompanionNetwork.DialogueSpeaker;
import dev.twilightwonderland.companion.CompanionSync;
import dev.twilightwonderland.companion.CompanionVessel;
import dev.twilightwonderland.companion.WonderlandCompanion;
import dev.twilightwonderland.config.WonderlandConfig;
import dev.twilightwonderland.sen.PlayerSen;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Soaked Ward-115 Record ("浸湿的115号水岸病历"):
 * Salvaged from sunken boats, tea tables, lighthouse crypts, and the deep Hydrotherapy Sanctum.
 * Holds one of 4 dark-fairytale aquatic logs (dual-SEN readable) and can be presented to the
 * Zero-Hour White Rabbit for exclusive commentary and +8 calibration per unique record.
 */
public final class SoakedCaseNoteItem extends Item {
    public static final int VARIANT_COUNT = 4;
    public static final String VARIANT_TAG = "NoteVariant";

    public SoakedCaseNoteItem() {
        super(new Properties().stacksTo(1).rarity(Rarity.UNCOMMON));
    }

    public static int variant(ItemStack stack) {
        if (stack.hasTag() && stack.getTag().contains(VARIANT_TAG)) {
            return Mth.clamp(stack.getTag().getInt(VARIANT_TAG), 0, VARIANT_COUNT - 1);
        }
        return 0;
    }

    public static ItemStack createVariant(int variant) {
        ItemStack stack = new ItemStack(WonderlandLakeContent.SOAKED_CASE_NOTE.get());
        stack.getOrCreateTag().putInt(VARIANT_TAG, Mth.clamp(variant, 0, VARIANT_COUNT - 1));
        return stack;
    }

    @Override
    public Component getName(ItemStack stack) {
        return Component.translatable("item.twilight_wonderland.soaked_case_note.v" + variant(stack));
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player instanceof ServerPlayer serverPlayer) {
            int v = variant(stack);
            boolean lowSen = PlayerSen.get(serverPlayer) <= WonderlandConfig.LOW_SEN_THRESHOLD.get();
            String suffix = lowSen ? ".low" : ".high";
            // Reading is a deliberate act: show the record in our own dialogue box, never in chat.
            Component page = Component.literal(
                    Component.translatable("note.twilight_wonderland.lake." + v + ".header").getString()
                            + "\n\n"
                            + Component.translatable("note.twilight_wonderland.lake." + v + suffix).getString())
                    .withStyle(lowSen ? ChatFormatting.DARK_PURPLE : ChatFormatting.GRAY, ChatFormatting.ITALIC);
            CompanionNetwork.sendRabbitNarration(serverPlayer, DialogueSpeaker.RECORD, page,
                    lowSen ? CompanionDialogue.Mood.UNCANNY : CompanionDialogue.Mood.NEUTRAL);
            serverPlayer.playNotifySound(SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 0.8F, lowSen ? 0.72F : 1.05F);

            // If the White Rabbit companion is manifested nearby, automatically let her inspect it too!
            WonderlandCompanion companion = CompanionVessel.active(serverPlayer);
            if (companion != null && companion.level() == serverPlayer.level()
                    && companion.distanceToSqr(serverPlayer) <= 10.0D * 10.0D) {
                CompanionSync.recordLakeNote(serverPlayer, companion, v);
            }
            serverPlayer.getCooldowns().addCooldown(this, 30);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    @Override
    public InteractionResult interactLivingEntity(ItemStack stack, Player player, LivingEntity target, InteractionHand hand) {
        if (target instanceof WonderlandCompanion companion) {
            if (player instanceof ServerPlayer serverPlayer) {
                CompanionSync.recordLakeNote(serverPlayer, companion, variant(stack));
            }
            return InteractionResult.sidedSuccess(player.level().isClientSide);
        }
        return super.interactLivingEntity(stack, player, target, hand);
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("tooltip.twilight_wonderland.soaked_case_note.1").withStyle(ChatFormatting.AQUA));
        lines.add(Component.translatable("tooltip.twilight_wonderland.soaked_case_note.2").withStyle(ChatFormatting.DARK_GRAY));
    }
}
