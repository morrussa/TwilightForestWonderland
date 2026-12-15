package dev.twilightwonderland.worldgen;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.WonderlandLevels;
import dev.twilightwonderland.mixin.TowerChunkAccessor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pools.JigsawPlacement;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.RegisterEvent;
import twilightforest.world.components.structures.type.LichTowerStructure;

import java.util.Optional;

/** TF still owns progression protection, hints, creature lists and TFStructureStart persistence. */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class LichTower extends LichTowerStructure {
    private static final ResourceLocation ID = new ResourceLocation(TwilightWonderland.MOD_ID, "lich_tower");
    public static final ResourceKey<Structure> KEY = ResourceKey.create(Registries.STRUCTURE, ID);
    private static final ResourceLocation ANCHOR = ID.withSuffix("/anchor");
    private static final Codec<LichTower> TOWER_CODEC = RecordCodecBuilder.create(instance ->
            conquerStatusCodec(instance)
                    .and(StructureTemplatePool.CODEC.fieldOf("start_pool").forGetter(tower -> tower.startPool))
                    .apply(instance, LichTower::new));
    private static final StructureType<LichTower> TYPE = () -> TOWER_CODEC;
    private final Holder<StructureTemplatePool> startPool;

    private LichTower(ControlledSpawningConfig spawns, AdvancementLockConfig advancements, HintConfig hints,
                      DecorationConfig decoration, StructureSettings settings, Holder<StructureTemplatePool> startPool) {
        super(spawns, advancements, hints, decoration, settings);
        this.startPool = startPool;
    }

    @SubscribeEvent
    public static void register(RegisterEvent event) {
        event.register(Registries.BLOCK, new ResourceLocation(TwilightWonderland.MOD_ID, "lich_seal"), LichSealBlock::new);
        event.register(Registries.STRUCTURE_TYPE, ID, () -> TYPE);
    }

    @Override
    public StructureType<?> type() {
        return TYPE;
    }

    public static boolean inWonderland(LevelHeightAccessor height) {
        // Natural starts receive a ProtoChunk; /place receives the actual level.
        if (height instanceof TowerChunkAccessor chunk) height = chunk.twilightWonderland$generationLevel();
        return height instanceof Level level && WonderlandLevels.isWonderland(level);
    }

    @Override
    protected Optional<GenerationStub> findGenerationPoint(GenerationContext context) {
        if (!(context.chunkGenerator() instanceof WonderlandChunkGenerator) || !inWonderland(context.heightAccessor())) {
            return Optional.empty();
        }
        var chunk = context.chunkPos();
        int ground = adjustForTerrain(context, chunk.getMiddleBlockX(), chunk.getMiddleBlockZ());
        // The entry floor sits six blocks above the foundation. SinglePoolElement has ground delta 1.
        BlockPos start = chunk.getMiddleBlockPosition(ground - 5);
        return JigsawPlacement.addPieces(context, startPool, Optional.of(ANCHOR), 7, start,
                false, Optional.empty(), 112);
    }
}
