package dev.twilightwonderland.decor;

import dev.twilightwonderland.WonderlandLevels;
import dev.twilightwonderland.boat.PaperBoat;
import dev.twilightwonderland.config.WonderlandConfig;
import dev.twilightwonderland.sen.ClientSen;
import dev.twilightwonderland.sen.PlayerSen;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BonemealableBlock;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * Tear Reeds ("泪岸芦苇"):
 * Waterlogged shoreline reeds lining Wonderland's Lake of Tears, jetties, and riverbanks.
 *
 * <p>Gameplay & dark-fairy-tale hooks:
 * <ul>
 *   <li>Crafts into paper and acts as a Wonderland reed ingredient for Ward-115 tablets.</li>
 *   <li>Gently cushions gliding {@link PaperBoat} entities so folded boats moor naturally along the shore.</li>
 *   <li>Drifts pale cattail fluff at high SEN, shifting to ash/spore wisps and faint whispering reeds at low SEN.</li>
 * </ul>
 */
public final class TearReedsBlock extends Block implements SimpleWaterloggedBlock, BonemealableBlock {
    public enum ReedPart implements StringRepresentable {
        SINGLE("single"),
        BOTTOM("bottom"),
        MIDDLE("middle"),
        TOP("top");

        private final String serialized;

        ReedPart(String serialized) {
            this.serialized = serialized;
        }

        @Override
        public String getSerializedName() {
            return serialized;
        }

        public boolean hasPlume() {
            return this == SINGLE || this == TOP;
        }
    }

    public static final EnumProperty<ReedPart> PART = EnumProperty.create("part", ReedPart.class);
    public static final BooleanProperty WATERLOGGED = BlockStateProperties.WATERLOGGED;
    public static final int MAX_HEIGHT = 4;
    private static final int WHISPER_VARIANTS = 4;
    private static final long WHISPER_COOLDOWN_TICKS = 500L;
    private static final Map<UUID, Long> NEXT_WHISPER_TICK = new WeakHashMap<>();

    private static final VoxelShape SHAPE = Block.box(2.0D, 0.0D, 2.0D, 14.0D, 16.0D, 14.0D);

    public TearReedsBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any()
                .setValue(PART, ReedPart.SINGLE)
                .setValue(WATERLOGGED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(PART, WATERLOGGED);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        Vec3 offset = state.getOffset(level, pos);
        return SHAPE.move(offset.x, offset.y, offset.z);
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        boolean waterlogged = level.getFluidState(pos).is(FluidTags.WATER);
        BlockState state = defaultBlockState().setValue(WATERLOGGED, waterlogged);
        if (!state.canSurvive(level, pos)) return null;
        return computePart(level, pos, state);
    }

