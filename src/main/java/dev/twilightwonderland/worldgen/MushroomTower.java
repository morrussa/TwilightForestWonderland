package dev.twilightwonderland.worldgen;

import com.mojang.serialization.Codec;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.hatter.MadHatterEntities;
import dev.twilightwonderland.town.TownAddress;
import dev.twilightwonderland.town.TownResidents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.QuartPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.RegisterEvent;
import twilightforest.util.LegacyLandmarkPlacements;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.Optional;

/** Six O'Clock. The south-facing dial is the town map, independent of the world's time. */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class MushroomTower extends Structure {
    public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath(TwilightWonderland.MOD_ID, "mushroom_tower");
    private static final Codec<MushroomTower> CODEC = simpleCodec(MushroomTower::new);
    private static final StructureType<MushroomTower> TYPE = () -> CODEC;
    private static final StructurePieceType PIECE = TownPiece::new;
    private static final int HEIGHT = 120;

    private MushroomTower(StructureSettings settings) { super(settings); }

    @SubscribeEvent
    public static void register(RegisterEvent event) {
        event.register(Registries.STRUCTURE_TYPE, ID, () -> TYPE);
        event.register(Registries.STRUCTURE_PIECE, ID, () -> PIECE);
    }

    @Override public StructureType<?> type() { return TYPE; }

    /** A roll call belongs to the saved structure, not to the visiting player. An old, empty
     * tower gets its first occupants on first approach. Death or travel never frees a slot. */
    public void populate(ServerLevel level, LevelChunk center) {
        var start = center.getStartForStructure(this);
        if (start == null || !start.isValid()) return;
        for (var piece : start.getPieces()) {
            if (!(piece instanceof TownPiece town)) continue;
            for (var address : TownAddress.values()) {
                if (!town.arrivals.contains(address) && TownResidents.moveIn(level, town.anchor, address)) {
                    town.arrivals.add(address);
                    center.setUnsaved(true);
                }
            }
            if (!town.hatterArrived && MadHatterEntities.moveIn(level, town.anchor)) {
                town.hatterArrived = true;
                center.setUnsaved(true);
            }
        }
    }

    @Override
    protected Optional<GenerationStub> findGenerationPoint(GenerationContext context) {
        if (!(context.chunkGenerator() instanceof WonderlandChunkGenerator generator)) return Optional.empty();
        var cp = context.chunkPos();
        int x = cp.getMiddleBlockX(), z = cp.getMiddleBlockZ(), sea = generator.getSeaLevel();
        var biome = context.biomeSource().getNoiseBiome(QuartPos.fromBlock(x), QuartPos.fromBlock(sea),
                QuartPos.fromBlock(z), context.randomState().sampler());
        if (!context.validBiome().test(biome)) return Optional.empty();
        // TF 4.3's blockNearLandmarkCenter shifts by (4 + offset); check the actual chunk grid.
        for (int dx = -6; dx <= 6; dx++) for (int dz = -6; dz <= 6; dz++) {
            if (dx * dx + dz * dz <= 36 && LegacyLandmarkPlacements.chunkHasLandmarkCenter(cp.x + dx, cp.z + dz))
                return Optional.empty();
        }
        var region = generator.finalRegion();
        if (Math.hypot(x - region.centerX(), z - region.centerZ()) < 260) return Optional.empty();
        for (var lake : generator.lakesOfTears()) {
            if (Math.hypot(x - lake.centerX(), z - lake.centerZ()) < LakeOfTearsRegion.MAX_RADIUS + 80)
                return Optional.empty();
        }
        // Only the root flare and the south porch touch the ground; the other roofs hang over the forest.
        int[] ground = new int[9];
        int i = 0;
        for (int dx : new int[]{-9, 0, 9}) for (int dz : new int[]{-9, 0, 13}) {
            ground[i++] = generator.getFirstOccupiedHeight(x + dx, z + dz, Heightmap.Types.OCEAN_FLOOR_WG,
                    context.heightAccessor(), context.randomState());
        }
        Arrays.sort(ground);
        int y = ground[4] + 1;
        if (ground[0] < sea || ground[8] - ground[0] > 6 || y + HEIGHT > context.heightAccessor().getMaxBuildHeight())
            return Optional.empty();
        BlockPos anchor = cp.getMiddleBlockPosition(y);
        return Optional.of(new GenerationStub(anchor, builder ->
                builder.addPiece(new TownPiece(anchor, context.structureTemplateManager()))));
    }

    // The templates are cut on chunk boundaries, not by room. Placement never walks the
    // other 20 columns of the tower and never repairs shapes by writing into a neighbour.
    private static final class TownPiece extends StructurePiece {
        private final BlockPos anchor;
        private final StructureTemplateManager templates;
        private final EnumSet<TownAddress> arrivals = EnumSet.noneOf(TownAddress.class);
        private boolean hatterArrived;

        TownPiece(BlockPos anchor, StructureTemplateManager templates) {
            super(PIECE, 0, BoundingBox.fromCorners(anchor.offset(-40, -12, -40), anchor.offset(39, HEIGHT - 1, 39)));
            this.anchor = anchor;
            this.templates = templates;
        }

        TownPiece(StructurePieceSerializationContext context, CompoundTag tag) {
            super(PIECE, tag);
            anchor = BlockPos.of(tag.getLong("Anchor"));
            templates = context.structureTemplateManager();
            for (var job : TownAddress.values()) {
                if (tag.getBoolean("Resident_" + job.getSerializedName())) arrivals.add(job);
            }
            hatterArrived = tag.getBoolean("HatterArrived");
        }

        @Override protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
            tag.putLong("Anchor", anchor.asLong());
            for (var job : arrivals) tag.putBoolean("Resident_" + job.getSerializedName(), true);
            if (hatterArrived) tag.putBoolean("HatterArrived", true);
        }

        @Override
        public void postProcess(WorldGenLevel level, StructureManager structures, ChunkGenerator generator,
                                RandomSource random, BoundingBox clip, ChunkPos chunk, BlockPos pivot) {
            int col = chunk.x - (anchor.getX() >> 4), row = chunk.z - (anchor.getZ() >> 4);
            if (Math.abs(col) == 2 && Math.abs(row) == 2) return;
            var id = ID.withSuffix("/town_" + (col + 2) + "_" + (row + 2));
            var template = templates.get(id);
            if (template.isEmpty()) return;
            var origin = new BlockPos(chunk.getMinBlockX(), anchor.getY(), chunk.getMinBlockZ());
            if (Math.abs(col) <= 1 && Math.abs(row) <= 1) supportRoots(level, clip, origin);
            var settings = new StructurePlaceSettings().setBoundingBox(clip).setKnownShape(true).setIgnoreEntities(true);
            template.get().placeInWorld(level, origin, pivot, settings, random, Block.UPDATE_CLIENTS);
        }

        private void supportRoots(WorldGenLevel level, BoundingBox clip, BlockPos origin) {
            for (int i = 0; i < 16; i++) for (int j = 0; j < 16; j++) {
                int x = origin.getX() + i - anchor.getX(), z = origin.getZ() + j - anchor.getZ();
                if (x * x + z * z > 14 * 14 && !(z > 0 && z <= 18 && Math.abs(x) <= 5)) continue;
                WonderlandStructureHelper.fillDownward(level, clip, anchor, Direction.SOUTH,
                        x, -1, z, 11, Blocks.MOSSY_STONE_BRICKS.defaultBlockState());
            }
        }
    }
}
