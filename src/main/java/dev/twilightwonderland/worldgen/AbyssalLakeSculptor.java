package dev.twilightwonderland.worldgen;

import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;

import java.util.List;

/**
 * Alex's Caves Abyssal Chasm-inspired concentric bathymetry sculptor for Wonderland's Lakes of Tears.
 *
 * <p>Transforms the flat natural Twilight Lake bed into a three-tier deep-water abyss:
 * <ol>
 *   <li><b>Outer Coastal Shelf</b> ({@code 0.84 <= normR < 0.96}): gentle muddy/sandy shallows (2-6 blocks).</li>
 *   <li><b>Mid Terrace & First Drop-Off</b> ({@code 0.56 <= normR < 0.84}): crisp basalt/deepslate cliff dropping
 *       to 12-16 blocks deep, forming undulating shelves for Pale Lace Kelp forests and sunken POIs.</li>
 *   <li><b>Abyssal Chasm Core</b> ({@code normR < 0.56}): dramatic second cliff plunge to 21-26 blocks deep
 *       with sinuous hydrothermal trenches, stepped slate/blackstone walls, and a central pedestal (for
 *       lighthouse lakes) or deep abyssal basin pad (for lighthouse-free Sunken Sanctums).</li>
 * </ol>
 * Deterministic per world coordinate with zero chunk-border seams.
 */
final class AbyssalLakeSculptor {
    private static final double SHELF_OUTER = 0.96D;
    private static final double SHELF_INNER = 0.84D;
    private static final double CHASM_RIM = 0.56D;

