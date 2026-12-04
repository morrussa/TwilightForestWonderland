package dev.twilightwonderland.client.naga;

import net.minecraft.world.entity.EntityType;
import software.bernie.geckolib.animatable.GeoReplacedEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animatable.instance.SingletonAnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import twilightforest.init.TFEntities;

/** GeckoLib supplies geometry. The same authoritative pose clock also owns jaw motion. */
public final class NagaVisual implements GeoReplacedEntity {
    private final AnimatableInstanceCache cache = new SingletonAnimatableInstanceCache(this);
    @Override public EntityType<?> getReplacingEntityType() { return TFEntities.NAGA.get(); }
    @Override public AnimatableInstanceCache getAnimatableInstanceCache() { return cache; }
    @Override public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {}
}
