package dev.twilightwonderland.client.portal;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.portal.PortalKind;
import dev.twilightwonderland.portal.WonderlandPortalBlock;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Connected-pool 3D multi-layered renderer for Wonderland's two portals.
 * Uses only vanilla {@link RenderType#entityTranslucent(ResourceLocation)} passes so it remains
 * 100% compatible with Vanilla, Embeddium, and Oculus/Iris shader packs without custom core shaders,
 * and requires zero blockstate properties or BlockEntities (safe for TFPortalBlock neighbor checks
 * and existing saves).
 *
 * <ul>
 *   <li><b>White Portal ({@link PortalKind#RABBIT})</b>: Parallax sunlit storybook sky well with
 *       lined luminous inner walls (hiding raw pit dirt), drifting cloud/starlight veil, centered
 *       slowly rotating gilded 00:00 fairytale filigree, seamless pearlescent undulating mirror
 *       surface with milky-gold shoreline foam, subtle fairy-dust grass lip, and dreamy rising mist.</li>
 *   <li><b>Red Portal ({@link PortalKind#BLOOD})</b>: Bottomless venous oxblood abyss with lined
 *       dark-crimson walls, submerged swirling clots, smooth thick slow-heaving arterial blood
 *       surface with capillary meniscus, silky view-dependent wet specular sheen, blood-soaked bank
 *       tide stains & grass-lip seepage, and 3D glossy swelling blood blisters with expanding ripple rings.</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT)
public final class WonderlandPortalRenderer {
    private static final ResourceLocation RABBIT_DEPTH = loc("textures/portal/rabbit_depth.png");
    private static final ResourceLocation RABBIT_CLOUDS = loc("textures/portal/rabbit_clouds.png");
    private static final ResourceLocation RABBIT_FILIGREE = loc("textures/portal/rabbit_filigree.png");
    private static final ResourceLocation RABBIT_SURFACE = loc("textures/portal/rabbit_surface.png");
    private static final ResourceLocation RABBIT_WELL_WALL = loc("textures/portal/rabbit_well_wall.png");
    private static final ResourceLocation RABBIT_RIM = loc("textures/portal/rabbit_rim.png");
    private static final ResourceLocation RABBIT_LIP = loc("textures/portal/rabbit_lip.png");
    private static final ResourceLocation RABBIT_LIP_CORNER = loc("textures/portal/rabbit_lip_corner.png");

    private static final ResourceLocation BLOOD_DEPTH = loc("textures/portal/blood_depth.png");
    private static final ResourceLocation BLOOD_CLOTS = loc("textures/portal/blood_clots.png");
    private static final ResourceLocation BLOOD_SURFACE = loc("textures/portal/blood_surface.png");
    private static final ResourceLocation BLOOD_SHEEN = loc("textures/portal/blood_sheen.png");
    private static final ResourceLocation BLOOD_WELL_WALL = loc("textures/portal/blood_well_wall.png");
    private static final ResourceLocation BLOOD_RIM = loc("textures/portal/blood_rim.png");
    private static final ResourceLocation BLOOD_LIP = loc("textures/portal/blood_lip.png");
    private static final ResourceLocation BLOOD_LIP_CORNER = loc("textures/portal/blood_lip_corner.png");
    private static final ResourceLocation BLOOD_RIPPLE = loc("textures/portal/blood_ripple.png");
    private static final ResourceLocation BLOOD_DOME = loc("textures/portal/blood_dome.png");

    private static final int SCAN_CHUNK_RADIUS = 5;
    private static final int SCAN_INTERVAL_TICKS = 10;
    private static final int RABBIT_SUBDIV = 4;
    private static final int BLOOD_SUBDIV = 6;
    private static final float BASE_SURFACE_Y = 13.0F / 16.0F; // 0.8125, matching TFPortalBlock AABB
    private static final float WALL_INSET = 0.004F;
    private static final float LIP_Y_OFFSET = 1.006F;
    private static final float LIP_OUTREACH = 0.34F;

    private static List<PortalPool> cachedPools = List.of();
    private static ClientLevel cachedLevel = null;
    private static int scanCooldown = 0;
    private static int lastCamChunkX = Integer.MIN_VALUE;
    private static int lastCamChunkZ = Integer.MIN_VALUE;

    private record CellInfo(
            BlockPos pos,
            boolean edgeN, boolean edgeS, boolean edgeW, boolean edgeE,
            boolean edgeNW, boolean edgeNE, boolean edgeSW, boolean edgeSE
    ) {}

    private record PortalPool(
            PortalKind kind,
            int y,
            List<CellInfo> cells,
            double centerX,
            double centerZ,
            double minHalfSpan,
            AABB bounds,
            long seed
    ) {}

    private static ResourceLocation loc(String path) {
        return new ResourceLocation(TwilightWonderland.MOD_ID, path);
    }

    private static boolean isPortalState(BlockState state) {
        return state.getBlock() instanceof WonderlandPortalBlock;
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || mc.player == null) {
            cachedPools = List.of();
            cachedLevel = null;
            return;
        }
        int camChunkX = mc.player.chunkPosition().x;
        int camChunkZ = mc.player.chunkPosition().z;
        boolean movedChunk = camChunkX != lastCamChunkX || camChunkZ != lastCamChunkZ;
        if (level != cachedLevel || movedChunk || --scanCooldown <= 0) {
            cachedLevel = level;
            lastCamChunkX = camChunkX;
            lastCamChunkZ = camChunkZ;
            scanCooldown = SCAN_INTERVAL_TICKS;
            cachedPools = scanNearbyPools(level, camChunkX, camChunkZ);
        }
    }

    private static List<PortalPool> scanNearbyPools(ClientLevel level, int centerChunkX, int centerChunkZ) {
        Map<BlockPos, PortalKind> discovered = new HashMap<>();
        int minSectionY = level.getMinSection();

        for (int dx = -SCAN_CHUNK_RADIUS; dx <= SCAN_CHUNK_RADIUS; dx++) {
            for (int dz = -SCAN_CHUNK_RADIUS; dz <= SCAN_CHUNK_RADIUS; dz++) {
                int cx = centerChunkX + dx;
                int cz = centerChunkZ + dz;
                LevelChunk chunk = level.getChunkSource().getChunk(cx, cz, false);
                if (chunk == null) continue;

                LevelChunkSection[] sections = chunk.getSections();
                for (int si = 0; si < sections.length; si++) {
                    LevelChunkSection section = sections[si];
                    if (section == null || section.hasOnlyAir()) continue;
                    // Palette-only O(palette) check: skips 99.9% of sections in nanoseconds.
                    if (!section.maybeHas(WonderlandPortalRenderer::isPortalState)) continue;

                    int baseY = (minSectionY + si) << 4;
                    int baseX = cx << 4;
                    int baseZ = cz << 4;
                    for (int ly = 0; ly < 16; ly++) {
                        for (int lz = 0; lz < 16; lz++) {
                            for (int lx = 0; lx < 16; lx++) {
                                BlockState st = section.getBlockState(lx, ly, lz);
                                if (st.getBlock() instanceof WonderlandPortalBlock portal) {
                                    discovered.put(new BlockPos(baseX + lx, baseY + ly, baseZ + lz), portal.kind());
                                }
                            }
                        }
                    }
                }
            }
        }

        if (discovered.isEmpty()) return List.of();

        List<PortalPool> pools = new ArrayList<>();
        Set<BlockPos> visited = new HashSet<>(discovered.size());
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();

        for (Map.Entry<BlockPos, PortalKind> entry : discovered.entrySet()) {
            BlockPos start = entry.getKey();
            if (!visited.add(start)) continue;
            PortalKind kind = entry.getValue();
            int y = start.getY();

            Set<BlockPos> component = new HashSet<>();
            component.add(start);
            queue.add(start);
            while (!queue.isEmpty()) {
                BlockPos cur = queue.poll();
                for (BlockPos next : new BlockPos[]{cur.north(), cur.south(), cur.west(), cur.east()}) {
                    if (discovered.get(next) == kind && visited.add(next)) {
                        component.add(next);
                        queue.add(next);
                    }
                }
            }

            int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE;
            int minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE;
            double sumX = 0.0, sumZ = 0.0;
            List<CellInfo> cells = new ArrayList<>(component.size());

            for (BlockPos p : component) {
                int px = p.getX(), pz = p.getZ();
                if (px < minX) minX = px;
                if (px > maxX) maxX = px;
                if (pz < minZ) minZ = pz;
                if (pz > maxZ) maxZ = pz;
                sumX += px + 0.5;
                sumZ += pz + 0.5;

                boolean edgeN = !component.contains(p.north());
                boolean edgeS = !component.contains(p.south());
                boolean edgeW = !component.contains(p.west());
                boolean edgeE = !component.contains(p.east());
                boolean edgeNW = !component.contains(p.north().west());
                boolean edgeNE = !component.contains(p.north().east());
                boolean edgeSW = !component.contains(p.south().west());
                boolean edgeSE = !component.contains(p.south().east());
                cells.add(new CellInfo(p, edgeN, edgeS, edgeW, edgeE, edgeNW, edgeNE, edgeSW, edgeSE));
            }

            double cx = sumX / cells.size();
            double cz = sumZ / cells.size();
            double halfSpanX = (maxX - minX + 1) * 0.5;
            double halfSpanZ = (maxZ - minZ + 1) * 0.5;
            double minHalfSpan = Math.min(halfSpanX, halfSpanZ);
            AABB bounds = new AABB(minX - 0.5, y, minZ - 0.5, maxX + 1.5, y + 1.5, maxZ + 1.5);
            long seed = (minX * 341873128712L) ^ (minZ * 132897987541L) ^ (y * 918273L) ^ (kind.ordinal() * 19349663L);
            pools.add(new PortalPool(kind, y, cells, cx, cz, minHalfSpan, bounds, seed));
        }

        return pools;
    }

    @SubscribeEvent
    public static void onRenderLevel(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        List<PortalPool> pools = cachedPools;
        if (pools.isEmpty()) return;

        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) return;

        Camera camera = event.getCamera();
        Vec3 camPos = camera.getPosition();
        Frustum frustum = event.getFrustum();
        float partialTick = event.getPartialTick();
        float time = (level.getGameTime() + partialTick) * 0.05F;

        PoseStack poseStack = event.getPoseStack();
        poseStack.pushPose();
        poseStack.translate(-camPos.x, -camPos.y, -camPos.z);
        Matrix4f mat = poseStack.last().pose();
        Matrix3f norm = poseStack.last().normal();

        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        boolean staleDetected = false;

        for (PortalPool pool : pools) {
            if (!frustum.isVisible(pool.bounds)) continue;
            double dx = pool.centerX - camPos.x;
            double dy = pool.y - camPos.y;
            double dz = pool.centerZ - camPos.z;
            if (dx * dx + dy * dy + dz * dz > 96.0 * 96.0) continue;

            if (!verifyPoolAlive(level, pool)) {
                staleDetected = true;
                continue;
            }

            if (pool.kind == PortalKind.RABBIT) {
                renderRabbitPool(level, pool, mat, norm, buffers, camPos, time);
            } else {
                renderBloodPool(level, pool, mat, norm, buffers, camPos, time);
            }
        }

        poseStack.popPose();
        if (staleDetected) {
            scanCooldown = 0;
        }
    }

    private static boolean verifyPoolAlive(ClientLevel level, PortalPool pool) {
        for (CellInfo cell : pool.cells) {
            BlockState st = level.getBlockState(cell.pos);
            if (!(st.getBlock() instanceof WonderlandPortalBlock portal) || portal.kind() != pool.kind) {
                return false;
            }
        }
        return true;
    }

    private static boolean hasSturdyBankTop(ClientLevel level, BlockPos bankPos) {
        return level.getBlockState(bankPos).isFaceSturdy(level, bankPos, Direction.UP);
    }

    // =========================================================================
    // WHITE PORTAL — FAIRYTALE STORYBOOK SKY-WELL & MIRROR
    // =========================================================================

    private static void renderRabbitPool(ClientLevel level, PortalPool pool, Matrix4f mat, Matrix3f norm,
                                         MultiBufferSource.BufferSource buffers, Vec3 camPos, float time) {
        int fullLight = LightTexture.FULL_BRIGHT;

        // Compute gentle camera-ray parallax shift so the sky well feels bottomless from any angle
        double vx = camPos.x - pool.centerX;
        double vy = Math.max(0.65, camPos.y - (pool.y + BASE_SURFACE_Y));
        double vz = camPos.z - pool.centerZ;
        float parX = Mth.clamp((float) (-vx / vy), -1.8F, 1.8F);
        float parZ = Mth.clamp((float) (-vz / vy), -1.8F, 1.8F);

        // Pass 0: Submerged Luminous Sky-Well Inner Walls (y = 0.04..0.818)
        // Completely hides raw brown dirt pit walls beneath the mirror surface!
        RenderType wellWallType = RenderType.entityTranslucent(RABBIT_WELL_WALL);
        VertexConsumer vc = buffers.getBuffer(wellWallType);
        float yWellBot = pool.y + 0.04F;
        float yWellTop = pool.y + BASE_SURFACE_Y + 0.004F;
        for (CellInfo cell : pool.cells) {
            float x0 = cell.pos.getX(), z0 = cell.pos.getZ();
            float x1 = x0 + 1.0F, z1 = z0 + 1.0F;
            if (cell.edgeN) {
                putRimWall(vc, mat, norm, x0, z0 + WALL_INSET, x1, z0 + WALL_INSET, yWellBot, yWellTop,
                        x0 * 0.5F, x1 * 0.5F, 1.0F, 1.0F, 1.0F, 1.0F, 0, 0, 1, fullLight);
            }
            if (cell.edgeS) {
                putRimWall(vc, mat, norm, x1, z1 - WALL_INSET, x0, z1 - WALL_INSET, yWellBot, yWellTop,
                        x0 * 0.5F, x1 * 0.5F, 1.0F, 1.0F, 1.0F, 1.0F, 0, 0, -1, fullLight);
            }
            if (cell.edgeW) {
                putRimWall(vc, mat, norm, x0 + WALL_INSET, z1, x0 + WALL_INSET, z0, yWellBot, yWellTop,
                        z0 * 0.5F, z1 * 0.5F, 1.0F, 1.0F, 1.0F, 1.0F, 1, 0, 0, fullLight);
            }
            if (cell.edgeE) {
                putRimWall(vc, mat, norm, x1 - WALL_INSET, z0, x1 - WALL_INSET, z1, yWellBot, yWellTop,
                        z0 * 0.5F, z1 * 0.5F, 1.0F, 1.0F, 1.0F, 1.0F, -1, 0, 0, fullLight);
            }
        }
        buffers.endBatch(wellWallType);

        // Pass 1: Deep Sunlit Storybook Sky Well (y = 0.54 + view-parallax shift)
        RenderType depthType = RenderType.entityTranslucent(RABBIT_DEPTH);
        vc = buffers.getBuffer(depthType);
        float yDepth = pool.y + 0.54F;
        float du1 = time * 0.015F + parX * 0.22F;
        float dv1 = -time * 0.010F + parZ * 0.22F;
        for (CellInfo cell : pool.cells) {
            float x0 = cell.pos.getX(), z0 = cell.pos.getZ();
            float x1 = x0 + 1.0F, z1 = z0 + 1.0F;
            putTopQuad(vc, mat, norm, x0, x1, z0, z1, yDepth,
                    x0 * 0.34F + du1, z0 * 0.34F + dv1, x1 * 0.34F + du1, z1 * 0.34F + dv1,
                    1.0F, 1.0F, 1.0F, 0.99F, fullLight);
        }
        buffers.endBatch(depthType);

        // Pass 2: Mid-Depth Counter-Drifting Fairytale Cloud & Starlight Veil (y = 0.65 + parallax)
        RenderType cloudsType = RenderType.entityTranslucent(RABBIT_CLOUDS);
        vc = buffers.getBuffer(cloudsType);
        float yClouds = pool.y + 0.65F;
        float du2 = -time * 0.022F + parX * 0.13F;
        float dv2 = time * 0.016F + parZ * 0.13F;
        float cloudAlpha = 0.56F + 0.10F * Mth.sin(time * 0.75F);
        for (CellInfo cell : pool.cells) {
            float x0 = cell.pos.getX(), z0 = cell.pos.getZ();
            float x1 = x0 + 1.0F, z1 = z0 + 1.0F;
            putTopQuad(vc, mat, norm, x0, x1, z0, z1, yClouds,
                    x0 * 0.40F + du2, z0 * 0.40F + dv2, x1 * 0.40F + du2, z1 * 0.40F + dv2,
                    1.0F, 0.99F, 0.97F, cloudAlpha, fullLight);
        }
        buffers.endBatch(cloudsType);

        // Pass 3: Submerged Slowly Rotating Gilded 00:00 Storybook Filigree (y = 0.74)
        // Clipped cleanly to the exact cells of the pool via cell-space UV projection!
        RenderType filigreeType = RenderType.entityTranslucent(RABBIT_FILIGREE);
        vc = buffers.getBuffer(filigreeType);
        float yFiligree = pool.y + 0.74F;
        double diskRadius = Mth.clamp(pool.minHalfSpan * 0.90, 0.85, 2.15);
        float rot = time * 0.085F;
        float cosR = Mth.cos(rot);
        float sinR = Mth.sin(rot);
        float filigreeAlpha = 0.84F + 0.12F * Mth.sin(time * 0.95F);
        float invSpan = (float) (0.5 / diskRadius);

        for (CellInfo cell : pool.cells) {
            int cx = cell.pos.getX(), cz = cell.pos.getZ();
            for (int iz = 0; iz < 2; iz++) {
                for (int ix = 0; ix < 2; ix++) {
                    float x0 = cx + ix * 0.5F;
                    float x1 = x0 + 0.5F;
                    float z0 = cz + iz * 0.5F;
                    float z1 = z0 + 0.5F;
                    putFiligreeVertex(vc, mat, norm, x0, yFiligree, z0, pool.centerX, pool.centerZ, cosR, sinR, invSpan, filigreeAlpha, fullLight);
                    putFiligreeVertex(vc, mat, norm, x0, yFiligree, z1, pool.centerX, pool.centerZ, cosR, sinR, invSpan, filigreeAlpha, fullLight);
                    putFiligreeVertex(vc, mat, norm, x1, yFiligree, z1, pool.centerX, pool.centerZ, cosR, sinR, invSpan, filigreeAlpha, fullLight);
                    putFiligreeVertex(vc, mat, norm, x1, yFiligree, z0, pool.centerX, pool.centerZ, cosR, sinR, invSpan, filigreeAlpha, fullLight);
                }
            }
        }
        buffers.endBatch(filigreeType);

        // Pass 4: Seamless Undulating Pearlescent Mirror Surface (y = 0.8125 + gentle concentric ripples)
        RenderType surfType = RenderType.entityTranslucent(RABBIT_SURFACE);
        vc = buffers.getBuffer(surfType);
        float duS = time * 0.020F;
        float dvS = time * 0.012F;
        float step = 1.0F / RABBIT_SUBDIV;

        for (CellInfo cell : pool.cells) {
            int bx = cell.pos.getX(), bz = cell.pos.getZ();
            for (int iz = 0; iz < RABBIT_SUBDIV; iz++) {
                float fz0 = iz * step;
                float fz1 = (iz + 1) * step;
                for (int ix = 0; ix < RABBIT_SUBDIV; ix++) {
                    float fx0 = ix * step;
                    float fx1 = (ix + 1) * step;
                    putRabbitSurfaceVertex(vc, mat, norm, pool, cell, bx + fx0, bz + fz0, fx0, fz0, duS, dvS, time, fullLight);
                    putRabbitSurfaceVertex(vc, mat, norm, pool, cell, bx + fx0, bz + fz1, fx0, fz1, duS, dvS, time, fullLight);
                    putRabbitSurfaceVertex(vc, mat, norm, pool, cell, bx + fx1, bz + fz1, fx1, fz1, duS, dvS, time, fullLight);
                    putRabbitSurfaceVertex(vc, mat, norm, pool, cell, bx + fx1, bz + fz0, fx1, fz0, duS, dvS, time, fullLight);
                }
            }
        }
        buffers.endBatch(surfType);

        // Pass 5: Luminous Fairytale Above-Water Bank Rim & Soft Rising Storybook Mist Curtain
        RenderType rimType = RenderType.entityTranslucent(RABBIT_RIM);
        vc = buffers.getBuffer(rimType);
        float rimPulse = 0.78F + 0.12F * Mth.sin(time * 1.15F);
        float auraPulse = 0.26F + 0.08F * Mth.sin(time * 1.05F + 0.8F);
        float rimScroll = time * 0.045F;

        for (CellInfo cell : pool.cells) {
            float x0 = cell.pos.getX(), z0 = cell.pos.getZ();
            float x1 = x0 + 1.0F, z1 = z0 + 1.0F;
            float yBot = pool.y + 0.80F;
            float yTop = pool.y + 0.99F;
            float yAuraBot = pool.y + 0.818F;
            float yAuraTop = pool.y + 1.28F;

            if (cell.edgeN) {
                putRimWall(vc, mat, norm, x0, z0 + WALL_INSET, x1, z0 + WALL_INSET, yBot, yTop,
                        x0 + rimScroll, x1 + rimScroll, 1.0F, 0.99F, 0.95F, rimPulse, 0, 0, 1, fullLight);
                putRisingMistVeil(vc, mat, norm, x0, z0 + 0.05F, x1, z0 + 0.05F, yAuraBot, yAuraTop,
                        0.0F, 0.06F, x0 - rimScroll * 0.6F, x1 - rimScroll * 0.6F, auraPulse, fullLight);
            }
            if (cell.edgeS) {
                putRimWall(vc, mat, norm, x1, z1 - WALL_INSET, x0, z1 - WALL_INSET, yBot, yTop,
                        x0 + rimScroll, x1 + rimScroll, 1.0F, 0.99F, 0.95F, rimPulse, 0, 0, -1, fullLight);
                putRisingMistVeil(vc, mat, norm, x1, z1 - 0.05F, x0, z1 - 0.05F, yAuraBot, yAuraTop,
                        0.0F, -0.06F, x0 - rimScroll * 0.6F, x1 - rimScroll * 0.6F, auraPulse, fullLight);
            }
            if (cell.edgeW) {
                putRimWall(vc, mat, norm, x0 + WALL_INSET, z1, x0 + WALL_INSET, z0, yBot, yTop,
                        z0 + rimScroll, z1 + rimScroll, 1.0F, 0.99F, 0.95F, rimPulse, 1, 0, 0, fullLight);
                putRisingMistVeil(vc, mat, norm, x0 + 0.05F, z1, x0 + 0.05F, z0, yAuraBot, yAuraTop,
                        0.06F, 0.0F, z0 - rimScroll * 0.6F, z1 - rimScroll * 0.6F, auraPulse, fullLight);
            }
            if (cell.edgeE) {
                putRimWall(vc, mat, norm, x1 - WALL_INSET, z0, x1 - WALL_INSET, z1, yBot, yTop,
                        z0 + rimScroll, z1 + rimScroll, 1.0F, 0.99F, 0.95F, rimPulse, -1, 0, 0, fullLight);
                putRisingMistVeil(vc, mat, norm, x1 - 0.05F, z0, x1 - 0.05F, z1, yAuraBot, yAuraTop,
                        -0.06F, 0.0F, z0 - rimScroll * 0.6F, z1 - rimScroll * 0.6F, auraPulse, fullLight);
            }
        }
        buffers.endBatch(rimType);

        // Pass 6: Delicate Golden-Pearl Fairy Dust & Shimmer Lip Along Top of Solid Grass Banks + Seamless Corners
        RenderType lipType = RenderType.entityTranslucent(RABBIT_LIP);
        vc = buffers.getBuffer(lipType);
        float lipY = pool.y + LIP_Y_OFFSET;
        float lipAlpha = 0.66F + 0.14F * Mth.sin(time * 1.1F);
        renderShorelineLip(level, pool, vc, mat, norm, lipY, 0.28F, 1.0F, 0.98F, 0.92F, lipAlpha, fullLight, false);
        buffers.endBatch(lipType);

        RenderType cornerLipType = RenderType.entityTranslucent(RABBIT_LIP_CORNER);
        vc = buffers.getBuffer(cornerLipType);
        renderShorelineCornerLips(level, pool, vc, mat, norm, lipY, 0.28F, 1.0F, 0.98F, 0.92F, lipAlpha, fullLight, false);
        buffers.endBatch(cornerLipType);
    }

    private static void putFiligreeVertex(VertexConsumer vc, Matrix4f mat, Matrix3f norm,
                                          float wx, float wy, float wz,
                                          double cx, double cz, float cosR, float sinR,
                                          float invSpan, float alpha, int light) {
        float dx = (float) (wx - cx);
        float dz = (float) (wz - cz);
        float rx = dx * cosR - dz * sinR;
        float rz = dx * sinR + dz * cosR;
        float u = 0.5F + rx * invSpan;
        float v = 0.5F + rz * invSpan;
        vc.vertex(mat, wx, wy, wz)
                .color(1.0F, 0.97F, 0.88F, alpha)
                .uv(u, v)
                .overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(light)
                .normal(norm, 0.0F, 1.0F, 0.0F)
                .endVertex();
    }

    private static void putRabbitSurfaceVertex(VertexConsumer vc, Matrix4f mat, Matrix3f norm,
                                               PortalPool pool, CellInfo cell,
                                               float wx, float wz, float fx, float fz,
                                               float du, float dv, float time, int light) {
        float edge = edgeProximity(cell, fx, fz, 0.42F);
        float dist = (float) Math.hypot(wx - pool.centerX, wz - pool.centerZ);
        float wave = (0.008F * Mth.sin(dist * 3.8F - time * 1.9F)
                + 0.004F * Mth.sin(wx * 2.4F + wz * 1.8F + time * 1.35F)) * (0.35F + 0.65F * (1.0F - edge));
        float wy = pool.y + BASE_SURFACE_Y + wave + edge * 0.007F;

        // Crystal-clear pearlescent shimmer in center -> milky golden-ivory fairy foam near grass banks
        float alpha = Mth.lerp(edge * edge, 0.34F, 0.88F);
        float r = Mth.lerp(edge, 0.96F, 1.00F);
        float g = Mth.lerp(edge, 0.97F, 0.985F);
        float b = Mth.lerp(edge, 1.00F, 0.92F);

        vc.vertex(mat, wx, wy, wz)
                .color(r, g, b, alpha)
                .uv(wx * 0.36F + du, wz * 0.36F + dv)
                .overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(light)
                .normal(norm, 0.0F, 1.0F, 0.0F)
                .endVertex();
    }

    private static void putRisingMistVeil(VertexConsumer vc, Matrix4f mat, Matrix3f norm,
                                          float x0, float z0, float x1, float z1,
                                          float yBot, float yTop, float leanX, float leanZ,
                                          float u0, float u1, float botAlpha, int light) {
        vc.vertex(mat, x0 + leanX, yTop, z0 + leanZ).color(1.0F, 0.97F, 0.92F, 0.0F).uv(u0, 0.0F)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(norm, 0, 1, 0).endVertex();
        vc.vertex(mat, x0, yBot, z0).color(1.0F, 0.98F, 0.94F, botAlpha).uv(u0, 1.0F)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(norm, 0, 1, 0).endVertex();
        vc.vertex(mat, x1, yBot, z1).color(1.0F, 0.98F, 0.94F, botAlpha).uv(u1, 1.0F)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(norm, 0, 1, 0).endVertex();
        vc.vertex(mat, x1 + leanX, yTop, z1 + leanZ).color(1.0F, 0.97F, 0.92F, 0.0F).uv(u1, 0.0F)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(norm, 0, 1, 0).endVertex();
    }

    // =========================================================================
    // RED PORTAL — SMOOTH, SLICK, HEAVY VISCERAL BLOOD POOL
    // =========================================================================

    private static void renderBloodPool(ClientLevel level, PortalPool pool, Matrix4f mat, Matrix3f norm,
                                        MultiBufferSource.BufferSource buffers, Vec3 camPos, float time) {
        BlockPos samplePos = BlockPos.containing(pool.centerX, pool.y + 1, pool.centerZ);
        int worldLight = LevelRenderer.getLightColor(level, samplePos);
        int abyssLight = floorBlockLight(worldLight, 3);
        int clotLight = floorBlockLight(worldLight, 4);
        int surfaceLight = floorBlockLight(worldLight, 5);
        int sheenLight = floorBlockLight(worldLight, 8);

        // Pass 0: Submerged Dark Venous Pit Wall Liner (y = 0.04..0.818) — zero dirt visible!
        RenderType wellWallType = RenderType.entityTranslucent(BLOOD_WELL_WALL);
        VertexConsumer vc = buffers.getBuffer(wellWallType);
        float yWellBot = pool.y + 0.04F;
        float yWellTop = pool.y + BASE_SURFACE_Y + 0.004F;
        for (CellInfo cell : pool.cells) {
            float x0 = cell.pos.getX(), z0 = cell.pos.getZ();
            float x1 = x0 + 1.0F, z1 = z0 + 1.0F;
            if (cell.edgeN) {
                putRimWall(vc, mat, norm, x0, z0 + WALL_INSET, x1, z0 + WALL_INSET, yWellBot, yWellTop,
                        x0 * 0.5F, x1 * 0.5F, 1.0F, 1.0F, 1.0F, 1.0F, 0, 0, 1, abyssLight);
            }
            if (cell.edgeS) {
                putRimWall(vc, mat, norm, x1, z1 - WALL_INSET, x0, z1 - WALL_INSET, yWellBot, yWellTop,
                        x0 * 0.5F, x1 * 0.5F, 1.0F, 1.0F, 1.0F, 1.0F, 0, 0, -1, abyssLight);
            }
            if (cell.edgeW) {
                putRimWall(vc, mat, norm, x0 + WALL_INSET, z1, x0 + WALL_INSET, z0, yWellBot, yWellTop,
                        z0 * 0.5F, z1 * 0.5F, 1.0F, 1.0F, 1.0F, 1.0F, 1, 0, 0, abyssLight);
            }
            if (cell.edgeE) {
                putRimWall(vc, mat, norm, x1 - WALL_INSET, z0, x1 - WALL_INSET, z1, yWellBot, yWellTop,
                        z0 * 0.5F, z1 * 0.5F, 1.0F, 1.0F, 1.0F, 1.0F, -1, 0, 0, abyssLight);
            }
        }
        buffers.endBatch(wellWallType);

        // Pass 1: Bottomless Venous Oxblood Abyss (y = 0.24)
        RenderType depthType = RenderType.entityTranslucent(BLOOD_DEPTH);
        vc = buffers.getBuffer(depthType);
        float yDepth = pool.y + 0.24F;
        float du1 = time * 0.005F;
        float dv1 = -time * 0.004F;
        for (CellInfo cell : pool.cells) {
            float x0 = cell.pos.getX(), z0 = cell.pos.getZ();
            float x1 = x0 + 1.0F, z1 = z0 + 1.0F;
            putTopQuad(vc, mat, norm, x0, x1, z0, z1, yDepth,
                    x0 * 0.30F + du1, z0 * 0.30F + dv1, x1 * 0.30F + du1, z1 * 0.30F + dv1,
                    0.96F, 0.94F, 0.94F, 0.99F, abyssLight);
        }
        buffers.endBatch(depthType);

        // Pass 2: Submerged Smooth Swirling Coagulated Clots (y = 0.54)
        RenderType clotType = RenderType.entityTranslucent(BLOOD_CLOTS);
        vc = buffers.getBuffer(clotType);
        float yClots = pool.y + 0.54F;
        float du2 = -time * 0.009F;
        float dv2 = time * 0.007F;
        for (CellInfo cell : pool.cells) {
            float x0 = cell.pos.getX(), z0 = cell.pos.getZ();
            float x1 = x0 + 1.0F, z1 = z0 + 1.0F;
            putTopQuad(vc, mat, norm, x0, x1, z0, z1, yClots,
                    x0 * 0.36F + du2, z0 * 0.36F + dv2, x1 * 0.36F + du2, z1 * 0.36F + dv2,
                    0.95F, 0.92F, 0.92F, 0.80F, clotLight);
        }
        buffers.endBatch(clotType);

        // Pass 3: Smooth Thick Slow-Heaving Viscous Arterial Blood Surface (6x6 fine mesh per cell)
        RenderType surfType = RenderType.entityTranslucent(BLOOD_SURFACE);
        vc = buffers.getBuffer(surfType);
        float duS = time * 0.010F + Mth.sin(time * 0.32F) * 0.018F;
        float dvS = time * 0.007F + Mth.cos(time * 0.28F) * 0.018F;
        float step = 1.0F / BLOOD_SUBDIV;

        for (CellInfo cell : pool.cells) {
            int bx = cell.pos.getX(), bz = cell.pos.getZ();
            int cellLight = floorBlockLight(LevelRenderer.getLightColor(level, cell.pos.above()), 5);
            for (int iz = 0; iz < BLOOD_SUBDIV; iz++) {
                float fz0 = iz * step;
                float fz1 = (iz + 1) * step;
                for (int ix = 0; ix < BLOOD_SUBDIV; ix++) {
                    float fx0 = ix * step;
                    float fx1 = (ix + 1) * step;
                    putBloodSurfaceVertex(vc, mat, norm, pool, cell, bx + fx0, bz + fz0, fx0, fz0, duS, dvS, time, cellLight);
                    putBloodSurfaceVertex(vc, mat, norm, pool, cell, bx + fx0, bz + fz1, fx0, fz1, duS, dvS, time, cellLight);
                    putBloodSurfaceVertex(vc, mat, norm, pool, cell, bx + fx1, bz + fz1, fx1, fz1, duS, dvS, time, cellLight);
                    putBloodSurfaceVertex(vc, mat, norm, pool, cell, bx + fx1, bz + fz0, fx1, fz0, duS, dvS, time, cellLight);
                }
            }
        }
        buffers.endBatch(surfType);

        // Pass 4: Silky View-Dependent Wet Liquid Specular Gloss (curved oily reflections, zero pixel noise)
        RenderType sheenType = RenderType.entityTranslucent(BLOOD_SHEEN);
        vc = buffers.getBuffer(sheenType);
        float duSh = -time * 0.013F + Mth.cos(time * 0.38F) * 0.022F;
        float dvSh = time * 0.010F - Mth.sin(time * 0.34F) * 0.022F;

        for (CellInfo cell : pool.cells) {
            int bx = cell.pos.getX(), bz = cell.pos.getZ();
            for (int iz = 0; iz < BLOOD_SUBDIV; iz++) {
                float fz0 = iz * step;
                float fz1 = (iz + 1) * step;
                for (int ix = 0; ix < BLOOD_SUBDIV; ix++) {
                    float fx0 = ix * step;
                    float fx1 = (ix + 1) * step;
                    putBloodSheenVertex(vc, mat, norm, pool, cell, bx + fx0, bz + fz0, fx0, fz0, duSh, dvSh, camPos, time, sheenLight);
                    putBloodSheenVertex(vc, mat, norm, pool, cell, bx + fx0, bz + fz1, fx0, fz1, duSh, dvSh, camPos, time, sheenLight);
                    putBloodSheenVertex(vc, mat, norm, pool, cell, bx + fx1, bz + fz1, fx1, fz1, duSh, dvSh, camPos, time, sheenLight);
                    putBloodSheenVertex(vc, mat, norm, pool, cell, bx + fx1, bz + fz0, fx1, fz0, duSh, dvSh, camPos, time, sheenLight);
                }
            }
        }
        buffers.endBatch(sheenType);

        // Pass 5: Wet Blood-Soaked Shoreline Wall Tide Stain (y = 0.79..0.995 along pit grass walls)
        RenderType rimType = RenderType.entityTranslucent(BLOOD_RIM);
        vc = buffers.getBuffer(rimType);
        for (CellInfo cell : pool.cells) {
            float x0 = cell.pos.getX(), z0 = cell.pos.getZ();
            float x1 = x0 + 1.0F, z1 = z0 + 1.0F;
            float lap = 0.006F * Mth.sin(time * 1.1F + x0 * 1.7F + z0 * 1.3F);
            float yBot = pool.y + 0.79F;
            float yTop = pool.y + 0.995F + lap;
            int cellLight = floorBlockLight(LevelRenderer.getLightColor(level, cell.pos.above()), 4);

            if (cell.edgeN) {
                putRimWall(vc, mat, norm, x0, z0 + WALL_INSET, x1, z0 + WALL_INSET, yBot, yTop,
                        x0 * 0.75F, x1 * 0.75F, 1.0F, 0.96F, 0.96F, 0.96F, 0, 0, 1, cellLight);
            }
            if (cell.edgeS) {
                putRimWall(vc, mat, norm, x1, z1 - WALL_INSET, x0, z1 - WALL_INSET, yBot, yTop,
                        x0 * 0.75F + 0.3F, x1 * 0.75F + 0.3F, 1.0F, 0.96F, 0.96F, 0.96F, 0, 0, -1, cellLight);
            }
            if (cell.edgeW) {
                putRimWall(vc, mat, norm, x0 + WALL_INSET, z1, x0 + WALL_INSET, z0, yBot, yTop,
                        z0 * 0.75F + 0.6F, z1 * 0.75F + 0.6F, 1.0F, 0.96F, 0.96F, 0.96F, 1, 0, 0, cellLight);
            }
            if (cell.edgeE) {
                putRimWall(vc, mat, norm, x1 - WALL_INSET, z0, x1 - WALL_INSET, z1, yBot, yTop,
                        z0 * 0.75F + 0.15F, z1 * 0.75F + 0.15F, 1.0F, 0.96F, 0.96F, 0.96F, -1, 0, 0, cellLight);
            }
        }
        buffers.endBatch(rimType);

        // Pass 6: Blood-Soaked Top-Grass-Lip Seepage & Splatter Apron (creeping onto solid bank rims + seamless corners)
        RenderType lipType = RenderType.entityTranslucent(BLOOD_LIP);
        vc = buffers.getBuffer(lipType);
        float lipY = pool.y + LIP_Y_OFFSET;
        renderShorelineLip(level, pool, vc, mat, norm, lipY, LIP_OUTREACH, 1.0F, 0.95F, 0.95F, 0.92F, surfaceLight, true);
        buffers.endBatch(lipType);

        RenderType cornerLipType = RenderType.entityTranslucent(BLOOD_LIP_CORNER);
        vc = buffers.getBuffer(cornerLipType);
        renderShorelineCornerLips(level, pool, vc, mat, norm, lipY, LIP_OUTREACH, 1.0F, 0.95F, 0.95F, 0.92F, surfaceLight, true);
        buffers.endBatch(cornerLipType);

        // Pass 7 & 8: Expanding Popped-Bubble Crimson Ripples & 3D Glossy Swelling Blood Blisters
        renderBloodBubblesAndRipples(pool, mat, norm, buffers, time, surfaceLight, sheenLight);
    }

    private static float bloodWaveHeight(float wx, float wz, float time) {
        float w1 = Mth.sin(wx * 1.75F + time * 0.88F + Mth.cos(wz * 1.45F - time * 0.58F) * 0.72F);
        float w2 = Mth.cos(wz * 2.05F - time * 0.70F + Mth.sin(wx * 1.30F + time * 0.48F) * 0.62F);
        return (w1 * 0.60F + w2 * 0.40F) * 0.015F;
    }

    private static void putBloodSurfaceVertex(VertexConsumer vc, Matrix4f mat, Matrix3f norm,
                                              PortalPool pool, CellInfo cell,
                                              float wx, float wz, float fx, float fz,
                                              float du, float dv, float time, int light) {
        float edge = edgeProximity(cell, fx, fz, 0.34F);
        float swell = bloodWaveHeight(wx, wz, time);
        float meniscus = edge * edge * 0.017F;
        float wy = pool.y + BASE_SURFACE_Y + swell * (0.45F + 0.55F * (1.0F - edge)) + meniscus;

        float crest = Mth.clamp(swell / 0.015F, -1.0F, 1.0F);
        float bright = Mth.clamp(0.92F + crest * 0.14F - edge * 0.18F, 0.68F, 1.08F);
        float r = Math.min(1.0F, bright * 1.05F);
        float g = bright * 0.92F;
        float b = bright * 0.94F;
        float alpha = Mth.lerp(edge, 0.88F, 0.97F);

        vc.vertex(mat, wx, wy, wz)
                .color(r, g, b, alpha)
                .uv(wx * 0.34F + du, wz * 0.34F + dv)
                .overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(light)
                .normal(norm, 0.0F, 1.0F, 0.0F)
                .endVertex();
    }

    private static void putBloodSheenVertex(VertexConsumer vc, Matrix4f mat, Matrix3f norm,
                                            PortalPool pool, CellInfo cell,
                                            float wx, float wz, float fx, float fz,
                                            float du, float dv, Vec3 camPos, float time, int light) {
        float edge = edgeProximity(cell, fx, fz, 0.34F);
        float swell = bloodWaveHeight(wx, wz, time);
        float meniscus = edge * edge * 0.017F;
        float wy = pool.y + BASE_SURFACE_Y + swell * (0.45F + 0.55F * (1.0F - edge)) + meniscus + 0.005F;

        float eps = 0.08F;
        float dhdx = (bloodWaveHeight(wx + eps, wz, time) - bloodWaveHeight(wx - eps, wz, time)) / (2.0F * eps);
        float dhdz = (bloodWaveHeight(wx, wz + eps, time) - bloodWaveHeight(wx, wz - eps, time)) / (2.0F * eps);
        float nx = -dhdx * 5.0F;
        float ny = 1.0F;
        float nz = -dhdz * 5.0F;
        float nLen = Mth.sqrt(nx * nx + ny * ny + nz * nz);
        nx /= nLen; ny /= nLen; nz /= nLen;

        float vx = (float) (camPos.x - wx);
        float vy = (float) (camPos.y - wy);
        float vz = (float) (camPos.z - wz);
        float vLen = Mth.sqrt(vx * vx + vy * vy + vz * vz);
        if (vLen > 1e-4F) { vx /= vLen; vy /= vLen; vz /= vLen; }

        float lx = 0.28F, ly = 0.93F, lz = 0.24F;
        float hx = vx + lx, hy = vy + ly, hz = vz + lz;
        float hLen = Mth.sqrt(hx * hx + hy * hy + hz * hz);
        if (hLen > 1e-4F) { hx /= hLen; hy /= hLen; hz /= hLen; }

        float ndoth = Math.max(0.0F, nx * hx + ny * hy + nz * hz);
        float ndotv = Math.max(0.0F, nx * vx + ny * vy + nz * vz);
        float fresnel = (float) Math.pow(1.0F - ndotv, 2.8);
        float spec = (float) Math.pow(ndoth, 11.0);
        // Tight, glossy wet liquid glints (never a chalky pink wash!)
        float glossAlpha = Mth.clamp(spec * 0.50F + fresnel * 0.22F + 0.04F, 0.04F, 0.52F) * (1.0F - edge * 0.25F);

        vc.vertex(mat, wx, wy, wz)
                .color(1.0F, 0.80F, 0.82F, glossAlpha)
                .uv(wx * 0.36F + du, wz * 0.36F + dv)
                .overlayCoords(OverlayTexture.NO_OVERLAY)
                .uv2(light)
                .normal(norm, nx, ny, nz)
                .endVertex();
    }

    private static void renderBloodBubblesAndRipples(PortalPool pool, Matrix4f mat, Matrix3f norm,
                                                     MultiBufferSource.BufferSource buffers,
                                                     float time, int surfaceLight, int sheenLight) {
        int cellCount = pool.cells.size();
        int bubbleSlots = Mth.clamp(cellCount / 2 + 3, 4, 11);

        // Pass 7: Expanding concentric crimson ripple rings where bubbles just popped
        RenderType rippleType = RenderType.entityTranslucent(BLOOD_RIPPLE);
        VertexConsumer rippleVc = buffers.getBuffer(rippleType);
        for (int slot = 0; slot < bubbleSlots; slot++) {
            float duration = 4.0F + hashFloat(pool.seed, slot, 1) * 2.2F;
            float phaseOff = hashFloat(pool.seed, slot, 2) * duration;
            float totalTime = time + phaseOff;
            int cycle = (int) Math.floor(totalTime / duration);
            float frac = (totalTime - cycle * duration) / duration;

            if (frac >= 0.56F && frac <= 0.94F) {
                float rFrac = (frac - 0.56F) / 0.38F;
                CellInfo cell = pool.cells.get(Math.floorMod(hashInt(pool.seed, slot, cycle * 7 + 3), cellCount));
                float bx = cell.pos.getX() + 0.20F + hashFloat(pool.seed, slot, cycle * 11 + 5) * 0.60F;
                float bz = cell.pos.getZ() + 0.20F + hashFloat(pool.seed, slot, cycle * 13 + 9) * 0.60F;
                float by = pool.y + BASE_SURFACE_Y + bloodWaveHeight(bx, bz, time) + 0.008F;

                float radius = Mth.lerp((float) Math.sqrt(rFrac), 0.06F, 0.34F);
                float alpha = (1.0F - rFrac) * (1.0F - rFrac) * 0.86F;
                putTopQuad(rippleVc, mat, norm, bx - radius, bx + radius, bz - radius, bz + radius, by,
                        0.0F, 0.0F, 1.0F, 1.0F, 1.0F, 0.94F, 0.94F, alpha, sheenLight);
            }
        }
        buffers.endBatch(rippleType);

        // Pass 8: 3D Swelling Glossy Viscous Blood Blisters on the surface
        RenderType domeType = RenderType.entityTranslucent(BLOOD_DOME);
        VertexConsumer domeVc = buffers.getBuffer(domeType);
        for (int slot = 0; slot < bubbleSlots; slot++) {
            float duration = 4.0F + hashFloat(pool.seed, slot, 1) * 2.2F;
            float phaseOff = hashFloat(pool.seed, slot, 2) * duration;
            float totalTime = time + phaseOff;
            int cycle = (int) Math.floor(totalTime / duration);
            float frac = (totalTime - cycle * duration) / duration;

            if (frac > 0.04F && frac < 0.56F) {
                float bFrac = (frac - 0.04F) / 0.52F;
                CellInfo cell = pool.cells.get(Math.floorMod(hashInt(pool.seed, slot, cycle * 7 + 3), cellCount));
                float bx = cell.pos.getX() + 0.20F + hashFloat(pool.seed, slot, cycle * 11 + 5) * 0.60F;
                float bz = cell.pos.getZ() + 0.20F + hashFloat(pool.seed, slot, cycle * 13 + 9) * 0.60F;
                float by = pool.y + BASE_SURFACE_Y + bloodWaveHeight(bx, bz, time) - 0.004F;

                float maxRad = 0.058F + hashFloat(pool.seed, slot, cycle * 17 + 13) * 0.052F;
                float ease = 1.0F - (1.0F - bFrac) * (1.0F - bFrac);
                float wobble = bFrac > 0.72F ? (1.0F + 0.08F * Mth.sin(bFrac * 34.0F)) : 1.0F;
                float rad = Mth.lerp(ease, 0.020F, maxRad) * wobble;
                float height = rad * 0.72F / wobble;
                drawBloodDome(domeVc, mat, norm, bx, by, bz, rad, height, bFrac, sheenLight);
            }
        }
        buffers.endBatch(domeType);
    }

    /** Draws a glossy, 8-sided faceted 3D viscous blood blister dome right on the pool surface. */
    private static void drawBloodDome(VertexConsumer vc, Matrix4f mat, Matrix3f norm,
                                      float cx, float cy, float cz, float radius, float height,
                                      float stretch, int light) {
        int segs = 8;
        float midR = radius * 0.68F;
        float midY = cy + height * 0.70F;
        float topY = cy + height;
        float tint = Mth.lerp(stretch, 0.88F, 1.0F);
        float alpha = Mth.lerp(stretch, 0.96F, 0.86F);

        for (int i = 0; i < segs; i++) {
            float u0 = i / (float) segs;
            float u1 = (i + 1) / (float) segs;
            float uMid = (u0 + u1) * 0.5F;
            float a0 = u0 * Mth.TWO_PI;
            float a1 = u1 * Mth.TWO_PI;
            float c0 = Mth.cos(a0), s0 = Mth.sin(a0);
            float c1 = Mth.cos(a1), s1 = Mth.sin(a1);

            vc.vertex(mat, cx + c0 * radius, cy, cz + s0 * radius).color(tint, tint, tint, alpha)
                    .uv(u0, 1.0F).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(norm, c0, 0.4F, s0).endVertex();
            vc.vertex(mat, cx + c1 * radius, cy, cz + s1 * radius).color(tint, tint, tint, alpha)
                    .uv(u1, 1.0F).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(norm, c1, 0.4F, s1).endVertex();
            vc.vertex(mat, cx + c1 * midR, midY, cz + s1 * midR).color(tint, tint, tint, alpha)
                    .uv(u1, 0.35F).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(norm, c1 * 0.6F, 0.8F, s1 * 0.6F).endVertex();
            vc.vertex(mat, cx + c0 * midR, midY, cz + s0 * midR).color(tint, tint, tint, alpha)
                    .uv(u0, 0.35F).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(norm, c0 * 0.6F, 0.8F, s0 * 0.6F).endVertex();

            vc.vertex(mat, cx + c0 * midR, midY, cz + s0 * midR).color(tint, tint, tint, alpha)
                    .uv(u0, 0.35F).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(norm, c0 * 0.6F, 0.8F, s0 * 0.6F).endVertex();
            vc.vertex(mat, cx + c1 * midR, midY, cz + s1 * midR).color(tint, tint, tint, alpha)
                    .uv(u1, 0.35F).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(norm, c1 * 0.6F, 0.8F, s1 * 0.6F).endVertex();
            vc.vertex(mat, cx, topY, cz).color(1.0F, 1.0F, 1.0F, alpha)
                    .uv(uMid, 0.02F).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(norm, 0, 1, 0).endVertex();
            vc.vertex(mat, cx, topY, cz).color(1.0F, 1.0F, 1.0F, alpha)
                    .uv(uMid, 0.02F).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(norm, 0, 1, 0).endVertex();
        }
    }

    // =========================================================================
    // SHARED SHORELINE LIP & GEOMETRY HELPERS
    // =========================================================================

    /**
     * Renders a horizontal shoreline apron resting cleanly on top of sturdy bank blocks surrounding
     * the pool (blood seepage for Blood Pool, delicate fairy-dust rim for White Portal).
     * Texture convention: v = 1 hugs the inner pit edge, v = 0 fades outward across the bank top.
     */
    private static void renderShorelineLip(ClientLevel level, PortalPool pool, VertexConsumer vc,
                                           Matrix4f mat, Matrix3f norm, float lipY, float reach,
                                           float r, float g, float b, float alpha,
                                           int fallbackLight, boolean samplePerBank) {
        for (CellInfo cell : pool.cells) {
            float x0 = cell.pos.getX(), z0 = cell.pos.getZ();
            float x1 = x0 + 1.0F, z1 = z0 + 1.0F;

            if (cell.edgeN && hasSturdyBankTop(level, cell.pos.north())) {
                int l = samplePerBank ? floorBlockLight(LevelRenderer.getLightColor(level, cell.pos.north().above()), 4) : fallbackLight;
                putHorizontalLip(vc, mat, norm, x0, z0 - reach, x0, z0, x1, z0, x1, z0 - reach, lipY,
                        x0 * 0.85F, x1 * 0.85F, r, g, b, alpha, l);
            }
            if (cell.edgeS && hasSturdyBankTop(level, cell.pos.south())) {
                int l = samplePerBank ? floorBlockLight(LevelRenderer.getLightColor(level, cell.pos.south().above()), 4) : fallbackLight;
                putHorizontalLip(vc, mat, norm, x1, z1 + reach, x1, z1, x0, z1, x0, z1 + reach, lipY,
                        x0 * 0.85F + 0.37F, x1 * 0.85F + 0.37F, r, g, b, alpha, l);
            }
            if (cell.edgeW && hasSturdyBankTop(level, cell.pos.west())) {
                int l = samplePerBank ? floorBlockLight(LevelRenderer.getLightColor(level, cell.pos.west().above()), 4) : fallbackLight;
                putHorizontalLip(vc, mat, norm, x0 - reach, z1, x0, z1, x0, z0, x0 - reach, z0, lipY,
                        z0 * 0.85F + 0.61F, z1 * 0.85F + 0.61F, r, g, b, alpha, l);
            }
            if (cell.edgeE && hasSturdyBankTop(level, cell.pos.east())) {
                int l = samplePerBank ? floorBlockLight(LevelRenderer.getLightColor(level, cell.pos.east().above()), 4) : fallbackLight;
                putHorizontalLip(vc, mat, norm, x1 + reach, z0, x1, z0, x1, z1, x1 + reach, z1, lipY,
                        z0 * 0.85F + 0.19F, z1 * 0.85F + 0.19F, r, g, b, alpha, l);
            }
        }
    }

    /**
     * Fills the 4 outer diagonal corner squares where two cardinal shoreline lip strips meet,
     * eliminating boxy 90-degree corner notches. Texture convention: inner corner at (u=1, v=1).
     */
    private static void renderShorelineCornerLips(ClientLevel level, PortalPool pool, VertexConsumer vc,
                                                  Matrix4f mat, Matrix3f norm, float lipY, float reach,
                                                  float r, float g, float b, float alpha,
                                                  int fallbackLight, boolean samplePerBank) {
        for (CellInfo cell : pool.cells) {
            float x0 = cell.pos.getX(), z0 = cell.pos.getZ();
            float x1 = x0 + 1.0F, z1 = z0 + 1.0F;

            if (cell.edgeN && cell.edgeW && hasSturdyBankTop(level, cell.pos.north().west())) {
                int l = samplePerBank ? floorBlockLight(LevelRenderer.getLightColor(level, cell.pos.north().west().above()), 4) : fallbackLight;
                putTopQuad(vc, mat, norm, x0 - reach, x0, z0 - reach, z0, lipY, 0.0F, 0.0F, 1.0F, 1.0F, r, g, b, alpha, l);
            }
            if (cell.edgeN && cell.edgeE && hasSturdyBankTop(level, cell.pos.north().east())) {
                int l = samplePerBank ? floorBlockLight(LevelRenderer.getLightColor(level, cell.pos.north().east().above()), 4) : fallbackLight;
                putTopQuad(vc, mat, norm, x1, x1 + reach, z0 - reach, z0, lipY, 1.0F, 0.0F, 0.0F, 1.0F, r, g, b, alpha, l);
            }
            if (cell.edgeS && cell.edgeW && hasSturdyBankTop(level, cell.pos.south().west())) {
                int l = samplePerBank ? floorBlockLight(LevelRenderer.getLightColor(level, cell.pos.south().west().above()), 4) : fallbackLight;
                putTopQuad(vc, mat, norm, x0 - reach, x0, z1, z1 + reach, lipY, 0.0F, 1.0F, 1.0F, 0.0F, r, g, b, alpha, l);
            }
            if (cell.edgeS && cell.edgeE && hasSturdyBankTop(level, cell.pos.south().east())) {
                int l = samplePerBank ? floorBlockLight(LevelRenderer.getLightColor(level, cell.pos.south().east().above()), 4) : fallbackLight;
                putTopQuad(vc, mat, norm, x1, x1 + reach, z1, z1 + reach, lipY, 1.0F, 1.0F, 0.0F, 0.0F, r, g, b, alpha, l);
            }
        }
    }

    private static void putHorizontalLip(VertexConsumer vc, Matrix4f mat, Matrix3f norm,
                                         float ox0, float oz0, float ix0, float iz0,
                                         float ix1, float iz1, float ox1, float oz1,
                                         float y, float u0, float u1,
                                         float r, float g, float b, float a, int light) {
        vc.vertex(mat, ox0, y, oz0).color(r, g, b, a).uv(u0, 0.0F).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(norm, 0, 1, 0).endVertex();
        vc.vertex(mat, ix0, y, iz0).color(r, g, b, a).uv(u0, 1.0F).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(norm, 0, 1, 0).endVertex();
        vc.vertex(mat, ix1, y, iz1).color(r, g, b, a).uv(u1, 1.0F).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(norm, 0, 1, 0).endVertex();
        vc.vertex(mat, ox1, y, oz1).color(r, g, b, a).uv(u1, 0.0F).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(norm, 0, 1, 0).endVertex();
    }

    private static float edgeProximity(CellInfo cell, float fx, float fz, float band) {
        float e = 0.0F;
        if (cell.edgeN) e = Math.max(e, 1.0F - fz / band);
        if (cell.edgeS) e = Math.max(e, 1.0F - (1.0F - fz) / band);
        if (cell.edgeW) e = Math.max(e, 1.0F - fx / band);
        if (cell.edgeE) e = Math.max(e, 1.0F - (1.0F - fx) / band);
        if (cell.edgeNW && !cell.edgeN && !cell.edgeW) e = Math.max(e, 1.0F - Mth.sqrt(fx * fx + fz * fz) / band);
        if (cell.edgeNE && !cell.edgeN && !cell.edgeE) e = Math.max(e, 1.0F - Mth.sqrt((1 - fx) * (1 - fx) + fz * fz) / band);
        if (cell.edgeSW && !cell.edgeS && !cell.edgeW) e = Math.max(e, 1.0F - Mth.sqrt(fx * fx + (1 - fz) * (1 - fz)) / band);
        if (cell.edgeSE && !cell.edgeS && !cell.edgeE) e = Math.max(e, 1.0F - Mth.sqrt((1 - fx) * (1 - fx) + (1 - fz) * (1 - fz)) / band);
        return Mth.clamp(e, 0.0F, 1.0F);
    }

    private static void putTopQuad(VertexConsumer vc, Matrix4f mat, Matrix3f norm,
                                   float x0, float x1, float z0, float z1, float y,
                                   float u0, float v0, float u1, float v1,
                                   float r, float g, float b, float a, int light) {
        vc.vertex(mat, x0, y, z0).color(r, g, b, a).uv(u0, v0).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(norm, 0, 1, 0).endVertex();
        vc.vertex(mat, x0, y, z1).color(r, g, b, a).uv(u0, v1).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(norm, 0, 1, 0).endVertex();
        vc.vertex(mat, x1, y, z1).color(r, g, b, a).uv(u1, v1).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(norm, 0, 1, 0).endVertex();
        vc.vertex(mat, x1, y, z0).color(r, g, b, a).uv(u1, v0).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(norm, 0, 1, 0).endVertex();
    }

    private static void putRimWall(VertexConsumer vc, Matrix4f mat, Matrix3f norm,
                                   float x0, float z0, float x1, float z1,
                                   float yBot, float yTop, float u0, float u1,
                                   float r, float g, float b, float a,
                                   float nx, float ny, float nz, int light) {
        vc.vertex(mat, x0, yTop, z0).color(r, g, b, a).uv(u0, 0.0F).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(norm, nx, ny, nz).endVertex();
        vc.vertex(mat, x0, yBot, z0).color(r, g, b, a).uv(u0, 1.0F).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(norm, nx, ny, nz).endVertex();
        vc.vertex(mat, x1, yBot, z1).color(r, g, b, a).uv(u1, 1.0F).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(norm, nx, ny, nz).endVertex();
        vc.vertex(mat, x1, yTop, z1).color(r, g, b, a).uv(u1, 0.0F).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(norm, nx, ny, nz).endVertex();
    }

    private static int floorBlockLight(int packedLight, int minBlockLight) {
        int block = Math.max(LightTexture.block(packedLight), minBlockLight);
        int sky = LightTexture.sky(packedLight);
        return LightTexture.pack(block, sky);
    }

    private static int hashInt(long seed, int a, int b) {
        long h = seed ^ (a * 0x9E3779B97F4A7C15L) ^ (b * 0xBF58476D1CE4E5B9L);
        h = (h ^ (h >>> 30)) * 0xBF58476D1CE4E5B9L;
        h = (h ^ (h >>> 27)) * 0x94D049BB133111EBL;
        return (int) (h ^ (h >>> 31));
    }

    private static float hashFloat(long seed, int a, int b) {
        return (hashInt(seed, a, b) & 0xFFFFFF) / (float) 0x1000000;
    }

    private WonderlandPortalRenderer() {}
}
