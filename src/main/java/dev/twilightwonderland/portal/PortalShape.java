package dev.twilightwonderland.portal;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import twilightforest.TFConfig;
import twilightforest.block.TFPortalBlock;
import twilightforest.data.tags.BlockTagGenerator;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Optional;
import java.util.Set;

public final class PortalShape {
    public static final int WIDTH = 2;
    public static final int MIN_SIZE = 4;

    private final BlockPos origin;
    private final Set<BlockPos> cells;
    private final AABB interiorBounds;
    private final Vec3 particleCenter;
    private final double particleSpreadX;
    private final double particleSpreadZ;

    public PortalShape(BlockPos origin) {
        this(squareCells(origin, WIDTH));
    }

    public PortalShape(Set<BlockPos> cells) {
        if (cells.isEmpty()) throw new IllegalArgumentException("Portal shape must contain at least one cell");
        Set<BlockPos> copy = new LinkedHashSet<>(cells.size());
        int minX = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        int minZ = Integer.MAX_VALUE;
        int maxZ = Integer.MIN_VALUE;
        int y = 0;
        boolean first = true;
        for (BlockPos pos : cells) {
            BlockPos immutable = pos.immutable();
            copy.add(immutable);
            if (first) {
                y = immutable.getY();
                first = false;
            }
            if (immutable.getX() < minX) minX = immutable.getX();
            if (immutable.getX() > maxX) maxX = immutable.getX();
            if (immutable.getZ() < minZ) minZ = immutable.getZ();
            if (immutable.getZ() > maxZ) maxZ = immutable.getZ();
        }
        this.cells = Set.copyOf(copy);
        this.origin = new BlockPos(minX, y, minZ);
        this.interiorBounds = new AABB(minX, y, minZ, maxX + 1, y + 1, maxZ + 1);
        this.particleCenter = new Vec3((minX + maxX + 1) * 0.5, y + 0.9, (minZ + maxZ + 1) * 0.5);
        this.particleSpreadX = Math.max(0.5, (maxX - minX + 1) * 0.375);
        this.particleSpreadZ = Math.max(0.5, (maxZ - minZ + 1) * 0.375);
    }

    public static Optional<PortalShape> find(Level level, BlockPos touched) {
        return find(level, touched, TFConfig.COMMON_CONFIG.maxPortalSize.get());
    }

    static Optional<PortalShape> find(Level level, BlockPos touched, int maxSize) {
        if (maxSize < MIN_SIZE || !isInBounds(level, touched)) return Optional.empty();
        BlockState poolState = level.getBlockState(touched);
        if (!isPoolFluid(poolState) || !hasSturdyFloor(level, touched)) return Optional.empty();

        Set<BlockPos> foundCells = new LinkedHashSet<>();
        Set<BlockPos> checkedEdges = new HashSet<>();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        BlockPos start = touched.immutable();
        foundCells.add(start);
        queue.add(start);

        while (!queue.isEmpty()) {
            BlockPos current = queue.poll();
            for (Direction direction : Direction.Plane.HORIZONTAL) {
                BlockPos next = current.relative(direction);
                if (foundCells.contains(next) || checkedEdges.contains(next)) continue;
                if (!isInBounds(level, next)) return Optional.empty();

                BlockState state = level.getBlockState(next);
                if (state == poolState && hasSturdyFloor(level, next)) {
                    if (foundCells.size() >= maxSize) return Optional.empty();
                    BlockPos immutable = next.immutable();
                    foundCells.add(immutable);
                    queue.add(immutable);
                } else if (state.is(BlockTagGenerator.PORTAL_EDGE)
                        && level.getBlockState(next.above()).is(BlockTagGenerator.PORTAL_DECO)) {
                    checkedEdges.add(next.immutable());
                } else {
                    return Optional.empty();
                }
            }
        }

        if (foundCells.size() < MIN_SIZE) return Optional.empty();
        return Optional.of(new PortalShape(foundCells));
    }

    public BlockPos origin() {
        return origin;
    }

    public Set<BlockPos> cells() {
        return cells;
    }

    public AABB interiorBounds() {
        return interiorBounds;
    }

    public Vec3 particleCenter() {
        return particleCenter;
    }

    public double particleSpreadX() {
        return particleSpreadX;
    }

    public double particleSpreadZ() {
        return particleSpreadZ;
    }

    public boolean contains(BlockPos pos) {
        return cells.contains(pos);
    }

    public void open(Level level, PortalKind kind) {
        fill(level, kind.state());
    }

    public void fill(Level level, BlockState portal) {
        for (BlockPos pos : cells) {
            level.setBlock(pos, portal, 2);
        }
        for (BlockPos pos : cells) {
            level.updateNeighborsAt(pos, portal.getBlock());
        }
    }

