package dev.twilightwonderland.boat;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.item.WonderlandItems;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Allows folding a single sheet of ordinary paper directly into a fairy-tale paper boat:
 * <ul>
 *   <li>Sneak + right-click water with paper: folds and launches a paper boat straight onto the water.</li>
 *   <li>Sneak + right-click air with paper: folds one sheet of paper into a paper boat item in hand.</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class PaperBoatFoldingEvents {
    private static final double FOLD_REACH = 5.0D;

    private PaperBoatFoldingEvents() {}

    @SubscribeEvent
    public static void onRightClickPaper(PlayerInteractEvent.RightClickItem event) {
        Player player = event.getEntity();
        ItemStack stack = event.getItemStack();
        if (!player.isShiftKeyDown() || !stack.is(Items.PAPER)) {
            return;
        }

        Level level = event.getLevel();
        BlockHitResult hit = raycastWithFluid(level, player);
        if (hit.getType() == HitResult.Type.BLOCK) {
            if (!level.getFluidState(hit.getBlockPos()).is(FluidTags.WATER)) {
                return;
            }
            if (!PaperBoatItem.tryPlacePaperBoat(level, player, hit.getLocation(), hit.getBlockPos(), PaperBoatColors.UNDYED)) {
                return;
            }
            if (!level.isClientSide() && !player.getAbilities().instabuild) {
                stack.shrink(1);
            }
            event.setCancellationResult(InteractionResult.sidedSuccess(level.isClientSide()));
            event.setCanceled(true);
            return;
        }

        // Sneak-using paper while looking at open sky/air folds a single sheet into a paper boat item.
        if (!level.isClientSide()) {
            ItemStack boatItem = new ItemStack(WonderlandItems.PAPER_BOAT.get());
            if (!player.getAbilities().instabuild) {
                stack.shrink(1);
            }
            if (stack.isEmpty()) {
                player.setItemInHand(event.getHand(), boatItem);
            } else if (!player.getInventory().add(boatItem)) {
                player.drop(boatItem, false);
            }
            level.playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 0.9F, 1.2F);
        }
        event.setCancellationResult(InteractionResult.sidedSuccess(level.isClientSide()));
        event.setCanceled(true);
    }

    private static BlockHitResult raycastWithFluid(Level level, Player player) {
        Vec3 eye = player.getEyePosition();
        Vec3 end = eye.add(player.getViewVector(1.0F).scale(FOLD_REACH));
        return level.clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.ANY, player));
    }
}
