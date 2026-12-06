package dev.twilightwonderland.item;

import dev.twilightwonderland.companion.CompanionRecord;
import dev.twilightwonderland.companion.CompanionTasks;
import dev.twilightwonderland.companion.CompanionVessel;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.List;

/**
 * Keepsake & Soul-Vessel pocket watch ("停在零时的白兔"), inspired by TouhouLittleMaid's SmartSlab.
 * Also compatible with the optional Curios charm slot via data tags.
 */
public final class RabbitCharmItem extends Item {
    public RabbitCharmItem() {
        super(new Properties().stacksTo(1).rarity(Rarity.UNCOMMON));
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Player player = context.getPlayer();
        if (player == null) return InteractionResult.PASS;
        if (context.getLevel().isClientSide) return InteractionResult.SUCCESS;
        if (player instanceof ServerPlayer serverPlayer) {
            BlockPos targetPos = context.getClickedPos().relative(context.getClickedFace());
            CompanionVessel.toggleWithCharm(serverPlayer, context.getItemInHand(), Vec3.atBottomCenterOf(targetPos));
        }
        return InteractionResult.CONSUME;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide) return InteractionResultHolder.success(stack);
        if (player instanceof ServerPlayer serverPlayer) {
            if (player.isShiftKeyDown() && CompanionVessel.active(serverPlayer) == null) {
                CompanionVessel.cycleTask(serverPlayer, stack);
            } else {
                CompanionVessel.toggleWithCharm(serverPlayer, stack, null);
            }
        }
        return InteractionResultHolder.consume(stack);
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        CompoundTag mirror = stack.getTagElement(CompanionVessel.CHARM_MIRROR_TAG);
        return mirror != null && mirror.getBoolean("Manifested");
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> lines, TooltipFlag flags) {
        lines.add(Component.translatable("tooltip.twilight_wonderland.rabbit_charm").withStyle(ChatFormatting.GRAY));
        CompoundTag mirror = stack.getTagElement(CompanionVessel.CHARM_MIRROR_TAG);
        if (mirror != null) {
            ResourceLocation taskId = ResourceLocation.tryParse(mirror.getString("Task"));
            String taskKey = CompanionTasks.byId(taskId).translationKey();
            int hp = Math.max(1, Math.round(mirror.getFloat("Health")));
            int slots = mirror.getInt("UsedSlots");
            int rewind = mirror.getInt("RewindTicks");
            if (rewind > 0) {
                lines.add(Component.translatable("tooltip.twilight_wonderland.rabbit_charm.rewinding",
                        Math.max(1, (rewind + 19) / 20)).withStyle(ChatFormatting.GOLD));
            } else {
                lines.add(Component.translatable("tooltip.twilight_wonderland.rabbit_charm.state",
                        Component.translatable(taskKey),
                        hp, (int) CompanionRecord.MAX_HEALTH,
                        slots, CompanionRecord.SATCHEL_SLOTS).withStyle(ChatFormatting.LIGHT_PURPLE));
            }
        }
        lines.add(Component.translatable("tooltip.twilight_wonderland.rabbit_charm.usage")
                .withStyle(ChatFormatting.DARK_GRAY));
    }
}
