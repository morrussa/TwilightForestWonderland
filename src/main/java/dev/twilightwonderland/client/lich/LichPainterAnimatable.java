package dev.twilightwonderland.client.lich;

import dev.twilightwonderland.cognitive.LichCognitivePerception;
import software.bernie.geckolib.core.animatable.GeoAnimatable;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.Animation;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;
import software.bernie.geckolib.util.RenderUtils;

/**
 * Lightweight client-only {@link GeoAnimatable} proxy that drives the Lich's human Painter form
 * without spawning any extra server entity, AI, or hitbox.
 */
public final class LichPainterAnimatable implements GeoAnimatable {
    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
    private String currentClip = LichCognitivePerception.ANIM_IDLE;
    private boolean hideBrush = true;
    private float renderAlpha = 1.0F;

    public void configure(String clip, boolean hideBrush, float alpha) {
        if (!clip.equals(this.currentClip)) {
            this.currentClip = clip;
            cache.getManagerForId(0L).getAnimationControllers().values()
                    .forEach(AnimationController::forceAnimationReset);
        }
        this.hideBrush = hideBrush;
        this.renderAlpha = alpha;
    }

    public boolean hideBrush() {
        return hideBrush;
    }

    public float renderAlpha() {
        return renderAlpha;
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        // The entire glimpse lasts three ticks; start directly in the gaze pose.
        controllers.add(new AnimationController<>(this, "painter_main", 0, state -> {
            String clip = this.currentClip;
            boolean hold = clip.equals(LichCognitivePerception.ANIM_SIDE_GLANCE)
                    || clip.equals(LichCognitivePerception.ANIM_STAGGER_KNEEL)
                    || clip.equals(LichCognitivePerception.ANIM_DEATH_KNEEL);
            if (hold) {
                return state.setAndContinue(RawAnimation.begin().then(clip, Animation.LoopType.HOLD_ON_LAST_FRAME));
            }
            return state.setAndContinue(RawAnimation.begin().thenLoop(clip));
        }));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return cache;
    }

    @Override
    public double getTick(Object animatable) {
        return RenderUtils.getCurrentTick();
    }
}
