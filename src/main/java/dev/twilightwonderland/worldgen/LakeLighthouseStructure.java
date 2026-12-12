package dev.twilightwonderland.worldgen;

import com.mojang.serialization.Codec;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.lake.AbyssalBellLanternBlock;
import dev.twilightwonderland.lake.TearCrystalClusterBlock;
import dev.twilightwonderland.lake.WardDrainGrateBlock;
import dev.twilightwonderland.lake.WonderlandLakeContent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.WallSignBlock;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.state.BlockState;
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
import twilightforest.init.TFBlocks;

import java.util.Locale;
import java.util.Optional;

/**
 * Template-backed Lake of Tears Lighthouse with three architectural styles chosen deterministically per lake:
 * dark-fairy-tale Gothic, refined Classic striped maritime, and overgrown Ruined.
 * Placed after TF's structure steps so their decoration seed indices stay unchanged.
 */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class LakeLighthouseStructure extends Structure {
    public static final ResourceLocation ID = new ResourceLocation(TwilightWonderland.MOD_ID, "lake_lighthouse");
    public static final ResourceKey<Structure> KEY = ResourceKey.create(Registries.STRUCTURE, ID);
    public static final ResourceLocation CRYPT_LOOT_TABLE = new ResourceLocation(TwilightWonderland.MOD_ID, "chests/lighthouse_sunken_crypt");
    private static final Codec<LakeLighthouseStructure> CODEC = simpleCodec(LakeLighthouseStructure::new);
    private static final StructureType<LakeLighthouseStructure> TYPE = () -> CODEC;
    private static final StructurePieceType PIECE_TYPE = LighthousePiece::new;

    public static final int TEMPLATE_CENTER = 17;
    public static final int ORIGIN_Y_OFFSET = -3;
    public static final BlockPos BEACON_CORE_OFFSET = new BlockPos(TEMPLATE_CENTER, 37, TEMPLATE_CENTER);
    public static final BlockPos SIGN_LEFT_OFFSET = new BlockPos(16, 6, 12);
    public static final BlockPos SIGN_RIGHT_OFFSET = new BlockPos(17, 6, 12);
    public static final BlockPos SOUTH_PIER_DECK_OFFSET = new BlockPos(TEMPLATE_CENTER, 3, 30);

    public enum Style {
        GOTHIC("gothic", "lake_lighthouse_gothic"),
        CLASSIC("classic", "lake_lighthouse_classic"),
        RUINED("ruined", "lake_lighthouse_ruined");

        private final String id;
        private final ResourceLocation templateId;

        Style(String id, String templatePath) {
            this.id = id;
            this.templateId = new ResourceLocation(TwilightWonderland.MOD_ID, templatePath);
        }

        public String id() {
            return id;
        }

        public ResourceLocation templateId() {
            return templateId;
        }

        public static Style byId(@Nullable String raw) {
            if (raw == null || raw.isEmpty()) return GOTHIC;
            String normalized = raw.toLowerCase(Locale.ROOT);
            for (Style style : values()) {
                if (style.id.equals(normalized)) return style;
            }
            return GOTHIC;
        }
    }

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
        Optional<LakeOfTearsRegion> lakeOpt = generator.lakeByCenterChunk(context.chunkPos());
        if (lakeOpt.isEmpty()) return Optional.empty();
        LakeOfTearsRegion lake = lakeOpt.get();
        if (!lake.hasLighthouse()) return Optional.empty();

        Style style = lake.lighthouseStyle() != null ? lake.lighthouseStyle() : Style.GOTHIC;
        Rotation rotation = lake.lighthouseRotation();
        BlockPos center = lake.centerAt(generator.getSeaLevel());
        BlockPos origin = center.offset(-TEMPLATE_CENTER, ORIGIN_Y_OFFSET, -TEMPLATE_CENTER);
        Optional<StructureTemplate> templateOpt = context.structureTemplateManager().get(style.templateId())
                .or(() -> context.structureTemplateManager().get(ID));
        return templateOpt.filter(template -> {
            Vec3i size = template.getSize();
            return size.getX() > TEMPLATE_CENTER && size.getZ() > TEMPLATE_CENTER && size.getY() > 0
                    && origin.getY() >= context.heightAccessor().getMinBuildHeight()
                    && origin.getY() + size.getY() <= context.heightAccessor().getMaxBuildHeight();
        }).map(template -> new GenerationStub(center, pieces ->
                pieces.addPiece(new LighthousePiece(template, style, rotation, origin,
                        context.heightAccessor().getMinBuildHeight()))));
    }

    public static BlockPos transformOffset(BlockPos origin, Rotation rotation, BlockPos localOffset) {
        BlockPos pivot = new BlockPos(TEMPLATE_CENTER, 0, TEMPLATE_CENTER);
        BlockPos rotated = StructureTemplate.transform(localOffset, Mirror.NONE, rotation, pivot);
        return origin.offset(rotated);
    }

    public static final class LighthousePiece extends StructurePiece {
        private final BlockPos origin;
        private final Style style;
        private final Rotation rotation;
        @Nullable
        private final StructureTemplate template;

        LighthousePiece(StructureTemplate template, Style style, Rotation rotation, BlockPos origin, int minY) {
            super(PIECE_TYPE, 0, bounds(template.getSize(), origin, minY));
            this.origin = origin.immutable();
            this.style = style;
            this.rotation = rotation;
            this.template = template;
        }

        LighthousePiece(StructurePieceSerializationContext context, CompoundTag tag) {
            super(PIECE_TYPE, tag);
            origin = BlockPos.of(tag.getLong("TemplateOrigin"));
            style = tag.contains("Style") ? Style.byId(tag.getString("Style")) : Style.GOTHIC;
            rotation = parseRotation(tag.getString("Rotation"));
            ResourceLocation templateId = tag.contains("Style") ? style.templateId() : ID;
            template = context.structureTemplateManager().get(templateId)
                    .or(() -> context.structureTemplateManager().get(ID))
                    .orElse(null);
        }

        private static Rotation parseRotation(@Nullable String raw) {
            if (raw == null || raw.isEmpty()) return Rotation.NONE;
            try {
                return Rotation.valueOf(raw);
            } catch (IllegalArgumentException ignored) {
                return Rotation.NONE;
            }
        }

        private static BoundingBox bounds(Vec3i size, BlockPos origin, int minY) {
            return new BoundingBox(origin.getX(), minY, origin.getZ(), origin.getX() + size.getX() - 1,
                    origin.getY() + size.getY() - 1, origin.getZ() + size.getZ() - 1);
        }

        public BlockPos origin() {
            return origin;
        }

        public Style style() {
            return style;
        }

        public Rotation rotation() {
            return rotation;
        }

        public BlockPos worldPos(BlockPos templateOffset) {
            return transformOffset(origin, rotation, templateOffset);
        }

        @Override
        protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
            tag.putLong("TemplateOrigin", origin.asLong());
            tag.putString("Style", style.id());
            tag.putString("Rotation", rotation.name());
        }

        @Override
        public void postProcess(WorldGenLevel level, StructureManager structures, ChunkGenerator generator,
                                RandomSource random, BoundingBox clip, ChunkPos chunk, BlockPos pivot) {
            if (template == null) return;
            placeFoundation(level, clip);
            carveSubmergedCrypt(level, clip);
            // Use per-chunk settings; the same start can be read by several decoration tasks.
            var settings = new StructurePlaceSettings()
                    .setBoundingBox(clip)
                    .setRotation(rotation)
                    .setRotationPivot(new BlockPos(TEMPLATE_CENTER, 0, TEMPLATE_CENTER))
                    .setIgnoreEntities(true)
                    .addProcessor(BlockIgnoreProcessor.STRUCTURE_AND_AIR);
            template.placeInWorld(level, origin, pivot, settings, random, Block.UPDATE_CLIENTS);
        }

        private void placeFoundation(WorldGenLevel level, BoundingBox clip) {
            int centerX = origin.getX() + TEMPLATE_CENTER;
            int centerZ = origin.getZ() + TEMPLATE_CENTER;
            var pos = new BlockPos.MutableBlockPos();
            int bottom = Math.max(boundingBox.minY(), clip.minY());
            int minX = Math.max(boundingBox.minX(), clip.minX());
            int maxX = Math.min(boundingBox.maxX(), clip.maxX());
            int minZ = Math.max(boundingBox.minZ(), clip.minZ());
            int maxZ = Math.min(boundingBox.maxZ(), clip.maxZ());
            Block logBlock = style == Style.CLASSIC ? Blocks.SPRUCE_LOG : TFBlocks.DARK_LOG.get();

            for (int x = minX; x <= maxX; x++) {
                for (int z = minZ; z <= maxZ; z++) {
                    // Map world (x, z) back to canonical unrotated template coordinates around (TEMPLATE_CENTER, TEMPLATE_CENTER).
                    int relX = x - centerX;
                    int relZ = z - centerZ;
                    int localX = unrotateX(relX, relZ, rotation) + TEMPLATE_CENTER;
                    int localZ = unrotateZ(relX, relZ, rotation) + TEMPLATE_CENTER;
                    int ldx = localX - TEMPLATE_CENTER;
                    int ldz = localZ - TEMPLATE_CENTER;
                    int adx = Math.abs(ldx);
                    int adz = Math.abs(ldz);

                    boolean timberPiling = isPierPiling(localX, localZ);
                    boolean eastAnnex = ldx >= 5 && ldx <= 12 && adz <= 5;
                    boolean northStoneSpur = style == Style.GOTHIC && adx <= 2 && (localZ == 4 || localZ == 7);

                    for (int y = Math.min(origin.getY() - 1, clip.maxY()); y >= bottom; y--) {
                        int depth = origin.getY() - y;
                        boolean inReef = inReefFootprint(ldx, ldz, depth)
                                || (eastAnnex && depth <= 10 && ldx <= 12 - Math.max(0, (depth - 3) / 3) && adz <= 5 - Math.max(0, (depth - 4) / 3))
                                || northStoneSpur;
                        if (!timberPiling && !inReef) break;
                        pos.set(x, y, z);
                        if (level.getBlockState(pos).isFaceSturdy(level, pos, Direction.UP)
                                && level.getFluidState(pos).isEmpty()) {
                            break;
                        }
                        Block material;
                        if (timberPiling) {
                            material = logBlock;
                        } else if (style == Style.RUINED && Math.floorMod(Mth.getSeed(pos), 5) == 0) {
                            material = Blocks.MOSSY_COBBLESTONE;
                        } else {
                            material = Math.floorMod(Mth.getSeed(pos), 4) == 0 ? Blocks.TUFF : Blocks.COBBLED_DEEPSLATE;
                        }
                        level.setBlock(pos, material.defaultBlockState(), Block.UPDATE_CLIENTS);
                    }
                }
            }
        }

        private static boolean inReefFootprint(int ldx, int ldz, int depth) {
            int radius = depth <= 2 ? 11 : depth <= 5 ? 10 : depth <= 16 ? 9 : 8;
            int adx = Math.abs(ldx);
            int adz = Math.abs(ldz);
            return adx <= radius && adz <= radius && adx + adz <= radius + (2 * radius) / 3;
        }

        /**
         * Hollows the lighthouse's deep underwater reef spire (below depth 1, preserving the masonry
         * cap at originY - 1 = center.below(4)) into a two-story Submerged Crypt & Air-Bell Gallery
         * with four underwater arched entrances, a pry-open Ward-115 Drain Grate, a bubbling Tear Vent
         * lift, a 1x1 Mushroom-Shrunk secret alcove, and high-tier sunken crypt treasure barrels.
         */
        private void carveSubmergedCrypt(WorldGenLevel level, BoundingBox clip) {
            int centerX = origin.getX() + TEMPLATE_CENTER;
            int centerZ = origin.getZ() + TEMPLATE_CENTER;
            int minSafeY = Math.max(boundingBox.minY() + 5, level.getMinBuildHeight() + 6);
            int cryptBottomY = origin.getY() - 16;
            if (cryptBottomY < minSafeY) return;

            BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
            int minX = Math.max(boundingBox.minX(), clip.minX());
            int maxX = Math.min(boundingBox.maxX(), clip.maxX());
            int minZ = Math.max(boundingBox.minZ(), clip.minZ());
            int maxZ = Math.min(boundingBox.maxZ(), clip.maxZ());
            long detSeed = WonderlandStructureHelper.hash2D(origin.asLong(), style.ordinal(), rotation.ordinal(), 0x4352595054313135L);

            BlockState water = Blocks.WATER.defaultBlockState();
            BlockState air = Blocks.AIR.defaultBlockState();
            BlockState quartz = Blocks.QUARTZ_BRICKS.defaultBlockState();
            BlockState polishedDeepslate = Blocks.POLISHED_DEEPSLATE.defaultBlockState();
            BlockState deepslateBricks = Blocks.DEEPSLATE_BRICKS.defaultBlockState();
            BlockState crystalUp = WonderlandLakeContent.TEAR_CRYSTAL_CLUSTER.get().defaultBlockState()
                    .setValue(TearCrystalClusterBlock.FACING, Direction.UP)
                    .setValue(TearCrystalClusterBlock.WATERLOGGED, true);
            BlockState hangingLanternWet = WonderlandLakeContent.ABYSSAL_BELL_LANTERN.get().defaultBlockState()
                    .setValue(AbyssalBellLanternBlock.HANGING, true)
                    .setValue(AbyssalBellLanternBlock.WATERLOGGED, true);
            BlockState hangingLanternDry = WonderlandLakeContent.ABYSSAL_BELL_LANTERN.get().defaultBlockState()
                    .setValue(AbyssalBellLanternBlock.HANGING, true)
                    .setValue(AbyssalBellLanternBlock.WATERLOGGED, false);

            for (int x = minX; x <= maxX; x++) {
                for (int z = minZ; z <= maxZ; z++) {
                    int relX = x - centerX;
                    int relZ = z - centerZ;
                    int ldx = unrotateX(relX, relZ, rotation);
                    int ldz = unrotateZ(relX, relZ, rotation);
                    int adx = Math.abs(ldx);
                    int adz = Math.abs(ldz);
                    int oct = adx + adz;
                    if (adx > 10 || adz > 10) continue;

                    for (int depth = 2; depth <= 16; depth++) {
                        int y = origin.getY() - depth;
                        if (y < clip.minY() || y > clip.maxY() || level.isOutsideBuildHeight(y)) continue;
                        pos.set(x, y, z);

                        // 1. Dry Air-Bell Dome ceiling pocket (depth 2..3, inner radius <= 3)
                        if ((depth == 2 || depth == 3) && adx <= 3 && adz <= 3 && oct <= 5) {
                            level.setBlock(pos, air, Block.UPDATE_CLIENTS);
                            if (depth == 2 && ldx == 0 && ldz == 0) {
                                level.setBlock(pos, hangingLanternDry, Block.UPDATE_CLIENTS);
                            }
                            continue;
                        }

                        // 2. Upper Flooded Gallery (depth 4..9, inner radius <= 5, oct <= 8)
                        if (depth >= 4 && depth <= 9 && adx <= 5 && adz <= 5 && oct <= 8) {
                            level.setBlock(pos, water, Block.UPDATE_CLIENTS);
                            if (depth == 4 && adx == 3 && adz == 3) {
                                level.setBlock(pos, hangingLanternWet, Block.UPDATE_CLIENTS);
                            }
                            continue;
                        }

                        // 3. Four Glowing Underwater Arched Entrances (depth 6..9, N/S/E/W through outer reef)
                        boolean cardinalArch = depth >= 6 && depth <= 9
                                && ((adx <= 1 && adz >= 6 && adz <= 10) || (adz <= 1 && adx >= 6 && adx <= 10));
                        if (cardinalArch) {
                            // Taper top corners of arch at depth 6
                            if (depth == 6 && (adx == 1 || adz == 1) && (adx <= 1 && adz <= 1 ? false : true)) {
                                if ((adx == 1 && adz >= 6) || (adz == 1 && adx >= 6)) {
                                    level.setBlock(pos, deepslateBricks, Block.UPDATE_CLIENTS);
                                    continue;
                                }
                            }
                            level.setBlock(pos, water, Block.UPDATE_CLIENTS);
                            if (depth == 6 && ((ldx == 0 && adz == 8) || (ldz == 0 && adx == 8))) {
                                level.setBlock(pos, hangingLanternWet, Block.UPDATE_CLIENTS);
                            }
                            continue;
                        }

                        // 4. Mid-level Ward-115 Checkered Dividing Floor (depth == 10) + Central Drain Grate
                        if (depth == 10 && adx <= 5 && adz <= 5 && oct <= 8) {
                            if (ldx == 0 && ldz == 0) {
                                level.setBlock(pos, WonderlandLakeContent.WARD_DRAIN_GRATE.get().defaultBlockState()
                                        .setValue(WardDrainGrateBlock.OPEN, false)
                                        .setValue(WardDrainGrateBlock.WATERLOGGED, true), Block.UPDATE_CLIENTS);
                            } else {
                                BlockState tile = ((ldx + ldz) & 1) == 0 ? quartz : polishedDeepslate;
                                level.setBlock(pos, tile, Block.UPDATE_CLIENTS);
                            }
                            continue;
                        }

                        // 5. Lower Abyssal Treasure Vault (depth 11..15, inner radius <= 5, oct <= 8)
                        if (depth >= 11 && depth <= 15 && adx <= 5 && adz <= 5 && oct <= 8) {
                            level.setBlock(pos, water, Block.UPDATE_CLIENTS);
                            if (depth == 15 && adx == 4 && adz == 4) {
                                level.setBlock(pos, crystalUp, Block.UPDATE_CLIENTS);
                            }
                            if (depth == 11 && adx == 3 && adz == 3) {
                                level.setBlock(pos, hangingLanternWet, Block.UPDATE_CLIENTS);
                            }
                            continue;
                        }

                        // 6. Secret 1x1 Mushroom-Shrunk East Crawl Alcove (ldx = 6..8, ldz = 0, depth = 14..15)
                        if (depth == 14 && ldz == 0 && ldx >= 6 && ldx <= 7) {
                            level.setBlock(pos, water, Block.UPDATE_CLIENTS);
                            continue;
                        }
                        if (depth == 14 && ldz == 0 && ldx == 8) {
                            level.setBlock(pos, Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING, Direction.WEST).rotate(rotation), Block.UPDATE_CLIENTS);
                            if (level.getBlockEntity(pos) instanceof RandomizableContainerBlockEntity barrel) {
                                barrel.setLootTable(SunkenLakePoiStructure.LOOT_WARD, detSeed ^ 0x534852494E4BL);
                            }
                            continue;
                        }

                        // 7. Vault Floor (depth == 16) + Central Hydrothermal Tear Vent Plume
                        if (depth == 16 && adx <= 6 && adz <= 6 && oct <= 9) {
                            if (ldx == 0 && ldz == 0) {
                                level.setBlock(pos, WonderlandLakeContent.TEAR_VENT.get().defaultBlockState(), Block.UPDATE_CLIENTS);
                            } else {
                                level.setBlock(pos, ((ldx + ldz) & 1) == 0 ? polishedDeepslate : deepslateBricks, Block.UPDATE_CLIENTS);
                            }
                        }
                    }

                    // Place Lower Vault Treasure Barrels (North & South alcoves at depth 15) & Lore Plaque (Upper Gallery depth 8)
                    if (ldx == 0 && (ldz == -4 || ldz == 4)) {
                        int y = origin.getY() - 15;
                        if (y >= clip.minY() && y <= clip.maxY() && !level.isOutsideBuildHeight(y)) {
                            pos.set(x, y, z);
                            Direction dir = ldz < 0 ? Direction.SOUTH : Direction.NORTH;
                            level.setBlock(pos, Blocks.BARREL.defaultBlockState()
                                    .setValue(BarrelBlock.FACING, dir).rotate(rotation), Block.UPDATE_CLIENTS);
                            if (level.getBlockEntity(pos) instanceof RandomizableContainerBlockEntity barrel) {
                                barrel.setLootTable(CRYPT_LOOT_TABLE, detSeed ^ (ldz < 0 ? 17L : 31L));
                            }
                        }
                    }
                    if (ldx == -5 && ldz == 0) {
                        int y = origin.getY() - 8;
                        if (y >= clip.minY() && y <= clip.maxY() && !level.isOutsideBuildHeight(y)) {
                            pos.set(x, y, z);
                            BlockState signState = Blocks.DARK_OAK_WALL_SIGN.defaultBlockState()
                                    .setValue(WallSignBlock.FACING, Direction.EAST)
                                    .setValue(WallSignBlock.WATERLOGGED, true)
                                    .rotate(rotation);
                            level.setBlock(pos, signState, Block.UPDATE_CLIENTS);
                            if (level.getBlockEntity(pos) instanceof SignBlockEntity sign) {
                                SignText front = sign.getFrontText().setColor(DyeColor.LIGHT_BLUE).setHasGlowingText(true)
                                        .setMessage(0, Component.translatable("sign.twilight_wonderland.lighthouse_crypt.1"))
                                        .setMessage(1, Component.translatable("sign.twilight_wonderland.lighthouse_crypt.2"))
                                        .setMessage(2, Component.translatable("sign.twilight_wonderland.lighthouse_crypt.3"))
                                        .setMessage(3, Component.translatable("sign.twilight_wonderland.lighthouse_crypt.4"));
                                if (sign.getLevel() != null) {
                                    sign.setText(front, true);
                                    sign.setWaxed(true);
                                } else {
                                    CompoundTag tag = sign.saveWithoutMetadata();
                                    SignText.DIRECT_CODEC.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, front)
                                            .result()
                                            .ifPresent(encoded -> tag.put("front_text", encoded));
                                    tag.putBoolean("is_waxed", true);
                                    sign.load(tag);
                                }
                            }
                        }
                    }
                }
            }
        }

        private boolean isPierPiling(int lx, int lz) {
            // South grand harbor pier pilings (all styles)
            if ((lx == 14 || lx == 20) && (lz == 26 || lz == 29 || lz == 32)) return true;
            if ((lx == 15 || lx == 19) && lz == 33) return true;
            // North pier pilings (classic & ruined)
            if (style == Style.CLASSIC && (lx == 15 || lx == 19) && (lz == 3 || lz == 5 || lz == 8)) return true;
            if (style == Style.RUINED && ((lx == 15 && (lz == 3 || lz == 6 || lz == 8))
                    || (lx == 19 && (lz == 2 || lz == 6 || lz == 8)))) return true;
            return false;
        }

        private static int unrotateX(int dx, int dz, Rotation rotation) {
            return switch (rotation) {
                case NONE -> dx;
                case CLOCKWISE_90 -> dz;
                case CLOCKWISE_180 -> -dx;
                case COUNTERCLOCKWISE_90 -> -dz;
            };
        }

        private static int unrotateZ(int dx, int dz, Rotation rotation) {
            return switch (rotation) {
                case NONE -> dz;
                case CLOCKWISE_90 -> -dx;
                case CLOCKWISE_180 -> -dz;
                case COUNTERCLOCKWISE_90 -> dx;
            };
        }
    }
}
