package dev.twilightwonderland.worldgen;

import dev.twilightwonderland.WonderlandLevels;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import twilightforest.entity.monster.LichMinion;
import twilightforest.init.TFEntities;

import java.util.ArrayList;
import java.util.List;

/**
 * Trial 3 ("Crimson Chalice Severance") alchemical soul-drain vessel.
 *
 * <ul>
 *   <li>{@code kind=0} (Apothecary Alembic): quenched via adjacent water cauldron chill line.</li>
 *   <li>{@code kind=1} (Sanctuary Tether): summons 2 tethered {@link LichMinion} guardians; draining
 *       succeeds once they are slain (teaches Phase 2 minion-clearing counterplay).</li>
 *   <li>{@code kind=2} (Choir Coupled Vessels): 3 linked vessels in a row; turning one toggles itself
 *       and its immediate neighbors ({@code dist <= 2.5}). Emptying all 3 severs the final feed.</li>
 * </ul>
 */
public final class SoulValveBlock extends Block {
    public static final IntegerProperty LEVEL = IntegerProperty.create("level", 0, 2);
    public static final IntegerProperty KIND = IntegerProperty.create("kind", 0, 2);
    public static final BooleanProperty DONE = BooleanProperty.create("done");

    public static final int KIND_ALEMBIC = 0;
    public static final int KIND_TETHER = 1;
    public static final int KIND_COUPLED = 2;

    private static final VoxelShape SHAPE = Block.box(2.0, 0.0, 2.0, 14.0, 16.0, 14.0);

    public SoulValveBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any()
                .setValue(LEVEL, 2)
                .setValue(KIND, KIND_ALEMBIC)
                .setValue(DONE, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(LEVEL, KIND, DONE);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand,
                                 BlockHitResult hit) {
        if (player.isSpectator()) return InteractionResult.PASS;
        if (!(level instanceof ServerLevel server)) return InteractionResult.SUCCESS;
        if (!WonderlandLevels.isWonderland(level) || !LichSealBlock.canInteractWithTower(server, player)) {
            return InteractionResult.CONSUME;
        }
        if (state.getValue(DONE)) {
            player.displayClientMessage(Component.translatable("message.twilight_wonderland.soul_valve.done"), true);
            return InteractionResult.CONSUME;
        }

        int kind = state.getValue(KIND);
        if (kind == KIND_ALEMBIC) {
            return handleAlembic(server, state, pos, player);
        } else if (kind == KIND_TETHER) {
            return handleTether(server, state, pos, player);
        } else {
            return handleCoupled(server, pos, player);
        }
    }

    private InteractionResult handleAlembic(ServerLevel server, BlockState state, BlockPos pos, Player player) {
        // Consume 1 water level from a nearby cauldron if available for visceral alchemical quenching
        for (BlockPos scan : BlockPos.betweenClosed(pos.offset(-3, -1, -3), pos.offset(3, 1, 3))) {
            BlockState nearby = server.getBlockState(scan);
            if (nearby.is(Blocks.WATER_CAULDRON)) {
                LayeredCauldronBlock.lowerFillLevel(nearby, server, scan);
                server.sendParticles(ParticleTypes.CLOUD, scan.getX() + 0.5, scan.getY() + 1.0, scan.getZ() + 0.5,
                        14, 0.25, 0.25, 0.25, 0.04);
                break;
            }
        }
        server.setBlockAndUpdate(pos, state.setValue(LEVEL, 0).setValue(DONE, true));
        server.sendParticles(ParticleTypes.CLOUD, pos.getX() + 0.5, pos.getY() + 1.1, pos.getZ() + 0.5,
                20, 0.3, 0.35, 0.3, 0.05);
        server.playSound(null, pos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 1.2F, 1.1F);
        LichSealBlock.lightConduitChain(server, pos, 2);
        LichSealBlock.advanceNearbySeal(server, pos, 2, player);
        return InteractionResult.CONSUME;
    }

