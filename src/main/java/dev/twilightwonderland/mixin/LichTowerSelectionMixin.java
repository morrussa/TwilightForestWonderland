package dev.twilightwonderland.mixin;

import dev.twilightwonderland.worldgen.LichTower;
import dev.twilightwonderland.worldgen.WonderlandChunkGenerator;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.StructureSet.StructureSelectionEntry;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import twilightforest.init.TFStructures;

/** Keep TF's placement, weight, biome test and reference bookkeeping. No second structure set. */
@Mixin(ChunkGenerator.class)
public abstract class LichTowerSelectionMixin {
    @ModifyVariable(method = "tryGenerateStructure", at = @At("HEAD"), argsOnly = true)
    private StructureSelectionEntry twilightWonderland$selectTower(
            StructureSelectionEntry entry, StructureSelectionEntry original, StructureManager manager, RegistryAccess access, RandomState random,
            StructureTemplateManager templates, long seed, ChunkAccess chunk, ChunkPos chunkPos, SectionPos sectionPos) {
        if (!((Object) this instanceof WonderlandChunkGenerator) || !entry.structure().is(TFStructures.LICH_TOWER)
                || !LichTower.inWonderland(chunk)) return entry;
        return StructureSet.entry(access.registryOrThrow(Registries.STRUCTURE).getHolderOrThrow(LichTower.KEY), entry.weight());
    }
}