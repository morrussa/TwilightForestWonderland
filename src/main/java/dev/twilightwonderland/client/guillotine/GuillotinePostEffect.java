package dev.twilightwonderland.client.guillotine;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.config.WonderlandClientConfig;
import dev.twilightwonderland.mixin.PostChainAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.EffectInstance;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.client.renderer.PostPass;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Private, self-contained GPU post-processing pipeline for first-person cutscenes
 * (separable Gaussian lens defocus, radial chromatic aberration, drifting double-vision,
 * dark-fairytale desaturation, and smooth optical vignette).
 *
 * Never mutates {@code GameRenderer.postEffect}, lazily allocates only while a cutscene is
 * active, respects {@link WonderlandClientConfig#CINEMATIC_POST_PROCESSING}, and degrades
 * cleanly to the 2D veil fallback if any shaderpack or driver rejects it.
 */
public final class GuillotinePostEffect {
    private static final Logger LOGGER = LoggerFactory.getLogger(GuillotinePostEffect.class);
    private static final ResourceLocation SHADER_ID =
            new ResourceLocation(TwilightWonderland.MOD_ID, "shaders/post/guillotine_dream.json");

    private static PostChain chain;
    private static int chainWidth = -1;
    private static int chainHeight = -1;
    private static boolean failed = false;
    private static boolean irisChecked = false;
    private static java.lang.reflect.Method irisGetInstance;
    private static java.lang.reflect.Method irisIsShaderPackInUse;

    private GuillotinePostEffect() {}

    /**
     * Detects active Iris / Oculus shaderpacks via soft reflection so cutscenes cleanly fall back
     * to the shader-safe 2D overlay instead of risking framebuffer or depth glitches.
     */
    private static boolean isThirdPartyShaderPackActive() {
        if (!irisChecked) {
            irisChecked = true;
            try {
                Class<?> api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
                irisGetInstance = api.getMethod("getInstance");
                irisIsShaderPackInUse = api.getMethod("isShaderPackInUse");
            } catch (Throwable ignored) {
                irisGetInstance = null;
                irisIsShaderPackInUse = null;
            }
        }
        if (irisGetInstance == null || irisIsShaderPackInUse == null) return false;
        try {
            Object instance = irisGetInstance.invoke(null);
            return instance != null && Boolean.TRUE.equals(irisIsShaderPackInUse.invoke(instance));
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * Runs the GPU dream-blur post-processing chain directly over the main framebuffer.
     *
     * @return {@code true} if the GPU shader ran cleanly this frame; {@code false} if disabled,
     *         a third-party shaderpack (Iris/Oculus) is active, or unavailable (caller falls back to 2D overlay).
     */
    public static boolean apply(Minecraft mc, float blurStrength, float sceneTime, boolean isWakeUp, float partialTick) {
        if (failed || !WonderlandClientConfig.cinematicPostProcessingEnabled() || isThirdPartyShaderPackActive()) {
            release();
            return false;
        }
        float intensity = WonderlandClientConfig.cinematicBlurIntensity();
        if (intensity <= 0.01F || blurStrength <= 0.01F) {
            return false;
        }

        RenderTarget main = mc.getMainRenderTarget();
        if (main == null || main.width <= 0 || main.height <= 0) {
            return false;
        }

        if (!ensureLoaded(mc, main)) {
            return false;
        }

        float eff = Mth.clamp(blurStrength * intensity, 0.0F, 1.5F);
        // Separable Gaussian blur radius in texels (rich cinema defocus without turning to total soup)
        float radius = Mth.clamp(eff * (isWakeUp ? 11.5F : 9.5F), 0.0F, 15.0F);
        float chroma = Mth.clamp(eff * (isWakeUp ? 0.25F : 0.68F), 0.0F, 1.15F);
        float doubleVision = Mth.clamp(eff * (isWakeUp ? 0.28F : 0.85F), 0.0F, 1.15F);
        float desat = Mth.clamp(eff * (isWakeUp ? 0.14F : 0.36F), 0.0F, 0.55F);
        float vignette = Mth.clamp(eff * (isWakeUp ? 0.42F : 0.82F), 0.0F, 1.0F);

        RenderSystem.backupProjectionMatrix();
        try {
            for (PostPass pass : ((PostChainAccessor) chain).twilightWonderland$getPasses()) {
                EffectInstance effect = pass.getEffect();
                setUniform(effect, "Radius", radius);
                setUniform(effect, "ChromaStrength", chroma);
                setUniform(effect, "DoubleVision", doubleVision);
                setUniform(effect, "Desaturation", desat);
                setUniform(effect, "VignetteStrength", vignette);
                setUniform(effect, "SceneTime", sceneTime);
            }

            RenderSystem.disableBlend();
            RenderSystem.disableDepthTest();
            RenderSystem.resetTextureMatrix();
            chain.process(partialTick);
            main.bindWrite(false);
            RenderSystem.viewport(0, 0, mc.getWindow().getWidth(), mc.getWindow().getHeight());
            return true;
        } catch (Throwable t) {
            LOGGER.warn("Disabling cinematic GPU post-processing due to runtime error; falling back to 2D overlay.", t);
            failed = true;
            release();
            main.bindWrite(false);
            RenderSystem.viewport(0, 0, mc.getWindow().getWidth(), mc.getWindow().getHeight());
            return false;
        } finally {
            RenderSystem.restoreProjectionMatrix();
        }
    }

    private static boolean ensureLoaded(Minecraft mc, RenderTarget main) {
        if (chain == null) {
            try {
                chain = new PostChain(mc.getTextureManager(), mc.getResourceManager(), main, SHADER_ID);
                chainWidth = main.width;
                chainHeight = main.height;
                chain.resize(chainWidth, chainHeight);
            } catch (Throwable t) {
                LOGGER.warn("Failed to load cinematic post-processing shader {}; falling back to 2D overlay.", SHADER_ID, t);
                failed = true;
                release();
                return false;
            }
        } else if (chainWidth != main.width || chainHeight != main.height) {
            chainWidth = main.width;
            chainHeight = main.height;
            chain.resize(chainWidth, chainHeight);
        }
        return true;
    }

    private static void setUniform(EffectInstance effect, String name, float value) {
        var uniform = effect.getUniform(name);
        if (uniform != null) {
            uniform.set(value);
        }
    }

    /** Releases offscreen FBOs when the cutscene ends or resources reload. */
    public static void release() {
        if (chain != null) {
            try {
                chain.close();
            } catch (Throwable ignored) {
            }
            chain = null;
            chainWidth = -1;
            chainHeight = -1;
        }
    }

    /** Clears previous error latch (e.g., on F3+T resource reload) so shaders can retry cleanly. */
    public static void onResourceReload() {
        release();
        failed = false;
    }
}