    static void sculptChunk(long seed, int seaLevel, List<LakeOfTearsRegion> lakes, ChunkAccess chunk) {
        ChunkPos cp = chunk.getPos();
        LakeOfTearsRegion owner = findOverlappingLake(lakes, cp);
        if (owner == null) return;

        int minBuildY = chunk.getMinBuildHeight();
        int bedrockSafeFloor = minBuildY + 6; // Preserves TF's 5-block bedrock floor cleanly
        int minX = cp.getMinBlockX();
        int minZ = cp.getMinBlockZ();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

        BlockState water = Blocks.WATER.defaultBlockState();
        BlockState mud = Blocks.MUD.defaultBlockState();
        BlockState clay = Blocks.CLAY.defaultBlockState();
        BlockState gravel = Blocks.GRAVEL.defaultBlockState();
        BlockState tuff = Blocks.TUFF.defaultBlockState();
        BlockState cobbledDeepslate = Blocks.COBBLED_DEEPSLATE.defaultBlockState();
        BlockState deepslate = Blocks.DEEPSLATE.defaultBlockState();
        BlockState smoothBasalt = Blocks.SMOOTH_BASALT.defaultBlockState();
        BlockState blackstone = Blocks.BLACKSTONE.defaultBlockState();
        BlockState mossyCobble = Blocks.MOSSY_COBBLESTONE.defaultBlockState();
        BlockState soulSoil = Blocks.SOUL_SOIL.defaultBlockState();

        for (int lx = 0; lx < 16; lx++) {
            int wx = minX + lx;
            for (int lz = 0; lz < 16; lz++) {
                int wz = minZ + lz;
                double normR = owner.normalizedRadius(wx, wz);
                if (normR >= SHELF_OUTER) continue;

                // Keep outer coastal rim only where natural terrain is already water or low bank
                double distFromCenter = Math.hypot(wx - owner.centerX(), wz - owner.centerZ());
                int targetFloorY = computeTargetFloorY(seed, seaLevel, bedrockSafeFloor, owner, wx, wz, normR, distFromCenter);

                // Find existing floor under seaLevel so we carve down (or raise central pedestal if needed)
                int existingFloorY = seaLevel - 1;
                for (int y = seaLevel - 1; y >= bedrockSafeFloor; y--) {
                    pos.set(wx, y, wz);
                    BlockState cur = chunk.getBlockState(pos);
                    if (!cur.isAir() && !cur.is(Blocks.WATER) && !cur.is(Blocks.SEAGRASS) && !cur.is(Blocks.TALL_SEAGRASS)) {
                        existingFloorY = y;
                        break;
                    }
                    existingFloorY = y - 1;
                }

                // Do not carve through high dry headlands at the outermost fringe (0.91..0.96)
                if (normR > 0.91D) {
                    pos.set(wx, seaLevel, wz);
                    BlockState atSurface = chunk.getBlockState(pos);
                    if (!atSurface.isAir() && !atSurface.is(Blocks.WATER)) {
                        continue;
                    }
                }

                int carvedFloorY = Math.max(bedrockSafeFloor, targetFloorY);
                if (carvedFloorY < existingFloorY) {
                    // Carve down into open abyssal water
                    for (int y = Math.min(seaLevel - 1, existingFloorY); y > carvedFloorY; y--) {
                        pos.set(wx, y, wz);
                        chunk.setBlockState(pos, water, false);
                    }
                } else if (carvedFloorY > existingFloorY && distFromCenter <= 28.0D && owner.hasLighthouse()) {
                    // Build up the dramatic abyssal sea-stack pedestal under a lighthouse
                    for (int y = Math.max(bedrockSafeFloor, existingFloorY + 1); y <= carvedFloorY; y++) {
                        pos.set(wx, y, wz);
                        long h = WonderlandStructureHelper.hash2D(seed, wx + y * 13, wz - y * 7, 0x504544455354414CL);
                        BlockState fill = Math.floorMod(h, 5) == 0 ? smoothBasalt
                                : (Math.floorMod(h, 3) == 0 ? cobbledDeepslate : deepslate);
                        chunk.setBlockState(pos, fill, false);
                    }
                } else {
                    carvedFloorY = existingFloorY;
                }

                // Ensure clear water right beneath seaLevel across the entire sculpted basin
                if (normR < 0.90D) {
                    pos.set(wx, seaLevel - 1, wz);
                    if (chunk.getBlockState(pos).isAir()) {
                        chunk.setBlockState(pos, water, false);
                    }
                }

                // Paint Abyssal Chasm geological strata onto the top 2 layers of the lakebed
                if (carvedFloorY >= bedrockSafeFloor && carvedFloorY < seaLevel - 1) {
                    int depth = seaLevel - carvedFloorY;
                    long h = WonderlandStructureHelper.hash2D(seed, wx, wz, 0x4142595353464C52L);
                    int r = (int) Math.floorMod(h, 20);
                    boolean trenchCrack = isAbyssalTrenchCrack(seed, wx, wz);

                    BlockState topMat;
                    BlockState subMat;
                    if (depth <= 7) {
                        // Shallow muddy tear shelf
                        topMat = r < 9 ? mud : (r < 14 ? clay : (r < 18 ? gravel : tuff));
                        subMat = mud;
                    } else if (depth <= 16) {
                        // Mid-terrace sunken garden & basalt drop-off
                        topMat = r < 6 ? tuff : (r < 11 ? mud : (r < 16 ? cobbledDeepslate : mossyCobble));
                        subMat = deepslate;
                    } else {
                        // Deep Abyssal Chasm floor & hydrothermal trench
                        if (trenchCrack && normR < CHASM_RIM) {
                            topMat = r < 9 ? blackstone : (r < 16 ? smoothBasalt : soulSoil);
                            subMat = blackstone;
                        } else {
                            topMat = r < 8 ? deepslate : (r < 14 ? cobbledDeepslate : (r < 18 ? smoothBasalt : blackstone));
                            subMat = deepslate;
                        }
                    }

                    pos.set(wx, carvedFloorY, wz);
                    if (!chunk.getBlockState(pos).is(Blocks.BEDROCK)) {
                        chunk.setBlockState(pos, topMat, false);
                    }
                    if (carvedFloorY - 1 >= bedrockSafeFloor) {
                        pos.set(wx, carvedFloorY - 1, wz);
                        if (!chunk.getBlockState(pos).is(Blocks.BEDROCK)) {
                            chunk.setBlockState(pos, subMat, false);
                        }
                    }
                }
            }
        }
    }