    private InteractionResult handleTether(ServerLevel server, BlockState state, BlockPos pos, Player player) {
        int current = state.getValue(LEVEL);
        if (current >= 2) {
            // Awaken 2 tethered Lich Minions to teach minion-clearing counterplay
            for (int i = 0; i < 2; i++) {
                LichMinion minion = TFEntities.LICH_MINION.get().create(server);
                if (minion != null) {
                    double ox = (i == 0 ? -1.8 : 1.8);
                    minion.moveTo(pos.getX() + 0.5 + ox, pos.getY() + 0.2, pos.getZ() + 0.5, 0.0F, 0.0F);
                    minion.setTarget(player);
                    server.addFreshEntity(minion);
                    server.sendParticles(ParticleTypes.CRIMSON_SPORE, minion.getX(), minion.getY() + 1.0, minion.getZ(),
                            18, 0.3, 0.5, 0.3, 0.04);
                }
            }
            server.setBlockAndUpdate(pos, state.setValue(LEVEL, 1));
            server.playSound(null, pos, SoundEvents.WITHER_SPAWN, SoundSource.BLOCKS, 0.6F, 1.5F);
            player.displayClientMessage(Component.translatable("message.twilight_wonderland.soul_valve.tether_awoke"), true);
            return InteractionResult.CONSUME;
        }
        List<LichMinion> alive = server.getEntitiesOfClass(LichMinion.class, new AABB(pos).inflate(14.0),
                m -> m.isAlive());
        if (!alive.isEmpty()) {
            for (LichMinion m : alive) {
                server.sendParticles(ParticleTypes.DAMAGE_INDICATOR, m.getX(), m.getY() + 1.4, m.getZ(),
                        6, 0.25, 0.25, 0.25, 0.02);
            }
            server.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.BLOCKS, 0.9F, 0.65F);
            player.displayClientMessage(Component.translatable("message.twilight_wonderland.soul_valve.tether_alive",
                    alive.size()), true);
            return InteractionResult.CONSUME;
        }
        server.setBlockAndUpdate(pos, state.setValue(LEVEL, 0).setValue(DONE, true));
        server.sendParticles(ParticleTypes.END_ROD, pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5,
                20, 0.3, 0.4, 0.3, 0.05);
        server.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 1.4F, 1.25F);
        LichSealBlock.lightConduitChain(server, pos, 2);
        LichSealBlock.advanceNearbySeal(server, pos, 2, player);
        return InteractionResult.CONSUME;
    }

    private InteractionResult handleCoupled(ServerLevel server, BlockPos pos, Player player) {
        List<BlockPos> group = new ArrayList<>();
        for (BlockPos scan : BlockPos.betweenClosed(pos.offset(-5, 0, -5), pos.offset(5, 0, 5))) {
            BlockState s = server.getBlockState(scan);
            if (s.getBlock() instanceof SoulValveBlock && s.getValue(KIND) == KIND_COUPLED && !s.getValue(DONE)) {
                group.add(scan.immutable());
            }
        }
        for (BlockPos target : group) {
            if (target.distSqr(pos) <= 6.25) { // self + immediate neighbors spaced 2 blocks apart
                BlockState s = server.getBlockState(target);
                int flipped = s.getValue(LEVEL) == 0 ? 2 : 0;
                server.setBlockAndUpdate(target, s.setValue(LEVEL, flipped));
                server.sendParticles(ParticleTypes.CRIMSON_SPORE, target.getX() + 0.5, target.getY() + 0.8, target.getZ() + 0.5,
                        10, 0.2, 0.3, 0.2, 0.03);
            }
        }
        server.playSound(null, pos, SoundEvents.BREWING_STAND_BREW, SoundSource.BLOCKS, 1.0F, 1.2F);

        boolean allEmpty = !group.isEmpty() && group.stream()
                .allMatch(p -> server.getBlockState(p).getValue(LEVEL) == 0);
        if (allEmpty) {
            for (BlockPos target : group) {
                BlockState s = server.getBlockState(target);
                server.setBlockAndUpdate(target, s.setValue(DONE, true));
            }
            server.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 1.5F, 1.3F);
            LichSealBlock.lightConduitChain(server, pos, 2);
            LichSealBlock.advanceNearbySeal(server, pos, 2, player);
        } else {
            long filled = group.stream().filter(p -> server.getBlockState(p).getValue(LEVEL) > 0).count();
            player.displayClientMessage(Component.translatable("message.twilight_wonderland.soul_valve.coupled_hint",
                    filled), true);
        }
        return InteractionResult.CONSUME;
    }
}
