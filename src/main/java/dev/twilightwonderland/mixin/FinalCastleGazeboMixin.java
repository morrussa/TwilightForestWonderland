package dev.twilightwonderland.mixin;

import dev.twilightwonderland.narrative.FinalCastleInterim;
import dev.twilightwonderland.worldgen.WonderlandChunkGenerator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import twilightforest.world.components.structures.TFStructureComponent;
import twilightforest.world.components.structures.finalcastle.FinalCastleBossGazeboComponent;

/**
 * Replaces the upstream Final Castle WIP hologram with the Wonderland ceremonial guillotine sanctum.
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
        if (!forcePlace || !((Object) this instanceof FinalCastleBossGazeboComponent)
                || WonderlandChunkGenerator.in(world.getLevel()) == null) {
            return;
        }
        ci.cancel();
        if (!"Final Castle WIP.".equals(rawText)) return;
        BlockPos core = new BlockPos(this.getWorldX(x, z), this.getWorldY(y), this.getWorldZ(x, z));
        // Local z=0 is the entrance wall; the apparatus faces back towards that entrance.
        Direction facing = this.getOrientation() == null ? Direction.NORTH : this.getOrientation().getOpposite();
        // Open the entrance in the force-field wall before placing the gothic archway & soul lantern.
        for (int doorX = 9; doorX <= 11; doorX++) {
            for (int doorY = 0; doorY <= 4; doorY++) {
                BlockPos door = new BlockPos(this.getWorldX(doorX, 0), this.getWorldY(doorY),
                        this.getWorldZ(doorX, 0));
                if (sbb.isInside(door)) world.setBlock(door, Blocks.AIR.defaultBlockState(), 2);
            }
        }
        BlockPos lanternClear = new BlockPos(this.getWorldX(10, 0), this.getWorldY(5), this.getWorldZ(10, 0));
        if (sbb.isInside(lanternClear)) world.setBlock(lanternClear, Blocks.AIR.defaultBlockState(), 2);
        FinalCastleInterim.place(world, core, facing, sbb);
    }
}
