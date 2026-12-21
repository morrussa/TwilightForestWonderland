package dev.twilightwonderland.morrow;

import com.mojang.serialization.Codec;
import dev.twilightwonderland.TwilightWonderland;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.*;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.RegisterEvent;
import twilightforest.init.TFBlocks;

import java.util.Optional;

import static dev.twilightwonderland.morrow.MorrowLandmarks.*;

/** A low, two-fronted waiting hall. The two departures on either side of midnight never change. */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class LostTimeOffice extends Structure {
    static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath(TwilightWonderland.MOD_ID, "lost_time_office");
    private static final Codec<LostTimeOffice> CODEC = simpleCodec(LostTimeOffice::new);
    private static final StructureType<LostTimeOffice> TYPE = () -> CODEC;
    private static final StructurePieceType PIECE = OfficePiece::new;

    private LostTimeOffice(StructureSettings settings) { super(settings); }

    @SubscribeEvent public static void register(RegisterEvent event) {
        event.register(Registries.STRUCTURE_TYPE, ID, () -> TYPE);
        event.register(Registries.STRUCTURE_PIECE, ID, () -> PIECE);
    }

    @Override public StructureType<?> type() { return TYPE; }

    @Override protected Optional<GenerationStub> findGenerationPoint(GenerationContext context) {
        if (!(context.chunkGenerator() instanceof MorrowGenerator)) return Optional.empty();
        long seed = MorrowGenerator.seed(context.randomState());
        int x = context.chunkPos().getMiddleBlockX(), z = context.chunkPos().getMiddleBlockZ();
        if (Math.max(Math.abs(x), Math.abs(z)) < 520) return Optional.empty();
        for (int dx = -24; dx <= 24; dx += 4) for (int dz = -24; dz <= 24; dz += 4) {
            var g = MorrowFrontier.ground(seed, x + dx, z + dz);
            if (!g.column().empty() || g.span().present()) return Optional.empty();
        }
        BlockPos anchor = new BlockPos(x, Archipelago.STREET, z);
        return Optional.of(new GenerationStub(anchor, pieces -> pieces.addPiece(new OfficePiece(anchor))));
    }

    private static final class OfficePiece extends StructurePiece {
        private final BlockPos anchor;

        OfficePiece(BlockPos at) {
            super(PIECE, 0, BoundingBox.fromCorners(at.offset(-21, -35, -19), at.offset(21, 15, 19)));
            anchor = at;
        }

        OfficePiece(StructurePieceSerializationContext context, CompoundTag tag) {
            super(PIECE, tag);
            anchor = BlockPos.of(tag.getLong("Anchor"));
        }

        @Override protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {
            tag.putLong("Anchor", anchor.asLong());
        }

        @Override public void postProcess(WorldGenLevel level, StructureManager structures, ChunkGenerator generator,
                                          RandomSource random, BoundingBox clip, ChunkPos pos, BlockPos pivot) {
            Plot p = new Plot((at, state) -> {
                if (clip.isInside(at)) level.setBlock(at, state, 2);
            }, anchor.getX(), anchor.getY(), anchor.getZ(), Rotation.NONE);
            platform(p, anchor.asLong());
            canopy(p);
            annex(p.at(-12, 0, 0, Rotation.COUNTERCLOCKWISE_90), true);
            annex(p.at(12, 0, 0, Rotation.CLOCKWISE_90), false);
            frontage(p, true);
            frontage(p.at(0, 0, 0, Rotation.CLOCKWISE_180), false);
            waitingRoom(p);
        }
    }

    private static void platform(Plot p, long salt) {
        // Two cut-off platforms project beyond the island. Nothing comes to collect the passengers.
        for (int x = -20; x <= 20; x++) {
            int edge = 12 - Math.max(0, Math.abs(x) - 17);
            for (int z = -edge; z <= edge; z++) {
                int d = Math.min(20 - Math.abs(x), edge - Math.abs(z));
                int chip = (int)(Archipelago.mix(salt, x, z) & 3);
                p.column(x, -3 - d - chip, -3, z, Blocks.CALCITE);
                p.set(x, -2, z, TFBlocks.WORN_CASTLE_BRICK.get());
                p.set(x, -1, z, d == 0 ? BLUE : d == 1 ? STONE : IVORY);
            }
        }
        // A row of stopped counterweights hangs below the passenger concourse.
        for (int x = -15; x <= 15; x += 5) {
            int low = -27 - (int)(Archipelago.mix(salt, x, 23) & 7);
            p.column(x, low + 5, -9, 0, Blocks.CHAIN);
            p.column(x, low, low + 4, 0, BLUE);
            p.set(x, low + 1, 0, BRASS);
        }
    }

    private static void canopy(Plot p) {
        // One long flat cornice, with a ribbed glass roof lighting the central aisle.
        p.box(-20, 6, -10, 20, 6, 10, IVORY);
        p.box(-19, 7, -9, 19, 7, 9, JADE);
        for (int x = -10; x <= 10; x++) {
            int top = 13 - Math.max(0, Math.abs(x) - 7);
            p.box(x, 6, -6, x, 7, 6, Blocks.AIR);
            for (int z = -6; z <= 6; z++) {
                boolean rib = z % 3 == 0;
                if (Math.abs(x) == 10) p.column(x, 6, top - 1, z, rib ? FLUTE : DAWN);
                p.column(x, top, Math.abs(x) > 7 ? top + 1 : top, z, rib ? JADE : DAWN);
            }
        }
        for (int side : new int[]{-1, 1}) {
            p.box(21 * side, 6, -10, 21 * side, 6, 10, JADE_CAP);
            for (int z = -5; z <= 5; z += 5) p.column(19 * side, 0, 5, z, FLUTE);
        }
    }

    private static void frontage(Plot p, boolean before) {
        p.box(-3, -3, 11, 3, -2, 19, STONE);
        p.box(-3, -1, 10, 3, -1, 19, BLUE);
        p.box(-2, -1, 6, 2, -1, 19, IVORY);
        for (int z = 10; z <= 19; z += 3)
            p.set(0, -1, z, before ? TFBlocks.YELLOW_CASTLE_RUNE_BRICK.get() : TFBlocks.BLUE_CASTLE_RUNE_BRICK.get());
        p.box(-20, 6, 11, 20, 6, 11, JADE_CAP);
        p.box(-19, 5, 10, 19, 5, 10, BLUE);
        for (int side : new int[]{-1, 1}) {
            p.lamp(3 * side, 16);
            for (int x = 3; x <= 19; x += 4) {
                int post = side * x;
                p.column(post, 0, 4, 10, FLUTE);
                p.set(post, 0, 10, BLUE);
                p.set(post, 4, 10, BRASS);
                p.set(post, 5, 10, LIGHT);
                if (x > 15) continue;
                p.column(post, 0, 5, 7, TFBlocks.BOLD_CASTLE_BRICK_PILLAR.get());
                for (int i = 1; i <= 3; i++) {
                    int a = post + side * i;
                    p.set(a, 0, 7, STONE);
                    p.column(a, 1, 4, 7, DAWN);
                    p.set(a, 5, 7, STONE);
                    p.set(a, 0, 8, JADE_CAP);
                }
                p.set(post + 2 * side, 5, 9, LIGHT);
            }
            p.column(19 * side, 0, 5, 7, STONE);
        }
        p.box(-2, 5, 7, 2, 5, 7, BRASS);
        p.set(0, 5, 7, SEAL);
        board(p, before);
    }

    // Each row of a split-flap numeral occupies three bits, read from top to bottom.
    private static final int ZERO = 0b111_101_101_101_111, ONE = 0b010_110_010_010_111,
            TWO = 0b111_001_111_100_111, THREE = 0b111_001_111_001_111,
            FIVE = 0b111_100_111_001_111, NINE = 0b111_101_111_001_111;

    private static void board(Plot p, boolean before) {
        p.box(-11, 7, 7, 11, 13, 7, INK);
        p.box(-11, 14, 6, 11, 14, 8, IVORY);
        p.box(-11, 15, 6, 11, 15, 8, JADE_CAP);
        for (int side : new int[]{-1, 1}) {
            p.column(side * 11, 7, 13, 7, FLUTE);
            p.column(side * 5, 8, 12, 7, BLUE);
            p.set(0, 10 + side, 7, LIGHT);
        }
        int[] time = before ? new int[]{TWO, THREE, FIVE, NINE} : new int[]{ZERO, ZERO, ZERO, ONE};
        for (int i = 0; i < time.length; i++) {
            int left = i * 5 - 9 + (i >= 2 ? 1 : 0);
            for (int bit = 0; bit < 15; bit++) {
                if ((time[i] & (1 << (14 - bit))) != 0)
                    p.set(left + bit % 3, 12 - bit / 3, 7, Blocks.OCHRE_FROGLIGHT);
            }
        }
        // Shield the mirrored digits from the hall. One of the sixteen pigeonholes bears
        // the interrupted crest from the court; the other entrance has only shuttered panels.
        p.box(-10, 7, 6, 10, 13, 6, IVORY);
        p.box(-8, 8, 6, 8, 12, 6, WOOD);
        for (int x = -7; x <= 7; x += 2) {
            for (int h : new int[]{9, 11}) {
                if (before) p.set(x, h, 6, BLUE);
                else {
                    p.set(x, h, 6, facing(Blocks.CHISELED_BOOKSHELF, Direction.NORTH));
                    p.set(x, h - 1, 6, x == 1 && h == 9 ? SEAL : MARK);
                }
            }
        }
        for (int x : new int[]{-9, 9}) p.column(x, 8, 12, 6, LIGHT);
    }

    private static void waitingRoom(Plot p) {
        p.box(-7, -1, -6, 7, -1, 6, WOOD);
        p.box(-1, -1, -6, 1, -1, 6, IVORY);
        p.box(-4, 0, -2, 4, 0, -2, WOOD);
        for (int side : new int[]{-1, 1}) {
            p.set(side * 2, 1, -2, facing(Blocks.LECTERN, Direction.NORTH));
            p.set(side * 2, 0, -4, facing(Blocks.SPRUCE_STAIRS, Direction.NORTH));
            p.pendant(side * 4, 12, 5, 0);
            for (int z : new int[]{1, 4}) {
                for (int x = 3; x <= 5; x++) p.set(side * x, 0, z, facing(Blocks.DARK_OAK_STAIRS, Direction.SOUTH));
            }
        }
        p.set(0, 1, -2, Blocks.LANTERN);
    }

    private static void annex(Plot p, boolean archive) {
        p.box(-6, -1, -4, 6, -1, 4, WOOD);
        for (int x = -6; x <= 6; x++) {
            p.column(x, 0, 6, -4, STONE);
            if (Math.abs(x) >= 2) {
                p.column(x, 0, 6, 4, IVORY);
                if (Math.abs(x) == 4) p.column(x, 2, 4, 4, DAWN);
            } else p.column(x, 4, 6, 4, STONE);
        }
        for (int z = -4; z <= 4; z++) {
            for (int side : new int[]{-6, 6}) p.column(side, 0, 6, z, Math.abs(z) == 1 ? DAWN : STONE);
        }
        p.box(-6, 6, -4, 6, 6, 4, IVORY);
        p.pendant(0, 5, 4, 0);
        if (archive) {
            for (int i = -4; i <= 4; i += 4) {
                p.box(i - 1, 0, -3, i + 1, 4, -3, Blocks.BOOKSHELF);
                p.set(i, 2, -3, facing(Blocks.CHISELED_BOOKSHELF, Direction.SOUTH));
            }
            p.box(-4, 0, 0, -2, 0, 1, WOOD);
            p.set(-3, 1, 0, Blocks.FLOWER_POT);
            p.set(3, 0, 0, Blocks.CARTOGRAPHY_TABLE);
        } else {
            for (int i : new int[]{-4, 4}) {
                var bed = facing(Blocks.WHITE_BED, Direction.NORTH);
                p.set(i, 0, -3, bed.setValue(BedBlock.PART, BedPart.HEAD));
                p.set(i, 0, -2, bed.setValue(BedBlock.PART, BedPart.FOOT));
                p.set(i / 2, 3, -3, facing(Blocks.TRIPWIRE_HOOK, Direction.SOUTH));
            }
            p.set(-2, 1, -4, GREEN);
            p.set(-2, 2, -4, Blocks.WAXED_OXIDIZED_CUT_COPPER);
            p.set(2, 1, -4, SEAL);
            p.set(0, 0, -3, WOOD);
            p.set(0, 1, -3, Blocks.FLOWER_POT);
            p.set(1, 0, -3, WOOD);
            p.set(1, 1, -3, Blocks.LANTERN);
        }
    }
}