    static boolean hasUsablePortal(Level level, BlockPos pos) {
        if (!isInBounds(level, pos)) return false;
        BlockState state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof WonderlandPortalBlock) || state.getValue(TFPortalBlock.DISALLOW_RETURN)) {
            return false;
        }
        Set<BlockPos> visited = new HashSet<>();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        BlockPos start = pos.immutable();
        visited.add(start);
        queue.add(start);
        while (!queue.isEmpty() && visited.size() < MIN_SIZE) {
            BlockPos current = queue.poll();
            for (Direction direction : Direction.Plane.HORIZONTAL) {
                BlockPos next = current.relative(direction);
                if (visited.contains(next) || !isInBounds(level, next)) continue;
                if (level.getBlockState(next) == state) {
                    BlockPos immutable = next.immutable();
                    visited.add(immutable);
                    queue.add(immutable);
                    if (visited.size() >= MIN_SIZE) break;
                }
            }
        }
        return visited.size() >= MIN_SIZE;
    }

    public static boolean canPlaceReturn(Level level, BlockPos origin, boolean requireDirt) {
        if (!hasFootprint(level, origin) || level.isOutsideBuildHeight(origin.above(4))) return false;
        for (int x = -1; x <= WIDTH; x++) {
            for (int z = -1; z <= WIDTH; z++) {
                BlockPos ground = origin.offset(x, 0, z);
                BlockState state = level.getBlockState(ground);
                if (state.hasBlockEntity() || !state.getFluidState().isEmpty()
                        || (requireDirt ? !state.is(BlockTags.DIRT) : !state.isFaceSturdy(level, ground, Direction.UP))) {
                    return false;
                }
                if (!isEdge(x, z)) {
                    BlockPos under = ground.below();
                    BlockState support = level.getBlockState(under);
                    if (!support.isFaceSturdy(level, under, Direction.UP)
                            && (!support.canBeReplaced() || !support.getFluidState().isEmpty() || support.hasBlockEntity())) {
                        return false;
                    }
                }
                for (int y = 1; y <= 4; y++) {
                    BlockState above = level.getBlockState(ground.above(y));
                    if (!above.canBeReplaced() || !above.getFluidState().isEmpty()) return false;
                }
            }
        }
        return true;
    }

    public static BlockPos createReturn(Level level, BlockPos origin, PortalKind kind, boolean locked) {
        for (int x = -1; x <= WIDTH; x++) {
            for (int z = -1; z <= WIDTH; z++) {
                BlockPos ground = origin.offset(x, 0, z);
                if (!isEdge(x, z)
                        && !level.getBlockState(ground.below()).isFaceSturdy(level, ground.below(), Direction.UP)) {
                    level.setBlock(ground.below(), Blocks.DIRT.defaultBlockState(), 2);
                }
                for (int y = 1; y <= 4; y++) level.setBlock(ground.above(y), Blocks.AIR.defaultBlockState(), 2);
                if (isEdge(x, z)) {
                    level.setBlock(ground, Blocks.GRASS_BLOCK.defaultBlockState(), 2);
                    level.setBlock(ground.above(), returnEdgeDecoration(kind, x, z), 2);
                }
            }
        }
        new PortalShape(origin).fill(level, kind.state().setValue(TFPortalBlock.DISALLOW_RETURN, locked));
        return origin;
    }

    private static BlockState returnEdgeDecoration(PortalKind kind, int x, int z) {
        int slot = Math.floorMod(x * 3 + z * 5, 4);
        if (kind == PortalKind.RABBIT) {
            return switch (slot) {
                case 0 -> Blocks.WHITE_TULIP.defaultBlockState();
                case 1 -> Blocks.LILY_OF_THE_VALLEY.defaultBlockState();
                case 2 -> Blocks.AZURE_BLUET.defaultBlockState();
                default -> Blocks.OXEYE_DAISY.defaultBlockState();
            };
        }
        return switch (slot) {
            case 0 -> Blocks.POPPY.defaultBlockState();
            case 1 -> Blocks.RED_TULIP.defaultBlockState();
            case 2 -> Blocks.FERN.defaultBlockState();
            default -> Blocks.GRASS.defaultBlockState();
        };
    }

    private static Set<BlockPos> squareCells(BlockPos origin, int width) {
        Set<BlockPos> square = new LinkedHashSet<>(width * width);
        for (int x = 0; x < width; x++) {
            for (int z = 0; z < width; z++) {
                square.add(origin.offset(x, 0, z).immutable());
            }
        }
        return square;
    }

    private static boolean isPoolFluid(BlockState state) {
        if (!state.is(BlockTagGenerator.PORTAL_POOL)) return false;
        var fluid = state.getFluidState();
        return fluid.isEmpty() || fluid.isSource();
    }

    private static boolean hasSturdyFloor(Level level, BlockPos pos) {
        BlockPos floor = pos.below();
        return level.getBlockState(floor).isFaceSturdy(level, floor, Direction.UP);
    }

    private static boolean isInBounds(Level level, BlockPos pos) {
        return !level.isOutsideBuildHeight(pos.below())
                && !level.isOutsideBuildHeight(pos.above())
                && level.hasChunkAt(pos)
                && level.getWorldBorder().isWithinBounds(pos);
    }

    private static boolean hasFootprint(Level level, BlockPos origin) {
        if (level.isOutsideBuildHeight(origin.below()) || level.isOutsideBuildHeight(origin.above())) return false;
        for (int x : new int[]{-1, WIDTH}) {
            for (int z : new int[]{-1, WIDTH}) {
                BlockPos corner = origin.offset(x, 0, z);
                if (!level.hasChunkAt(corner) || !level.getWorldBorder().isWithinBounds(corner)) return false;
            }
        }
        return true;
    }

    private static boolean isEdge(int x, int z) {
        return x == -1 || z == -1 || x == WIDTH || z == WIDTH;
    }
}