    @Override
    public boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        BlockPos belowPos = pos.below();
        BlockState below = level.getBlockState(belowPos);
        if (below.is(this)) {
            int depth = 1;
            while (depth < MAX_HEIGHT && level.getBlockState(pos.below(depth + 1)).is(this)) {
                depth++;
            }
            return depth < MAX_HEIGHT;
        }
        if (!isValidSoil(below)) return false;
        // Reeds root either directly in shallow 1-block water OR along a damp water-adjacent bank.
        if (state.getValue(WATERLOGGED) || level.getFluidState(pos).is(FluidTags.WATER)) {
            return !level.getFluidState(pos.above()).is(FluidTags.WATER);
        }
        for (Direction dir : Direction.Plane.HORIZONTAL) {
            if (level.getFluidState(belowPos.relative(dir)).is(FluidTags.WATER)
                    || level.getFluidState(pos.relative(dir)).is(FluidTags.WATER)) {
                return true;
            }
        }
        return false;
    }

    public static boolean isValidSoil(BlockState state) {
        return state.is(BlockTags.DIRT)
                || state.is(BlockTags.SAND)
                || state.is(Blocks.CLAY)
                || state.is(Blocks.GRAVEL)
                || state.is(Blocks.MUD)
                || state.is(Blocks.MOSS_BLOCK);
    }

    @Override
    public BlockState updateShape(BlockState state, Direction dir, BlockState neighbor,
                                  LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        if (state.getValue(WATERLOGGED)) {
            level.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(level));
        }
        if (!state.canSurvive(level, pos)) {
            return state.getValue(WATERLOGGED) ? Blocks.WATER.defaultBlockState() : Blocks.AIR.defaultBlockState();
        }
        if (dir == Direction.UP || dir == Direction.DOWN) {
            return computePart(level, pos, state);
        }
        return super.updateShape(state, dir, neighbor, level, pos, neighborPos);
    }

    private BlockState computePart(BlockGetter level, BlockPos pos, BlockState state) {
        boolean above = level.getBlockState(pos.above()).is(this);
        boolean below = level.getBlockState(pos.below()).is(this);
        ReedPart part;
        if (above && below) part = ReedPart.MIDDLE;
        else if (above) part = ReedPart.BOTTOM;
        else if (below) part = ReedPart.TOP;
        else part = ReedPart.SINGLE;
        return state.setValue(PART, part);
    }

    @Override
    public FluidState getFluidState(BlockState state) {
        return state.getValue(WATERLOGGED) ? Fluids.WATER.getSource(false) : super.getFluidState(state);
    }

    @Override
    public void entityInside(BlockState state, Level level, BlockPos pos, Entity entity) {
        // Gentle mooring cushion: gliding paper boats slow down softly and nestle into shoreline reeds.
        if (entity instanceof PaperBoat boat) {
            Vec3 motion = boat.getDeltaMovement();
            double horizSqr = motion.x * motion.x + motion.z * motion.z;
            if (horizSqr > 0.0004D) {
                boat.setDeltaMovement(motion.x * 0.78D, motion.y, motion.z * 0.78D);
                if (!level.isClientSide && boat.tickCount % 12 == 0 && horizSqr > 0.006D) {
                    level.playSound(null, pos, SoundEvents.GRASS_STEP, SoundSource.BLOCKS, 0.22F, 1.25F);
                }
            }
            return;
        }

        // Low-SEN whispering reeds: passing through Wonderland reeds occasionally leaks quiet shore secrets.
        if (!level.isClientSide && entity instanceof ServerPlayer player && !player.isSpectator()
                && WonderlandLevels.isWonderland(level)) {
            Vec3 motion = player.getDeltaMovement();
            if (motion.x * motion.x + motion.z * motion.z < 0.0025D) return;
            if (PlayerSen.get(player) > WonderlandConfig.LOW_SEN_THRESHOLD.get()) return;
            long now = level.getGameTime();
            if (now < NEXT_WHISPER_TICK.getOrDefault(player.getUUID(), 0L)) return;
            if (level.random.nextInt(18) != 0) return;

            NEXT_WHISPER_TICK.put(player.getUUID(), now + WHISPER_COOLDOWN_TICKS);
            int idx = level.random.nextInt(WHISPER_VARIANTS);
            player.displayClientMessage(Component.translatable("whisper.twilight_wonderland.reeds." + idx)
                    .withStyle(ChatFormatting.DARK_PURPLE, ChatFormatting.ITALIC), true);
            player.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.AMBIENT, 0.22F, 0.55F);
            if (level instanceof ServerLevel server) {
                server.sendParticles(player, ParticleTypes.ASH, false,
                        pos.getX() + 0.5D, pos.getY() + 0.85D, pos.getZ() + 0.5D,
                        6, 0.32D, 0.28D, 0.32D, 0.01D);
            }
        }
    }

    @Override
    public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
        if (!state.getValue(PART).hasPlume()) return;
        boolean lowSen = ClientSen.get() <= WonderlandConfig.LOW_SEN_THRESHOLD.get();
        if (lowSen) {
            if (random.nextInt(7) == 0) {
                double x = pos.getX() + 0.25D + random.nextDouble() * 0.5D;
                double y = pos.getY() + 0.65D + random.nextDouble() * 0.3D;
                double z = pos.getZ() + 0.25D + random.nextDouble() * 0.5D;
                level.addParticle(random.nextInt(4) == 0 ? ParticleTypes.MYCELIUM : ParticleTypes.ASH,
                        x, y, z, (random.nextDouble() - 0.5D) * 0.015D, 0.012D, (random.nextDouble() - 0.5D) * 0.015D);
            }
        } else if (random.nextInt(14) == 0) {
            double x = pos.getX() + 0.25D + random.nextDouble() * 0.5D;
            double y = pos.getY() + 0.72D + random.nextDouble() * 0.25D;
            double z = pos.getZ() + 0.25D + random.nextDouble() * 0.5D;
            level.addParticle(ParticleTypes.WHITE_ASH,
                    x, y, z, (random.nextDouble() - 0.5D) * 0.012D, 0.01D, (random.nextDouble() - 0.5D) * 0.012D);
        }
    }

    @Override
    public boolean isValidBonemealTarget(LevelReader level, BlockPos pos, BlockState state, boolean isClient) {
        BlockPos top = findTop(level, pos);
        int height = measureHeight(level, top);
        return height < 3 && level.getBlockState(top.above()).isAir();
    }

    @Override
    public boolean isBonemealSuccess(Level level, RandomSource random, BlockPos pos, BlockState state) {
        return true;
    }

    @Override
    public void performBonemeal(ServerLevel level, RandomSource random, BlockPos pos, BlockState state) {
        BlockPos top = findTop(level, pos);
        BlockPos target = top.above();
        if (measureHeight(level, top) < 3 && level.getBlockState(target).isAir()) {
            level.setBlock(target, defaultBlockState().setValue(PART, ReedPart.TOP), Block.UPDATE_ALL);
        }
    }

    private BlockPos findTop(BlockGetter level, BlockPos pos) {
        BlockPos cursor = pos;
        for (int i = 0; i < MAX_HEIGHT; i++) {
            if (!level.getBlockState(cursor.above()).is(this)) break;
            cursor = cursor.above();
        }
        return cursor;
    }

    private int measureHeight(BlockGetter level, BlockPos top) {
        int h = 1;
        BlockPos cursor = top;
        while (h < MAX_HEIGHT && level.getBlockState(cursor.below()).is(this)) {
            h++;
            cursor = cursor.below();
        }
        return h;
    }

    /**
     * Places a complete 2- or 3-block tall reed stalk during world generation,
     * waterlogging the bottom block automatically if it sits in shallow water.
     */
    public static void placeStalk(LevelAccessor level, BlockPos basePos, int height) {
        int clamped = Math.max(1, Math.min(MAX_HEIGHT, height));
        Block block = WonderlandDecorContent.TEAR_REEDS.get();
        for (int dy = 0; dy < clamped; dy++) {
            BlockPos p = basePos.above(dy);
            boolean wet = dy == 0 && level.getFluidState(p).is(FluidTags.WATER);
            ReedPart part;
            if (clamped == 1) part = ReedPart.SINGLE;
            else if (dy == 0) part = ReedPart.BOTTOM;
            else if (dy == clamped - 1) part = ReedPart.TOP;
            else part = ReedPart.MIDDLE;
            level.setBlock(p, block.defaultBlockState()
                    .setValue(PART, part)
                    .setValue(WATERLOGGED, wet), Block.UPDATE_CLIENTS);
        }
    }
}
