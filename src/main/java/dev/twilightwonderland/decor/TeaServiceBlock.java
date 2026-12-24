package dev.twilightwonderland.decor;

import dev.twilightwonderland.sen.PlayerSen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

public final class TeaServiceBlock extends HorizontalDirectionalBlock implements EntityBlock {
    public enum Kind { POT, CUP, CHIPPED, STAND }
    public final Kind kind;
    private static final VoxelShape CUP = box(4, 0, 4, 12, 5, 12);
    private static final VoxelShape POT = box(2, 0, 2, 14, 12, 14);
    private static final VoxelShape STAND = box(1, 0, 1, 15, 16, 15);

    TeaServiceBlock(Kind kind) {
        super(Properties.of().mapColor(MapColor.QUARTZ).strength(.35F).sound(SoundType.DECORATED_POT)
                .noOcclusion().pushReaction(PushReaction.DESTROY));
        this.kind = kind;
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    public boolean isCup() { return kind == Kind.CUP || kind == Kind.CHIPPED; }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new TeaSetting(pos, state); }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite());
    }
    @Override public BlockState rotate(BlockState state, Rotation rotation) { return state.setValue(FACING, rotation.rotate(state.getValue(FACING))); }
    @Override public BlockState mirror(BlockState state, Mirror mirror) { return state.rotate(mirror.getRotation(state.getValue(FACING))); }
    @Override public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return isCup() ? CUP : kind == Kind.POT ? POT : STAND;
    }
    @Override public boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        return Block.canSupportCenter(level, pos.below(), Direction.UP);
    }
    @Override public BlockState updateShape(BlockState state, Direction side, BlockState next, LevelAccessor level,
                                            BlockPos pos, BlockPos neighbor) {
        return side == Direction.DOWN && !canSurvive(state, level, pos) ? Blocks.AIR.defaultBlockState() : state;
    }
    @Override public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        if (isCup() && level.getBlockEntity(pos) instanceof TeaSetting setting) setting.rememberName(stack);
    }
    @Override public void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moving) {
        if (!state.is(next.getBlock()) && level.getBlockEntity(pos) instanceof TeaSetting setting) setting.dropContents();
        super.onRemove(state, level, pos, next, moving);
    }

    @Override public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player,
                                           InteractionHand hand, BlockHitResult hit) {
        var stack = player.getItemInHand(hand);
        if (player.isSpectator() || !player.mayBuild()) return InteractionResult.PASS;
        if (kind == Kind.STAND && !stack.isEmpty() && !stack.isEdible() && !stack.is(Items.CAKE)) return InteractionResult.PASS;
        if (kind == Kind.POT && !stack.isEmpty() && !stack.is(Items.POTION)) return InteractionResult.PASS;
        if (isCup() && !stack.isEmpty()) return InteractionResult.PASS;
        if (level.isClientSide) return InteractionResult.SUCCESS;
        if (!(player instanceof ServerPlayer sp) || !(level.getBlockEntity(pos) instanceof TeaSetting setting)) return InteractionResult.PASS;
        if (kind == Kind.STAND) {
            if (stack.isEmpty()) {
                var snack = setting.take();
                if (snack.isEmpty()) return InteractionResult.CONSUME;
                if (!sp.addItem(snack)) sp.drop(snack, false);
            } else if (setting.offer(stack)) {
                if (!player.getAbilities().instabuild) stack.shrink(1);
            } else return InteractionResult.CONSUME;
        } else if (kind == Kind.POT) {
            if (stack.is(Items.POTION) && PotionUtils.getPotion(stack) == Potions.WATER && setting.servings() < 4) {
                player.setItemInHand(hand, ItemUtils.createFilledResult(stack, player, new ItemStack(Items.GLASS_BOTTLE)));
                setting.fill(4);
            } else if (stack.isEmpty()) {
                if (setting.servings() == 0) hint(player, "water");
                else if (!pour(sp.serverLevel(), pos, setting)) hint(player, "cup");
            }
            return InteractionResult.CONSUME;
        } else if (setting.servings() > 0 && !player.isShiftKeyDown()) {
            setting.fill(0);
            if (PlayerSen.get(sp) < 60) PlayerSen.add(sp, 1);
            level.playSound(null, pos, SoundEvents.HONEY_DRINK, SoundSource.PLAYERS, .42F, 1.15F);
            return InteractionResult.CONSUME;
        } else {
            var item = setting.cup();
            if (level.removeBlock(pos, false) && !sp.addItem(item)) sp.drop(item, false);
        }
        level.playSound(null, pos, SoundEvents.DECORATED_POT_PLACE, SoundSource.BLOCKS, .44F, 1.35F);
        return InteractionResult.CONSUME;
    }

    private static void hint(Player player, String key) {
        player.displayClientMessage(Component.translatable("tea.twilight_wonderland." + key), true);
    }

    private static boolean pour(ServerLevel level, BlockPos pos, TeaSetting pot) {
        for (var side : Direction.Plane.HORIZONTAL) {
            var at = pos.relative(side);
            if (!level.hasChunkAt(at) || !(level.getBlockState(at).getBlock() instanceof TeaServiceBlock service)
                    || !service.isCup() || !(level.getBlockEntity(at) instanceof TeaSetting cup) || cup.servings() > 0) continue;
            cup.fill(1);
            pot.fill(pot.servings() - 1);
            level.playSound(null, at, SoundEvents.BOTTLE_FILL, SoundSource.BLOCKS, .6F, 1.1F);
            level.sendParticles(ParticleTypes.CLOUD, at.getX() + .5, at.getY() + .39, at.getZ() + .5, 3, .04, .04, .04, .006);
            return true;
        }
        return false;
    }
}