    /** Deterministic target lakebed elevation (Y) for any point inside a Lake of Tears. */
    static int computeTargetFloorY(long seed, int seaLevel, int minFloorY,
                                   LakeOfTearsRegion lake, int wx, int wz,
                                   double normR, double distFromCenter) {
        double phaseA = ((seed & 0xFFFFL) / 65535.0D) * Math.PI * 2.0D;
        double phaseB = (((seed >>> 16) & 0xFFFFL) / 65535.0D) * Math.PI * 2.0D;

        // Smooth multi-frequency bathymetry undulation (zero chunk seams!)
        double broadWave = Math.sin(wx * 0.028D + phaseA) * Math.cos(wz * 0.025D + phaseB)
                + 0.5D * Math.sin((wx + wz) * 0.047D - phaseA);
        double ridgeWave = Math.sin(wx * 0.062D - wz * 0.041D + phaseB)
                * Math.cos(wx * 0.035D + wz * 0.058D + phaseA);

        // Compute tiered Abyssal Chasm depth (blocks below seaLevel)
        double depth;
        if (normR >= SHELF_INNER) {
            // Outer coastal shelf: gentle slope from 2 -> 6.5 blocks deep
            double t = smoothstep(SHELF_OUTER, SHELF_INNER, normR);
            depth = Mth.lerp(t, 2.0D, 6.5D) + broadWave * 0.9D;
        } else if (normR >= CHASM_RIM) {
            // Sharp first Abyssal drop-off (0.84 -> 0.77) then undulating Mid Terrace (12.5 -> 16 blocks deep)
            double cliffT = smoothstep(SHELF_INNER, 0.76D, normR);
            double terraceSlope = smoothstep(0.76D, CHASM_RIM, normR);
            depth = Mth.lerp(cliffT, 6.5D, 13.0D) + terraceSlope * 2.5D + broadWave * 1.4D + ridgeWave * 0.9D;
        } else {
            // Dramatic second Abyssal Chasm plunge (0.56 -> 0.46) into the 21..26 block deep chasm core!
            double plungeT = smoothstep(CHASM_RIM, 0.45D, normR);
            double coreT = smoothstep(0.45D, 0.14D, normR);
            depth = Mth.lerp(plungeT, 15.5D, 22.0D) + coreT * 2.6D + broadWave * 1.1D;
            // Sinuous hydrothermal chasm trenches cutting 2-3 blocks deeper
            if (isAbyssalTrenchCrack(seed, wx, wz) && distFromCenter > 30.0D) {
                depth += 2.6D;
            }
        }

        // Central landmark sculpting:
        if (distFromCenter < 30.0D) {
            if (lake.hasLighthouse()) {
                // Craggy abyssal sea-stack spire rising to depth ~17 beneath the hollowed lighthouse crypt
                double stackT = smoothstep(30.0D, 16.0D, distFromCenter);
                depth = Mth.lerp(stackT, depth, 17.5D);
            } else {
                // Smooth deep chasm plaza at depth 24 for the Sunken Ward-115 Hydrotherapy Sanctum
                double padT = smoothstep(30.0D, 20.0D, distFromCenter);
                depth = Mth.lerp(padT, depth, 24.0D);
            }
        }

        int floorY = seaLevel - (int) Math.round(depth);
        return Mth.clamp(floorY, minFloorY, seaLevel - 2);
    }

    /** Thin winding hydrothermal fissure network across the Abyssal Chasm floor. */
    static boolean isAbyssalTrenchCrack(long seed, int wx, int wz) {
        double p1 = ((seed >>> 24) & 0xFFFL) * 0.002D;
        double p2 = ((seed >>> 36) & 0xFFFL) * 0.002D;
        double warp = Math.sin(wx * 0.022D + p1) * 9.0D + Math.cos(wz * 0.024D + p2) * 9.0D;
        double v1 = Math.abs(Math.sin((wx + warp) * 0.042D + (wz - warp) * 0.027D + p1));
        double v2 = Math.abs(Math.cos((wx - warp) * 0.029D - (wz + warp) * 0.044D + p2));
        return v1 < 0.095D || v2 < 0.085D;
    }

    private static double smoothstep(double edge0, double edge1, double x) {
        double t = Mth.clamp((x - edge0) / (edge1 - edge0), 0.0D, 1.0D);
        return t * t * (3.0D - 2.0D * t);
    }

    private static LakeOfTearsRegion findOverlappingLake(List<LakeOfTearsRegion> lakes, ChunkPos cp) {
        int midX = cp.getMiddleBlockX();
        int midZ = cp.getMiddleBlockZ();
        for (LakeOfTearsRegion lake : lakes) {
            if (Math.hypot(midX - lake.centerX(), midZ - lake.centerZ()) <= LakeOfTearsRegion.MAX_RADIUS + 20) {
                return lake;
            }
        }
        return null;
    }

    private AbyssalLakeSculptor() {}
}
