package dev.twilightwonderland.boat;

import dev.twilightwonderland.client.boat.PaperBoatItemRenderer;
import net.minecraft.ChatFormatting;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;

import javax.annotation.Nullable;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;

public final class PaperBoatItem extends Item {
    private static final Predicate<Entity> PICKABLE_ENTITIES = EntitySelector.NO_SPECTATORS.and(Entity::isPickable);

    public PaperBoatItem() {
        super(new Item.Properties().stacksTo(1));
    }

    @Override
    public void initializeClient(Consumer<IClientItemExtensions> consumer) {
        consumer.accept(new IClientItemExtensions() {
            @Override
            public BlockEntityWithoutLevelRenderer getCustomRenderer() {
                return PaperBoatItemRenderer.instance();
            }
        });
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        BlockHitResult hit = getPlayerPOVHitResult(level, player, ClipContext.Fluid.ANY);
        if (hit.getType() != HitResult.Type.BLOCK) {
            return InteractionResultHolder.pass(stack);
        }

        Vec3 view = player.getViewVector(1.0F);
        Vec3 eye = player.getEyePosition();
        for (Entity entity : level.getEntities(player,
                player.getBoundingBox().expandTowards(view.scale(5.0D)).inflate(1.0D), PICKABLE_ENTITIES)) {
            if (entity.getBoundingBox().inflate(entity.getPickRadius()).contains(eye)) {
                return InteractionResultHolder.pass(stack);
            }
        }

        Vec3 position = hit.getLocation();
        if (!tryPlacePaperBoat(level, player, position, hit.getBlockPos(), PaperBoatColors.getColor(stack))) {
            return InteractionResultHolder.fail(stack);
        }

        if (!level.isClientSide()) {
            if (!player.getAbilities().instabuild) {
                stack.shrink(1);
            }
            player.awardStat(Stats.ITEM_USED.get(this));
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
    }

    static boolean tryPlacePaperBoat(Level level, Player player, Vec3 position, BlockPos hitPos, int paperColor) {
        PaperBoat boat = new PaperBoat(BoatEntities.PAPER_BOAT.get(), level);
        boat.moveTo(position.x, position.y, position.z, player.getYRot(), 0.0F);
        boat.setPaperColor(paperColor);
        if (!level.noCollision(boat, boat.getBoundingBox())) {
            return false;
        }
        if (!level.isClientSide()) {
            if (!level.addFreshEntity(boat)) {
                return false;
            }
            level.gameEvent(player, GameEvent.ENTITY_PLACE, position);
            level.playSound(null, position.x, position.y, position.z,
                    SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 0.85F, 1.15F);
            boolean onWater = level.getFluidState(hitPos).is(FluidTags.WATER)
                    || level.getFluidState(BlockPos.containing(position)).is(FluidTags.WATER);
            if (onWater) {
                level.playSound(null, position.x, position.y, position.z,
                        SoundEvents.GENERIC_SWIM, SoundSource.PLAYERS, 0.35F, 1.4F);
                if (level instanceof ServerLevel serverLevel) {
                    serverLevel.sendParticles(ParticleTypes.SPLASH,
                            position.x, position.y + 0.15D, position.z, 10, 0.42D, 0.06D, 0.42D, 0.04D);
                }
            }
        }
        return true;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        DyeColor dye = PaperBoatColors.byId(PaperBoatColors.getColor(stack));
        if (dye != null) {
            tooltip.add(Component.translatable("tooltip.twilight_wonderland.paper_boat.color",
                            Component.translatable("color.minecraft." + dye.getName()))
                    .withStyle(ChatFormatting.AQUA));
        }
        tooltip.add(Component.translatable("tooltip.twilight_wonderland.paper_boat.1")
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.twilight_wonderland.paper_boat.2")
                .withStyle(ChatFormatting.DARK_GRAY));
    }
}
