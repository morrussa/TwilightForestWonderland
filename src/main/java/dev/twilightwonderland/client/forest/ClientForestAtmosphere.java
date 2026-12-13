package dev.twilightwonderland.client.forest;

import com.mojang.blaze3d.shaders.FogShape;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.WonderlandLevels;
import dev.twilightwonderland.config.WonderlandClientConfig;
import dev.twilightwonderland.config.WonderlandConfig;
import dev.twilightwonderland.sen.ClientSen;
import dev.twilightwonderland.sen.WonderlandParticles;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Client-side Magic Forest atmosphere controller for Wonderland:
 * <ul>
 *   <li>Smoothly blends biome-aware indigo-violet twilight haze (High SEN) and bruised desaturated fog
 *       (Low SEN) using Forge {@link ViewportEvent} hooks (no persistent PostChain, shader-friendly).</li>
 *   <li>Adds atmospheric depth perspective on land without ever lightening Dark Forest / Spooky Forest
 *       or overriding blindness/darkness or deep underground caves.</li>
 *   <li>Fills Wonderland's canopy &amp; clearings with warm golden fireflies, fluttering canopy petals,
 *       and biome-themed magical motes that peel away as SEN falls.</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT)
public final class ClientForestAtmosphere {
    private static boolean fogInitialized = false;
    private static float smoothedR;
    private static float smoothedG;
    private static float smoothedB;
    private static float smoothedOutdoor = 1.0F;
    private static float smoothedNear = 24.0F;
    private static float smoothedFar = 104.0F;
    private static int chimeCooldown = 260;
    private static int activeTintBand = 3;
    private static int tintRebuildCooldown = 0;

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onComputeFogColor(ViewportEvent.ComputeFogColor event) {
        if (event.getCamera().getFluidInCamera() != FogType.NONE) return;
        if (!WonderlandClientConfig.magicForestFogEnabled()) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        LocalPlayer player = mc.player;
        if (level == null || player == null || !WonderlandLevels.isWonderland(level)) {
            fogInitialized = false;
            return;
        }
        if (player.hasEffect(MobEffects.BLINDNESS) || player.hasEffect(MobEffects.DARKNESS)) return;

        Vec3 camPos = event.getCamera().getPosition();
        BlockPos camBlock = BlockPos.containing(camPos);
        float outdoor = computeOutdoorFactor(level, camBlock, camPos.y);
        smoothedOutdoor = fogInitialized ? Mth.lerp(0.06F, smoothedOutdoor, outdoor) : outdoor;
        if (smoothedOutdoor <= 0.01F) return;

        ForestAtmospherePalette.Theme theme = sampleTheme(level, camBlock);
        float sen = currentSenFactor();
        ForestAtmospherePalette.Rgb target = theme.profile().fogColor(sen);

        if (!fogInitialized) {
            smoothedR = target.r();
            smoothedG = target.g();
            smoothedB = target.b();
            fogInitialized = true;
        } else {
            smoothedR = Mth.lerp(0.05F, smoothedR, target.r());
            smoothedG = Mth.lerp(0.05F, smoothedG, target.g());
            smoothedB = Mth.lerp(0.05F, smoothedB, target.b());
        }

        // Preserve vanilla/TF sky-horizon mood smoothly while shifting cleanly into Wonderland's twilight mist
        float blend = smoothedOutdoor * 0.94F;
        event.setRed(Mth.lerp(blend, event.getRed(), smoothedR));
        event.setGreen(Mth.lerp(blend, event.getGreen(), smoothedG));
        event.setBlue(Mth.lerp(blend, event.getBlue(), smoothedB));
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onRenderFog(ViewportEvent.RenderFog event) {
        if (event.getType() != FogType.NONE) return;
        if (event.getMode() != FogRenderer.FogMode.FOG_TERRAIN) return;
        if (!WonderlandClientConfig.magicForestFogEnabled()) return;

        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        LocalPlayer player = mc.player;
        if (level == null || player == null || !WonderlandLevels.isWonderland(level)) return;
        if (player.hasEffect(MobEffects.BLINDNESS) || player.hasEffect(MobEffects.DARKNESS)) return;

        Vec3 camPos = event.getCamera().getPosition();
        BlockPos camBlock = BlockPos.containing(camPos);
        float outdoor = computeOutdoorFactor(level, camBlock, camPos.y);
        if (outdoor <= 0.05F) return;

        ForestAtmospherePalette.Theme theme = sampleTheme(level, camBlock);
        float sen = currentSenFactor();
        float renderDist = Math.max(32.0F, mc.gameRenderer.getRenderDistance());

        float desiredNear = theme.profile().nearPlane(renderDist, sen);
        float desiredFar = theme.profile().farPlane(renderDist, sen);

        if (!fogInitialized) {
            smoothedNear = desiredNear;
            smoothedFar = desiredFar;
        } else {
            smoothedNear = Mth.lerp(0.05F, smoothedNear, desiredNear);
            smoothedFar = Mth.lerp(0.05F, smoothedFar, desiredFar);
        }

        float currentNear = event.getNearPlaneDistance();
        float currentFar = event.getFarPlaneDistance();
        float blendedNear = Mth.lerp(outdoor, currentNear, smoothedNear);
        float blendedFar = Mth.lerp(outdoor, currentFar, smoothedFar);

        // Never weaken tighter fog (such as Dark Forest, Spooky Forest, or external hazard fog)
        float finalNear = Math.min(currentNear, blendedNear);
        float finalFar = Math.min(currentFar, Math.max(finalNear + 20.0F, blendedFar));
        if (finalFar < currentFar - 0.25F || finalNear < currentNear - 0.25F) {
            event.setNearPlaneDistance(finalNear);
            event.setFarPlaneDistance(finalFar);
            event.setFogShape(FogShape.SPHERE);
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.isPaused()) return;
        ClientLevel level = mc.level;
        LocalPlayer player = mc.player;
        if (level == null || player == null || !WonderlandLevels.isWonderland(level)) {
            fogInitialized = false;
            return;
        }
        tickDualSenFoliageTint(mc);
        if (!WonderlandClientConfig.magicForestParticlesEnabled()) return;

        float density = WonderlandClientConfig.magicForestParticleDensity();
        if (density <= 0.01F) return;
        ParticleStatus status = mc.options.particles().get();
        if (status == ParticleStatus.MINIMAL) return;
        if (status == ParticleStatus.DECREASED) density *= 0.48F;

        BlockPos playerPos = player.blockPosition();
        float outdoor = computeOutdoorFactor(level, playerPos, player.getY());
        if (outdoor < 0.15F) return;

        ForestAtmospherePalette.Theme theme = sampleTheme(level, playerPos);
        float sen = currentSenFactor();
        RandomSource rng = level.random;

        spawnAmbientParticles(level, player, theme, sen, density * outdoor, rng);
        tickAmbientChime(mc, level, player, theme, sen, rng);
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        fogInitialized = false;
        smoothedOutdoor = 1.0F;
        chimeCooldown = 260;
        activeTintBand = 3;
        tintRebuildCooldown = 0;
    }

    /**
     * When the player's SEN crosses into a new quantized band inside Wonderland, refresh chunk
     * biome tint caches so the painted fairytale canopy visibly drains into Ward-115 ash (or
     * blooms back) without per-frame overhead.
     */
    private static void tickDualSenFoliageTint(Minecraft mc) {
        if (!WonderlandClientConfig.magicForestFoliageTintEnabled()) return;
        if (tintRebuildCooldown > 0) {
            tintRebuildCooldown--;
            return;
        }
        int desiredBand = ForestAtmospherePalette.senTintBand(currentSenFactor());
        if (desiredBand != activeTintBand) {
            activeTintBand = desiredBand;
            tintRebuildCooldown = 20;
            mc.levelRenderer.allChanged();
        }
    }

    public static float currentTintSenFactor() {
        return ForestAtmospherePalette.bandToSenFactor(activeTintBand);
    }

    private static void spawnAmbientParticles(ClientLevel level, LocalPlayer player,
                                              ForestAtmospherePalette.Theme theme,
                                              float sen, float scale, RandomSource rng) {
        double px = player.getX();
        double py = player.getY();
        double pz = player.getZ();

        // 1. Warm golden & moonlit firefly motes hovering between trees (vanish smoothly at Low SEN)
        float fireflyRate = switch (theme) {
            case MAGIC_WOODS, PAINTED_GARDEN -> 5.4F;
            case SPORE_WOODS, LAKE_OF_TEARS -> 3.6F;
            case TEA_WOODS, WINTERBELL_MIRROR, WHITE_CASTLE -> 1.8F;
            case BOILING_KITCHEN, BRIAR_COURT -> 1.3F;
            case FIRE_KITCHEN, NAMELESS_WOODS -> 0.45F;
        };
        float fireflySenWeight = sen > 0.08F ? (sen * sen) : 0.0F;
        int fireflyCount = stochasticCount(fireflyRate * scale * fireflySenWeight, rng);
        for (int i = 0; i < fireflyCount; i++) {
            double x = px + (rng.nextDouble() - 0.5D) * 44.0D;
            double y = py - 2.0D + rng.nextDouble() * 14.0D;
            double z = pz + (rng.nextDouble() - 0.5D) * 44.0D;
            BlockPos pos = BlockPos.containing(x, y, z);
            if (!level.isEmptyBlock(pos)) continue;
            if (level.getBrightness(LightLayer.SKY, pos) < 3 && theme != ForestAtmospherePalette.Theme.NAMELESS_WOODS) continue;

            if (theme == ForestAtmospherePalette.Theme.WINTERBELL_MIRROR || theme == ForestAtmospherePalette.Theme.WHITE_CASTLE) {
                level.addParticle(WonderlandParticles.FAIRY_SPARKLE.get(),
                        x, y, z,
                        (rng.nextDouble() - 0.5D) * 0.012D,
                        0.008D + rng.nextDouble() * 0.010D,
                        (rng.nextDouble() - 0.5D) * 0.012D);
            } else {
                level.addParticle(WonderlandParticles.FOREST_FIREFLY.get(),
                        x, y, z,
                        (rng.nextDouble() - 0.5D) * 0.015D,
                        (rng.nextDouble() - 0.35D) * 0.006D,
                        (rng.nextDouble() - 0.5D) * 0.015D);
            }
        }

        // 2. Fluttering canopy blossom petals drifting down from natural tree leaves (High SEN)
        if (sen > 0.20F && (theme == ForestAtmospherePalette.Theme.MAGIC_WOODS
                || theme == ForestAtmospherePalette.Theme.PAINTED_GARDEN
                || theme == ForestAtmospherePalette.Theme.SPORE_WOODS)) {
            int petalAttempts = stochasticCount((theme == ForestAtmospherePalette.Theme.PAINTED_GARDEN ? 3.2F : 2.1F)
                    * scale * sen, rng);
            for (int i = 0; i < petalAttempts; i++) {
                double x = px + (rng.nextDouble() - 0.5D) * 34.0D;
                double y = py + 3.0D + rng.nextDouble() * 11.0D;
                double z = pz + (rng.nextDouble() - 0.5D) * 34.0D;
                BlockPos pos = BlockPos.containing(x, y, z);
                if (!level.isEmptyBlock(pos)) continue;
                BlockState above = level.getBlockState(pos.above());
                if (!above.is(BlockTags.LEAVES)) continue;
                level.addParticle(WonderlandParticles.FOREST_PETAL.get(),
                        x, y - 0.1D, z,
                        (rng.nextDouble() - 0.5D) * 0.016D,
                        -(0.013D + rng.nextDouble() * 0.011D),
                        (rng.nextDouble() - 0.5D) * 0.016D);
            }
        }

        // 3. Biome-specific atmospheric shimmer motes
        if (sen > 0.25F) {
            if (theme == ForestAtmospherePalette.Theme.SPORE_WOODS && rng.nextFloat() < 0.65F * scale) {
                double x = px + (rng.nextDouble() - 0.5D) * 28.0D;
                double y = py + rng.nextDouble() * 9.0D;
                double z = pz + (rng.nextDouble() - 0.5D) * 28.0D;
                if (level.isEmptyBlock(BlockPos.containing(x, y, z))) {
                    level.addParticle(ParticleTypes.SPORE_BLOSSOM_AIR, x, y, z, 0.0D, 0.0D, 0.0D);
                }
            } else if (theme == ForestAtmospherePalette.Theme.PAINTED_GARDEN && rng.nextFloat() < 0.55F * scale) {
                double x = px + (rng.nextDouble() - 0.5D) * 24.0D;
                double y = py + 1.0D + rng.nextDouble() * 8.0D;
                double z = pz + (rng.nextDouble() - 0.5D) * 24.0D;
                if (level.isEmptyBlock(BlockPos.containing(x, y, z))) {
                    level.addParticle(ParticleTypes.ENCHANT, x, y, z,
                            (rng.nextDouble() - 0.5D) * 0.08D, 0.04D, (rng.nextDouble() - 0.5D) * 0.08D);
                }
            } else if (theme == ForestAtmospherePalette.Theme.WHITE_CASTLE && rng.nextFloat() < 0.45F * scale) {
                double x = px + (rng.nextDouble() - 0.5D) * 30.0D;
                double y = py + rng.nextDouble() * 10.0D;
                double z = pz + (rng.nextDouble() - 0.5D) * 30.0D;
                if (level.isEmptyBlock(BlockPos.containing(x, y, z))) {
                    level.addParticle(ParticleTypes.END_ROD, x, y, z, 0.0D, 0.012D, 0.0D);
                }
            } else if (theme == ForestAtmospherePalette.Theme.NAMELESS_WOODS && rng.nextFloat() < 0.25F * scale) {
                double x = px + (rng.nextDouble() - 0.5D) * 24.0D;
                double y = py + rng.nextDouble() * 6.0D;
                double z = pz + (rng.nextDouble() - 0.5D) * 24.0D;
                if (level.isEmptyBlock(BlockPos.containing(x, y, z))) {
                    level.addParticle(ParticleTypes.ASH, x, y, z, 0.0D, -0.008D, 0.0D);
                }
            }
        }

        // 4. Low-SEN peeling fairytale truth: drifting pale ash & faint eerie spores
        float dread = 1.0F - sen;
        if (dread > 0.20F) {
            int ashCount = stochasticCount(3.4F * scale * dread, rng);
            for (int i = 0; i < ashCount; i++) {
                double x = px + (rng.nextDouble() - 0.5D) * 32.0D;
                double y = py - 1.0D + rng.nextDouble() * 11.0D;
                double z = pz + (rng.nextDouble() - 0.5D) * 32.0D;
                if (!level.isEmptyBlock(BlockPos.containing(x, y, z))) continue;
                var particle = rng.nextInt(4) == 0 ? ParticleTypes.WARPED_SPORE : ParticleTypes.ASH;
                level.addParticle(particle, x, y, z,
                        (rng.nextDouble() - 0.5D) * 0.01D,
                        -0.011D - rng.nextDouble() * 0.008D,
                        (rng.nextDouble() - 0.5D) * 0.01D);
            }
        }
    }

    /** Subtle, occasional distant crystalline wind-chime sound in High-SEN fairytale groves. */
    private static void tickAmbientChime(Minecraft mc, ClientLevel level, LocalPlayer player,
                                         ForestAtmospherePalette.Theme theme, float sen, RandomSource rng) {
        if (sen < 0.55F || theme == ForestAtmospherePalette.Theme.NAMELESS_WOODS) return;
        if (--chimeCooldown > 0) return;
        chimeCooldown = 480 + rng.nextInt(540);
        double ang = rng.nextDouble() * Mth.TWO_PI;
        double dist = 10.0D + rng.nextDouble() * 10.0D;
        double sx = player.getX() + Math.cos(ang) * dist;
        double sy = player.getY() + 2.0D + rng.nextDouble() * 5.0D;
        double sz = player.getZ() + Math.sin(ang) * dist;
        float pitch = 1.18F + rng.nextFloat() * 0.34F;
        mc.getSoundManager().play(new SimpleSoundInstance(
                SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.AMBIENT,
                0.18F * sen, pitch, rng, sx, sy, sz));
    }

    static ForestAtmospherePalette.Theme sampleTheme(ClientLevel level, BlockPos pos) {
        Holder<Biome> biome = level.getBiome(pos);
        ResourceLocation id = biome.unwrapKey().map(ResourceKey::location).orElse(null);
        return ForestAtmospherePalette.themeForBiome(id);
    }

    static float currentSenFactor() {
        int threshold = WonderlandConfig.SPEC.isLoaded() ? WonderlandConfig.LOW_SEN_THRESHOLD.get() : 30;
        return ForestAtmospherePalette.senFactor(ClientSen.get(), threshold);
    }

    static float computeOutdoorFactor(ClientLevel level, BlockPos pos, double camY) {
        int sky = level.getBrightness(LightLayer.SKY, pos);
        float skyFactor = Mth.clamp((sky - 1.0F) / 9.0F, 0.0F, 1.0F);
        // Beneath dense Dark Forest canopy sky light can drop near 0 even on the surface
        double depthBelowSea = level.getSeaLevel() - camY;
        float altitudeFactor = Mth.clamp((float) ((10.0D - depthBelowSea) / 10.0D), 0.0F, 1.0F);
        return Math.max(skyFactor, altitudeFactor * 0.72F);
    }

    private static int stochasticCount(float expected, RandomSource rng) {
        if (expected <= 0.0F) return 0;
        int whole = (int) expected;
        float frac = expected - whole;
        return whole + (rng.nextFloat() < frac ? 1 : 0);
    }

    private ClientForestAtmosphere() {}
}
