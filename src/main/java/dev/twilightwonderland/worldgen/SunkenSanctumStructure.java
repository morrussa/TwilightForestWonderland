package dev.twilightwonderland.worldgen;

import com.mojang.serialization.Codec;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.lake.AbyssalBellLanternBlock;
import dev.twilightwonderland.lake.TearCrystalClusterBlock;
import dev.twilightwonderland.lake.WardDrainGrateBlock;
import dev.twilightwonderland.lake.WonderlandLakeContent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChainBlock;
import net.minecraft.world.level.block.WallSignBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.RegisterEvent;
import twilightforest.block.WroughtIronFenceBlock;

import java.util.Optional;

/**
 * Phase 2 Major Deep-Water Wonder — Sunken Ward-115 Hydrotherapy Sanctum ("沉没的115号水疗圣殿"):
 * Generates squarely on the deep Abyssal Chasm floor of every lighthouse-free Lake of Tears,
 * leaving the lake surface eerily open while projecting four glowing Tear Vent bubble plumes and
 * chained Abyssal Bell Lantern guide beacons up into the dark water column.
 *
 * <p>Features a Victorian-Gothic drowned rotunda, checkered Ward-115 white-tile nave, two dry
 * pressurized Air-Bell Dome side chapels (West & East), a central pry-open Ward Drain Grate and
 * 1x1 Mushroom-Shrunk bypass vent leading down into a deep sub-floor treasure vault.
 */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class SunkenSanctumStructure extends Structure {
    public static final ResourceLocation ID = new ResourceLocation(TwilightWonderland.MOD_ID, "sunken_sanctum");
    public static final ResourceKey<Structure> KEY = ResourceKey.create(Registries.STRUCTURE, ID);
    public static final ResourceLocation LOOT_TABLE = new ResourceLocation(TwilightWonderland.MOD_ID, "chests/sunken_ward_sanctum");

    /** Deterministic runtime handle for a lighthouse-free Lake of Tears sub-floor Ward-115 vault. */
    public record SanctumVault(BlockPos anchor, Direction facing, Vec3 seatPos, float awayYaw) {
        public boolean contains(Vec3 pos) {
            return Math.abs(pos.x - (anchor.getX() + 0.5D)) <= 5.2D
                    && Math.abs(pos.z - (anchor.getZ() + 0.5D)) <= 5.2D
                    && pos.y >= anchor.getY() - 4.5D
                    && pos.y <= anchor.getY() + 1.5D;
        }

        public boolean isVerifiedLoaded(ServerLevel level) {
            BlockPos floor = anchor.below(4);
            if (!level.hasChunk(floor.getX() >> 4, floor.getZ() >> 4)) return false;
            return level.getBlockState(floor).is(Blocks.QUARTZ_BRICKS);
        }
    }

    public static Optional<SanctumVault> findVaultAt(ServerLevel level, Vec3 pos) {
        return findNearestVault(level, pos, 8.0D).filter(v -> v.contains(pos));
    }

    public static Optional<SanctumVault> findNearestVault(ServerLevel level, Vec3 center, double maxRadius) {
        WonderlandChunkGenerator generator = WonderlandChunkGenerator.in(level);
        if (generator == null) return Optional.empty();
        int seaLevel = generator.getSeaLevel();
        int minSafeY = level.getMinBuildHeight() + 9;
        int anchorY = Math.max(minSafeY, seaLevel - 23);
        double bestSq = maxRadius * maxRadius;
        SanctumVault best = null;
        Direction[] dirs = {Direction.SOUTH, Direction.WEST, Direction.NORTH, Direction.EAST};
        for (LakeOfTearsRegion lake : generator.lakesOfTears()) {
            if (lake.hasLighthouse()) continue;
            BlockPos anchor = lake.centerAt(anchorY);
            double dx = (anchor.getX() + 0.5D) - center.x;
            double dz = (anchor.getZ() + 0.5D) - center.z;
            double dy = (anchor.getY() - 2.0D) - center.y;
            double dSq = dx * dx + dy * dy + dz * dz;
            if (dSq > bestSq) continue;
            long h = WonderlandStructureHelper.hash2D(level.getSeed(), lake.centerChunk().x, lake.centerChunk().z, 0x53414E4354554D31L);
            Direction facing = dirs[(int) Math.floorMod(h, 4)];
            double seatX = WonderlandStructureHelper.worldX(anchor, facing, 0.0D, -1.65D);
            double seatZ = WonderlandStructureHelper.worldZ(anchor, facing, 0.0D, -1.65D);
            float awayYaw = WonderlandStructureHelper.rotateYaw(facing, 180.0F);
            SanctumVault candidate = new SanctumVault(anchor, facing, new Vec3(seatX, anchor.getY() - 3.0D, seatZ), awayYaw);
            if (candidate.isVerifiedLoaded(level)) {
                bestSq = dSq;
                best = candidate;
            }
        }
        return Optional.ofNullable(best);
    }

    private static final Codec<SunkenSanctumStructure> CODEC = simpleCodec(SunkenSanctumStructure::new);
    private static final StructureType<SunkenSanctumStructure> TYPE = () -> CODEC;
    private static final StructurePieceType PIECE_TYPE = SanctumPiece::new;

    private SunkenSanctumStructure(StructureSettings settings) {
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
        Optional<LakeOfTearsRegion> lakeOpt = generator.lakeByCenterChunk(context.chunkPos());
        if (lakeOpt.isEmpty()) return Optional.empty();
        LakeOfTearsRegion lake = lakeOpt.get();
        // Only lighthouse-free Lakes of Tears host the central deep Sunken Sanctum!
        if (lake.hasLighthouse()) return Optional.empty();

        int seaLevel = generator.getSeaLevel();
        int minSafeY = context.heightAccessor().getMinBuildHeight() + 9; // Room for 4-block sub-floor vault above bedrock
        int anchorY = Math.max(minSafeY, seaLevel - 23);
        BlockPos surfaceCenter = lake.centerAt(seaLevel);
        BlockPos anchor = lake.centerAt(anchorY);
        Direction[] dirs = {Direction.SOUTH, Direction.WEST, Direction.NORTH, Direction.EAST};
        long h = WonderlandStructureHelper.hash2D(context.seed(), lake.centerChunk().x, lake.centerChunk().z, 0x53414E4354554D31L);
        Direction facing = dirs[(int) Math.floorMod(h, 4)];
        return Optional.of(new GenerationStub(surfaceCenter, pieces ->
                pieces.addPiece(new SanctumPiece(anchor, facing, seaLevel))));
    }

    public static final class SanctumPiece extends StructurePiece {
        private final BlockPos anchor;
        private final Direction facing;
        private final int seaLevel;

        public SanctumPiece(BlockPos anchor, Direction facing, int seaLevel) {
            super(PIECE_TYPE, 0, buildBounds(anchor, facing, seaLevel));
            this.anchor = anchor.immutable();
            this.facing = facing;
            this.seaLevel = seaLevel;
        }

        public SanctumPiece(StructurePieceSerializationContext context, CompoundTag tag) {
            super(PIECE_TYPE, tag);
            this.anchor = BlockPos.of(tag.getLong("Anchor"));
            Direction parsed = Direction.from2DDataValue(tag.getInt("Facing"));
            this.facing = parsed.getAxis().isHorizontal() ? parsed : Direction.SOUTH;
            this.seaLevel = tag.getInt("SeaLevel");
        }

        private static BoundingBox buildBounds(BlockPos anchor, Direction facing, int seaLevel) {
            int top = Math.max(15, (seaLevel - anchor.getY()) - 1);
            return WonderlandStructureHelper.rotatedBounds(anchor, facing, -13, -5, -13, 13, top, 13);
        }

        public BlockPos anchor() {
            return anchor;
        }

        @Override
        protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
            tag.putLong("Anchor", anchor.asLong());
            tag.putInt("Facing", facing.get2DDataValue());
            tag.putInt("SeaLevel", seaLevel);
        }

        @Override
        public void postProcess(WorldGenLevel level, StructureManager structures, ChunkGenerator generator,
                                RandomSource random, BoundingBox clip, ChunkPos chunk, BlockPos pivot) {
            long detSeed = WonderlandStructureHelper.hash2D(anchor.asLong(), facing.get2DDataValue(), seaLevel, 0x5741524431313553L);
            RandomSource det = RandomSource.create(detSeed);

            BlockState water = Blocks.WATER.defaultBlockState();
            BlockState air = Blocks.AIR.defaultBlockState();
            BlockState deepslateBricks = Blocks.DEEPSLATE_BRICKS.defaultBlockState();
            BlockState crackedDeepslate = Blocks.CRACKED_DEEPSLATE_BRICKS.defaultBlockState();
            BlockState polishedDeepslate = Blocks.POLISHED_DEEPSLATE.defaultBlockState();
            BlockState quartz = Blocks.QUARTZ_BRICKS.defaultBlockState();
            BlockState calcite = Blocks.CALCITE.defaultBlockState();
            BlockState blueGlass = Blocks.LIGHT_BLUE_STAINED_GLASS.defaultBlockState();
            BlockState blackstone = Blocks.BLACKSTONE.defaultBlockState();
            BlockState ironFence = WonderlandStructureHelper.wroughtIronFence(
                    WroughtIronFenceBlock.PostState.POST, false, false, false, false);

            // 1. Sub-floor Vault below the rotunda (y = -4..-1, x = -4..4, z = -4..4) — dry air-bell treasure vault!
            for (int x = -5; x <= 5; x++) {
                for (int z = -5; z <= 5; z++) {
                    for (int y = -4; y <= -1; y++) {
                        boolean wall = Math.abs(x) == 5 || Math.abs(z) == 5 || y == -4;
                        if (wall) {
                            set(level, clip, x, y, z, y == -4 ? quartz : deepslateBricks);
                        } else {
                            set(level, clip, x, y, z, air);
                        }
                    }
                }
            }

            // 2. Main Octagonal Rotunda Floor (y = 0) & Flooded Nave (y = 1..11, radius 10)
            for (int x = -11; x <= 11; x++) {
                for (int z = -11; z <= 11; z++) {
                    int ax = Math.abs(x);
                    int az = Math.abs(z);
                    int oct = ax + az;
                    if (ax > 11 || az > 11 || oct > 16) continue;

                    boolean outerRing = ax == 11 || az == 11 || oct == 16;
                    boolean wallRing = ax == 10 || az == 10 || oct == 15;
                    boolean innerFloor = ax <= 9 && az <= 9 && oct <= 14;

                    // Foundation skirt anchored down into chasm floor
                    if (outerRing || wallRing) {
                        WonderlandStructureHelper.fillDownward(level, clip, anchor, facing, x, -1, z, 6, blackstone);
                    }

                    // Floor tiling: sterile Ward-115 white quartz & dark deepslate checkerboard!
                    if (innerFloor) {
                        BlockState floor = ((x + z) & 1) == 0 ? quartz : polishedDeepslate;
                        if (ax <= 2 && az <= 2) floor = calcite;
                        set(level, clip, x, 0, z, floor);
                    } else {
                        set(level, clip, x, 0, z, polishedDeepslate);
                    }

                    // Clear nave water & build Gothic arched rotunda walls (y = 1..10)
                    for (int y = 1; y <= 11; y++) {
                        if (wallRing) {
                            boolean cardinalArch = (ax <= 2 || az <= 2) && y >= 1 && y <= 5;
                            boolean lancetWindow = (ax == 4 || az == 4 || ax == 6 || az == 6) && y >= 3 && y <= 7;
                            if (cardinalArch) {
                                set(level, clip, x, y, z, water);
                            } else if (lancetWindow) {
                                set(level, clip, x, y, z, blueGlass);
                            } else if (y == 11) {
                                set(level, clip, x, y, z, ((x + z) & 1) == 0 ? polishedDeepslate : deepslateBricks);
                            } else {
                                set(level, clip, x, y, z, det.nextInt(5) == 0 ? crackedDeepslate : deepslateBricks);
                            }
                        } else if (innerFloor) {
                            // Vaulted Gothic ceiling dome (y = 10..11) with open central oculus (r <= 3)
                            if (y == 11 && oct <= 13 && (ax > 3 || az > 3)) {
                                set(level, clip, x, y, z, deepslateBricks);
                            } else if (y == 10 && oct >= 11 && oct <= 14) {
                                set(level, clip, x, y, z, polishedDeepslate);
                            } else {
                                set(level, clip, x, y, z, water);
                            }
                        }
                    }
                }
            }

            // 3. Two Dry Pressurized Air-Bell Dome Side Chapels (West x = -8..-5 & East x = 5..8, y = 4..9, z = -2..2)
            for (int side : new int[]{-1, 1}) {
                int cx = side * 7;
                for (int dx = -2; dx <= 2; dx++) {
                    for (int dz = -2; dz <= 2; dz++) {
                        int wx = cx + dx;
                        boolean roof = (Math.abs(dx) == 2 || Math.abs(dz) == 2);
                        set(level, clip, wx, 9, dz, polishedDeepslate);
                        for (int y = 5; y <= 8; y++) {
                            if (roof) {
                                if (y >= 6 || Math.abs(dx) + Math.abs(dz) >= 3) {
                                    set(level, clip, wx, y, dz, deepslateBricks);
                                }
                            } else {
                                // Trapped breathable dry air bell!
                                set(level, clip, wx, y, dz, air);
                            }
                        }
                    }
                }
                set(level, clip, cx, 8, 0, WonderlandLakeContent.ABYSSAL_BELL_LANTERN.get().defaultBlockState()
                        .setValue(AbyssalBellLanternBlock.HANGING, true)
                        .setValue(AbyssalBellLanternBlock.WATERLOGGED, false));
            }

            // 4. Four Corner Tear Crystal Pylons & Hydrothermal Tear Vent Plumes (visible from the lake surface!)
            int[][] corners = {{-6, -6}, {6, -6}, {-6, 6}, {6, 6}};
            BlockState crystalUp = WonderlandLakeContent.TEAR_CRYSTAL_CLUSTER.get().defaultBlockState()
                    .setValue(TearCrystalClusterBlock.FACING, Direction.UP)
                    .setValue(TearCrystalClusterBlock.WATERLOGGED, true);
            BlockState wetChain = Blocks.CHAIN.defaultBlockState()
                    .setValue(ChainBlock.AXIS, Direction.Axis.Y)
                    .setValue(ChainBlock.WATERLOGGED, true);
            int beaconTopY = Math.max(13, (seaLevel - anchor.getY()) - 4);
            for (int[] c : corners) {
                set(level, clip, c[0], 1, c[1], polishedDeepslate);
                set(level, clip, c[0], 2, c[1], deepslateBricks);
                set(level, clip, c[0], 3, c[1], crystalUp);
                // Outer hydrothermal Tear Vent chimney sending bright bubbles straight up into the dark water!
                int vx = c[0] > 0 ? c[0] + 4 : c[0] - 4;
                int vz = c[1] > 0 ? c[1] + 4 : c[1] - 4;
                set(level, clip, vx, 0, vz, blackstone);
                set(level, clip, vx, 1, vz, WonderlandLakeContent.TEAR_VENT.get().defaultBlockState());
                // Chained Abyssal Bell Lantern rising halfway up the water column as a visual dive marker
                for (int y = 11; y < beaconTopY; y++) {
                    set(level, clip, c[0], y, c[1], wetChain);
                }
                set(level, clip, c[0], beaconTopY, c[1], WonderlandLakeContent.ABYSSAL_BELL_LANTERN.get().defaultBlockState()
                        .setValue(AbyssalBellLanternBlock.HANGING, false)
                        .setValue(AbyssalBellLanternBlock.WATERLOGGED, true));
            }

            // 5. Central Ward-115 Hydrotherapy Altar & Drain Grate Entrance into the Sub-Floor Vault
            set(level, clip, 0, 0, 0, WonderlandLakeContent.WARD_DRAIN_GRATE.get().defaultBlockState()
                    .setValue(WardDrainGrateBlock.OPEN, false)
                    .setValue(WardDrainGrateBlock.WATERLOGGED, true));
            for (Direction d : Direction.Plane.HORIZONTAL) {
                set(level, clip, d.getStepX() * 2, 1, d.getStepZ() * 2, ironFence);
            }
            // Secret 1x1 Mushroom-Shrunk drain tunnel on the South vault wall (z = 5, x = 0, y = -2)
            set(level, clip, 0, -2, 5, water);
            set(level, clip, 0, -2, 6, water);
            set(level, clip, 0, -1, 6, water);
            set(level, clip, 0, 0, 6, water);

            // 6. Sub-Floor Dry Vault Lighting, Three High-Tier Treasure Barrels & Ward-115 Plaques
            set(level, clip, 0, -1, -3, WonderlandLakeContent.ABYSSAL_BELL_LANTERN.get().defaultBlockState()
                    .setValue(AbyssalBellLanternBlock.HANGING, true)
                    .setValue(AbyssalBellLanternBlock.WATERLOGGED, false));
            set(level, clip, 0, -1, 3, WonderlandLakeContent.ABYSSAL_BELL_LANTERN.get().defaultBlockState()
                    .setValue(AbyssalBellLanternBlock.HANGING, true)
                    .setValue(AbyssalBellLanternBlock.WATERLOGGED, false));
            set(level, clip, -3, -3, -3, crystalUp.setValue(TearCrystalClusterBlock.WATERLOGGED, false));
            set(level, clip, 3, -3, -3, crystalUp.setValue(TearCrystalClusterBlock.WATERLOGGED, false));

            WonderlandStructureHelper.placeLootContainer(level, clip, anchor, facing,
                    0, -3, -3, Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING, Direction.SOUTH),
                    LOOT_TABLE, det.nextLong());
            WonderlandStructureHelper.placeLootContainer(level, clip, anchor, facing,
                    -3, -3, 0, Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING, Direction.EAST),
                    LOOT_TABLE, det.nextLong());
            WonderlandStructureHelper.placeLootContainer(level, clip, anchor, facing,
                    3, -3, 0, Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING, Direction.WEST),
                    LOOT_TABLE, det.nextLong());

            WonderlandStructureHelper.placeWaxedSign(level, clip, anchor, facing,
                    0, -2, -4, Blocks.DARK_OAK_WALL_SIGN.defaultBlockState().setValue(WallSignBlock.FACING, Direction.SOUTH),
                    DyeColor.LIGHT_BLUE, true,
                    Component.translatable("sign.twilight_wonderland.sunken_sanctum.1"),
                    Component.translatable("sign.twilight_wonderland.sunken_sanctum.2"),
                    Component.translatable("sign.twilight_wonderland.sunken_sanctum.3"),
                    Component.translatable("sign.twilight_wonderland.sunken_sanctum.4"));
        }

        private void set(WorldGenLevel level, BoundingBox clip, int x, int y, int z, BlockState state) {
            WonderlandStructureHelper.setBlock(level, clip, anchor, facing, x, y, z, state);
        }
    }
}
