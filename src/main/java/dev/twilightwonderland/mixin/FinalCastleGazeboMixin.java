package dev.twilightwonderland.mixin;

import dev.twilightwonderland.narrative.WonderlandArchiveBooks;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LecternBlock;
import net.minecraft.world.level.block.entity.LecternBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import twilightforest.world.components.structures.TFStructureComponent;
import twilightforest.world.components.structures.finalcastle.FinalCastleBossGazeboComponent;

/**
 * Replaces the Final Castle Boss Gazebo's immersion-breaking "Final Castle WIP / Join our Discord"
 * hologram with localized Wonderland/Alice finale inscriptions and a Lectern holding the Final Folio.
 */
@Mixin(TFStructureComponent.class)
public abstract class FinalCastleGazeboMixin extends StructurePiece {
    protected FinalCastleGazeboMixin(StructurePieceType type, int genDepth, BoundingBox boundingBox) {
        super(type, genDepth, boundingBox);
    }

    @Inject(method = "setInvisibleTextEntity", at = @At("HEAD"), cancellable = true, remap = false)
    private void twilightWonderland$replaceFinalGazeboWipSign(
            WorldGenLevel world, int x, int y, int z, BoundingBox sbb,
            String rawText, boolean forcePlace, float additionalYOffset, CallbackInfo ci) {
        if (!forcePlace || !((Object) this instanceof FinalCastleBossGazeboComponent)) {
            return;
        }
        ci.cancel();

        BlockPos pos = new BlockPos(this.getWorldX(x, z), this.getWorldY(y), this.getWorldZ(x, z));
        if (!sbb.isInside(pos)) {
            return;
        }

        Component line;
        float yOffset;
        boolean placeLectern = false;
        switch (rawText) {
            case "Final Castle WIP." -> {
                line = Component.translatable("gazebo.twilight_wonderland.line1")
                        .withStyle(ChatFormatting.WHITE);
                yOffset = 2.65F;
            }
            case "Join our Discord server to" -> {
                line = Component.translatable("gazebo.twilight_wonderland.line2")
                        .withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC);
                yOffset = 2.25F;
            }
            case "follow development of the mod:" -> {
                line = Component.translatable("gazebo.twilight_wonderland.line3")
                        .withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC);
                yOffset = 1.90F;
            }
            case "discord.experiment115.com" -> {
                line = Component.translatable("gazebo.twilight_wonderland.line4")
                        .withStyle(ChatFormatting.DARK_GRAY);
                yOffset = 1.55F;
                placeLectern = true;
            }
            default -> {
                return;
            }
        }

        twilightWonderland$spawnLocalizedHologram(world, pos, yOffset, line);
        if (placeLectern) {
            twilightWonderland$placeFinalFolioLectern(world, pos);
        }
    }

    @Unique
    private static void twilightWonderland$spawnLocalizedHologram(
            WorldGenLevel world, BlockPos pos, float yOffset, Component text) {
        ArmorStand stand = new ArmorStand(EntityType.ARMOR_STAND, world.getLevel());
        stand.setCustomName(text);
        stand.moveTo(pos.getX() + 0.5, pos.getY() + yOffset, pos.getZ() + 0.5, 0.0F, 0.0F);
        stand.setInvisible(true);
        stand.setCustomNameVisible(true);
        stand.setSilent(true);
        stand.setNoGravity(true);
        stand.getEntityData().set(ArmorStand.DATA_CLIENT_FLAGS,
                (byte) (stand.getEntityData().get(ArmorStand.DATA_CLIENT_FLAGS) | 16));
        world.addFreshEntity(stand);
    }

    @Unique
    private static void twilightWonderland$placeFinalFolioLectern(WorldGenLevel world, BlockPos pos) {
        if (!world.getBlockState(pos).isAir()) {
            return;
        }
        BlockState lecternState = Blocks.LECTERN.defaultBlockState().setValue(LecternBlock.HAS_BOOK, true);
        world.setBlock(pos, lecternState, 2);
        if (world.getBlockEntity(pos) instanceof LecternBlockEntity lectern) {
            lectern.setBook(WonderlandArchiveBooks.create(WonderlandArchiveBooks.Folio.GOING_TO_ALICE));
        }
    }
}
