package dev.twilightwonderland.worldgen;

import dev.twilightwonderland.WonderlandLevels;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;
import twilightforest.init.TFBlocks;
import twilightforest.util.LandmarkUtil;

/** One shaft, one shared save: no player flags, item keys or global dimension cache. */
public final class LichSealBlock extends Block {
    public static final IntegerProperty TIER = IntegerProperty.create("tier", 0, 3);
    public static final BooleanProperty LIT = BlockStateProperties.LIT;
    public static final int MEMORY = 1;
    public static final int WARD = 2;
    public static final int DRAIN = 4;
    public static final int ALL = MEMORY | WARD | DRAIN;

    public LichSealBlock() {
        super(Properties.of().strength(-1, 3600000).noLootTable().pushReaction(PushReaction.BLOCK)
                .sound(SoundType.AMETHYST).lightLevel(state -> state.getValue(LIT) ? 15 : 6));
        registerDefaultState(stateDefinition.any().setValue(TIER, 0).setValue(LIT, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(TIER, LIT);
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand,
                                 BlockHitResult hit) {
        if (!WonderlandLevels.isWonderland(level) || player.isSpectator()) return InteractionResult.PASS;
        if (!(level instanceof ServerLevel server)) return InteractionResult.SUCCESS;
        var tower = level.registryAccess().registryOrThrow(Registries.STRUCTURE).getOrThrow(LichTower.KEY);
        if (LandmarkUtil.isProgressionEnforced(level) && !player.isCreative()
                && tower instanceof LichTower landmark && !landmark.doesPlayerHaveRequiredAdvancements(player)) {
            return hint(player, "naga");
        }
        int tier = state.getValue(TIER);
        if (state.getValue(LIT)) return hint(player, "lit_" + tier);
        if (tier == 3 && level.getDifficulty() == Difficulty.PEACEFUL) return hint(player, "peaceful");
        level.setBlockAndUpdate(pos, tier == 3 ? TFBlocks.LICH_BOSS_SPAWNER.get().defaultBlockState()
                : state.setValue(LIT, true));
        server.sendParticles(ParticleTypes.END_ROD, pos.getX() + 0.5, pos.getY() + 1.1, pos.getZ() + 0.5,
                32, 0.45, 0.6, 0.45, 0.06);
        level.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 2, 0.7F + tier * 0.25F);
        if (tier == 3) {
            player.displayClientMessage(Component.translatable("message.twilight_wonderland.lich_seal.awake",
                    Integer.bitCount(severedAt(server, pos))), true);
            return InteractionResult.CONSUME;
        }
        return hint(player, "lit_" + tier);
    }

    /** One column in the boss's home chunk. Templates can vary in height and order. */
    public static int severedAt(ServerLevel level, BlockPos crown) {
        int lit = 0;
        var cursor = crown.mutable();
        for (int i = 1; i <= 96 && lit != ALL; i++) {
            BlockState below = level.getBlockState(cursor.setY(crown.getY() - i));
            if (below.getBlock() instanceof LichSealBlock && below.getValue(LIT) && below.getValue(TIER) < 3) {
                lit |= 1 << below.getValue(TIER);
            }
        }
        return lit;
    }

    private static InteractionResult hint(Player player, String key) {
        player.displayClientMessage(Component.translatable("message.twilight_wonderland.lich_seal." + key), true);
        return InteractionResult.CONSUME;
    }
}
