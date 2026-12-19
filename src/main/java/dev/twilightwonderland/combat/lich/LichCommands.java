package dev.twilightwonderland.combat.lich;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.worldgen.LichStudioAnchorBlockEntity;
import dev.twilightwonderland.worldgen.LichStudioEaselBlock;
import dev.twilightwonderland.worldgen.LichStudioStoolBlock;
import dev.twilightwonderland.worldgen.LichStudioSwordBlock;
import dev.twilightwonderland.worldgen.LichTowerBlocks;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CandleBlock;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Comparator;

/**
 * Operator verification commands under {@code /wonderland lich} for staging and inspecting
 * every Cognitive Dissonance beat of the Wonderland Lich.
 */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID)
public final class LichCommands {
    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("wonderland")
                .then(Commands.literal("lich").requires(source -> source.hasPermission(2))
                        .then(Commands.literal("studio").executes(ctx -> {
                            ServerPlayer player = ctx.getSource().getPlayerOrException();
                            ServerLevel level = player.serverLevel();
                            BlockPos anchor = player.blockPosition().relative(player.getDirection(), 10);
                            stageDemoStudio(level, anchor, player.getDirection());
                            ctx.getSource().sendSuccess(() -> Component.literal(
                                    "Staged Painter studio at " + anchor.toShortString()), true);
                            return 1;
                        }))
                        .then(Commands.literal("awaken").executes(ctx -> triggerNearest(ctx.getSource().getPlayerOrException(), "awaken")))
                        .then(Commands.literal("parry").executes(ctx -> triggerNearest(ctx.getSource().getPlayerOrException(), "parry")))
                        .then(Commands.literal("stagger").executes(ctx -> triggerNearest(ctx.getSource().getPlayerOrException(), "stagger")))
                        .then(Commands.literal("phase").executes(ctx -> triggerNearest(ctx.getSource().getPlayerOrException(), "phase")))
                        .then(Commands.literal("death").executes(ctx -> triggerNearest(ctx.getSource().getPlayerOrException(), "death")))));
    }

    private static void stageDemoStudio(ServerLevel level, BlockPos anchor, Direction lookDir) {
        Direction backToPlayer = lookDir;
        Direction towardPlayer = lookDir.getOpposite();
        BlockPos stoolPos = anchor.relative(backToPlayer, 1);
        BlockPos easelPos = anchor.relative(backToPlayer, 3);
        BlockPos swordPos = anchor.relative(backToPlayer, 6).relative(lookDir.getClockWise(), 3);

        level.setBlock(anchor, LichTowerBlocks.LICH_STUDIO_ANCHOR.get().defaultBlockState(), Block.UPDATE_ALL);
        level.setBlock(stoolPos, LichTowerBlocks.LICH_STUDIO_STOOL.get().defaultBlockState()
                .setValue(LichStudioStoolBlock.FACING, backToPlayer)
                .setValue(LichStudioStoolBlock.KNOCKED, false), Block.UPDATE_ALL);
        level.setBlock(easelPos, LichTowerBlocks.LICH_STUDIO_EASEL.get().defaultBlockState()
                .setValue(LichStudioEaselBlock.FACING, towardPlayer)
                .setValue(LichStudioEaselBlock.STAGE, LichStudioEaselBlock.Stage.UPRIGHT_PAINTING), Block.UPDATE_ALL);
        level.setBlock(swordPos, LichTowerBlocks.LICH_STUDIO_SWORD.get().defaultBlockState()
                .setValue(LichStudioSwordBlock.FACING, backToPlayer), Block.UPDATE_ALL);

        for (int s : new int[]{-3, 3}) {
            BlockPos candlePos = anchor.relative(lookDir.getClockWise(), s);
            if (level.getBlockState(candlePos).canBeReplaced()) {
                level.setBlock(candlePos, Blocks.CANDLE.defaultBlockState()
                        .setValue(CandleBlock.CANDLES, 3)
                        .setValue(CandleBlock.LIT, true), Block.UPDATE_ALL);
            }
        }
        if (level.getBlockEntity(anchor) instanceof LichStudioAnchorBlockEntity be) {
            be.spawnDormantPainter(level);
        }
    }

    private static int triggerNearest(ServerPlayer player, String mode) {
        ServerLevel level = player.serverLevel();
        WonderlandLich lich = level.getEntitiesOfClass(WonderlandLich.class,
                        new AABB(player.blockPosition()).inflate(32.0), e -> !e.isShadowClone())
                .stream()
                .min(Comparator.comparingDouble(e -> e.distanceToSqr(player)))
                .orElse(null);
        if (lich == null) {
            player.sendSystemMessage(Component.literal("No Wonderland Lich within 32 blocks."));
            return 0;
        }
        LichCombat combat = lich.twilightWonderland$combat();
        switch (mode) {
            case "awaken" -> combat.beginStudioAwaken(player);
            case "parry" -> combat.startAction(LichAction.PARRY_RECOIL);
            case "stagger" -> combat.startAction(LichAction.STAGGER);
            case "phase" -> combat.startAction(LichAction.PHASE_TRANSITION);
            case "death" -> lich.hurt(level.damageSources().genericKill(), Float.MAX_VALUE);
            default -> {
                return 0;
            }
        }
        LichNetwork.sync(lich);
        player.sendSystemMessage(Component.literal("Triggered Lich beat: " + mode));
        return 1;
    }

    private LichCommands() {
    }
}
