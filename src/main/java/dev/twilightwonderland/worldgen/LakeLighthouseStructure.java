package dev.twilightwonderland.worldgen;

import com.mojang.serialization.Codec;
import dev.twilightwonderland.TwilightWonderland;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import net.minecraft.world.level.levelgen.structure.templatesystem.BlockIgnoreProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.RegisterEvent;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;

/** A single template-backed start, placed after TF's structure steps so their decoration seed indices stay unchanged. */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class LakeLighthouseStructure extends Structure {
    public static final ResourceLocation ID = new ResourceLocation(TwilightWonderland.MOD_ID, "lake_lighthouse");
    public static final ResourceKey<Structure> KEY = ResourceKey.create(Registries.STRUCTURE, ID);
    private static final Codec<LakeLighthouseStructure> CODEC = simpleCodec(LakeLighthouseStructure::new);
    private static final StructureType<LakeLighthouseStructure> TYPE = () -> CODEC;
    private static final StructurePieceType PIECE_TYPE = LighthousePiece::new;
    private static final int TEMPLATE_CENTER = 15;

    private LakeLighthouseStructure(StructureSettings settings) {
        super(settings);
    }

    @SubscribeEvent
    public static void registerCodecs(RegisterEvent event) {
        event.register(Registries.STRUCTURE_TYPE, ID, () -> TYPE);
        event.register(Registries.STRUCTURE_PIECE, ID, () -> PIECE_TYPE);
    }

    @Override
    public StructureType<?> type() {
        return TYPE;
    }

    @Override
    protected Optional<GenerationStub> findGenerationPoint(GenerationContext context) {
        if (!(context.chunkGenerator() instanceof WonderlandChunkGenerator generator)) return Optional.empty();
        LakeOfTearsRegion lake = generator.lakeOfTears();
        if (!lake.centerChunk().equals(context.chunkPos())) return Optional.empty();

        BlockPos center = lake.centerAt(generator.getSeaLevel());
        BlockPos origin = center.offset(-TEMPLATE_CENTER, -2, -TEMPLATE_CENTER);
        return context.structureTemplateManager().get(ID).filter(template -> {
            Vec3i size = template.getSize();
            return size.getX() > TEMPLATE_CENTER && size.getZ() > TEMPLATE_CENTER && size.getY() > 0
                    && origin.getY() >= context.heightAccessor().getMinBuildHeight()
                    && origin.getY() + size.getY() <= context.heightAccessor().getMaxBuildHeight();
        }).map(template -> new GenerationStub(center, pieces ->
                pieces.addPiece(new LighthousePiece(template, origin, context.heightAccessor().getMinBuildHeight()))));
    }

    private static final class LighthousePiece extends StructurePiece {
        private final BlockPos origin;
        @Nullable
        private final StructureTemplate template;

        LighthousePiece(StructureTemplate template, BlockPos origin, int minY) {
            super(PIECE_TYPE, 0, bounds(template.getSize(), origin, minY));
            this.origin = origin;
            this.template = template;
        }

        LighthousePiece(StructurePieceSerializationContext context, CompoundTag tag) {
            super(PIECE_TYPE, tag);
            origin = BlockPos.of(tag.getLong("TemplateOrigin"));
            template = context.structureTemplateManager().get(ID).orElse(null);
        }

        private static BoundingBox bounds(Vec3i size, BlockPos origin, int minY) {
            return new BoundingBox(origin.getX(), minY, origin.getZ(), origin.getX() + size.getX() - 1,
                    origin.getY() + size.getY() - 1, origin.getZ() + size.getZ() - 1);
        }

        @Override
        protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
            tag.putLong("TemplateOrigin", origin.asLong());
        }

        @Override
        public void postProcess(WorldGenLevel level, StructureManager structures, ChunkGenerator generator,
                                RandomSource random, BoundingBox clip, ChunkPos chunk, BlockPos pivot) {
            if (template == null) return;
            placeFoundation(level, clip);
            // Use per-chunk settings; the same start can be read by several decoration tasks.
            var settings = new StructurePlaceSettings().setBoundingBox(clip).setIgnoreEntities(true)
                    .addProcessor(BlockIgnoreProcessor.STRUCTURE_AND_AIR);
            template.placeInWorld(level, origin, pivot, settings, random, Block.UPDATE_CLIENTS);
        }

        private void placeFoundation(WorldGenLevel level, BoundingBox clip) {
            int centerX = origin.getX() + TEMPLATE_CENTER, centerZ = origin.getZ() + TEMPLATE_CENTER;
            var pos = new BlockPos.MutableBlockPos();
            int bottom = Math.max(boundingBox.minY(), clip.minY());
            for (int x = Math.max(boundingBox.minX(), clip.minX()); x <= Math.min(boundingBox.maxX(), clip.maxX()); x++) {
                for (int z = Math.max(boundingBox.minZ(), clip.minZ()); z <= Math.min(boundingBox.maxZ(), clip.maxZ()); z++) {
                    int dx = Math.abs(x - centerX), dz = Math.abs(z - centerZ);
                    boolean piling = (dx == 11 || dx == 14) && dz == 0;
                    for (int y = Math.min(origin.getY() - 1, clip.maxY()); y >= bottom; y--) {
                        int depth = origin.getY() - y;
                        // Follow the template's clipped-corner plinth, then step inward toward the lake floor.
                        int radius = depth <= 2 ? 9 : depth <= 5 ? 8 : depth <= 8 ? 6 : 5;
                        if (!piling && (dx > radius || dz > radius || dx + dz > radius + 2 * radius / 3)) break;
                        pos.set(x, y, z);
                        if (level.getBlockState(pos).isFaceSturdy(level, pos, Direction.UP)) break;
                        Block material = depth == 3 && !piling ? Blocks.POLISHED_ANDESITE
                                : Math.floorMod(Mth.getSeed(pos), 4) == 0 ? Blocks.TUFF : Blocks.COBBLED_DEEPSLATE;
                        level.setBlock(pos, material.defaultBlockState(), Block.UPDATE_CLIENTS);
                    }
                }
            }
        }
    }
}
