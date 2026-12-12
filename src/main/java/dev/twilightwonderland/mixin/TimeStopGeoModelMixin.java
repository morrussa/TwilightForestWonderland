package dev.twilightwonderland.mixin;

import dev.twilightwonderland.client.timestop.ClientTimeStopState;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import software.bernie.geckolib.animatable.GeoReplacedEntity;
import software.bernie.geckolib.constant.DataTickets;
import software.bernie.geckolib.core.animatable.GeoAnimatable;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.AnimationState;
import software.bernie.geckolib.model.GeoModel;

/**
 * Pins GeckoLib 4's per-instance animation clock to its last frozen timestamp while the
 * rendered entity is inside an active Time Stop sphere. Eliminates both 20 Hz frame-time
 * jitter and wall-clock animation drift without breaking shared GeoModel rendering across
 * frozen and unfrozen entities of the same type.
 */
@Mixin(value = GeoModel.class, remap = false)
public abstract class TimeStopGeoModelMixin<T extends GeoAnimatable> {

    @Inject(method = "handleAnimations", at = @At("HEAD"), remap = false)
    private void twilightWonderland$freezeGeoAnimations(T animatable, long instanceId,
                                                        AnimationState<T> animationState, CallbackInfo ci) {
        if (animatable == null || animationState == null) return;
        Entity entity = animatable instanceof Entity direct
                ? direct
                : animationState.getData(DataTickets.ENTITY);
        if (entity == null || !ClientTimeStopState.isEntityFrozen(entity)) return;

        var cache = animatable.getAnimatableInstanceCache();
        if (cache == null) return;
        AnimatableManager<?> manager = cache.getManagerForId(instanceId);
        if (manager == null || manager.isFirstTick()) return;

        double lastUpdate = manager.getLastUpdateTime();
        double pinnedTick = (animatable instanceof Entity || animatable instanceof GeoReplacedEntity)
                ? lastUpdate - Minecraft.getInstance().getFrameTime()
                : lastUpdate + manager.getFirstTickTime();
        animationState.setData(DataTickets.TICK, pinnedTick);
    }
}
