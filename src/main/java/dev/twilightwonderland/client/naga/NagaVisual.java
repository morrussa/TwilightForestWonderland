package dev.twilightwonderland.client.naga;

import dev.twilightwonderland.combat.naga.NagaAccess;
import dev.twilightwonderland.combat.naga.NagaAction;
import net.minecraft.world.entity.EntityType;
import software.bernie.geckolib.animatable.GeoReplacedEntity;
import software.bernie.geckolib.constant.DataTickets;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animatable.instance.SingletonAnimatableInstanceCache;
import software.bernie.geckolib.core.animatable.model.CoreGeoBone;
import software.bernie.geckolib.core.animatable.model.CoreGeoModel;
import software.bernie.geckolib.core.animation.*;
import software.bernie.geckolib.core.object.PlayState;
import software.bernie.geckolib.core.state.BoneSnapshot;
import twilightforest.entity.boss.Naga;
import twilightforest.init.TFEntities;

import java.util.Map;

/** GeckoLib's supported replacement-entity path; the Twilight Forest entity stays intact. */
public final class NagaVisual implements GeoReplacedEntity {
    private AnimatableInstanceCache cache = new SingletonAnimatableInstanceCache(this);

    @Override public EntityType<?> getReplacingEntityType() { return TFEntities.NAGA.get(); }
    @Override public AnimatableInstanceCache getAnimatableInstanceCache() { return cache; }
    public void clearInstances() { cache = new SingletonAnimatableInstanceCache(this); }

    @Override public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new CombatController(this));
    }

    /**
     * Controllers are per entity. Seek the JSON animation with the same age as the server,
     * including when the entity becomes visible halfway through an attack.
     */
    private static final class CombatController extends AnimationController<NagaVisual> {
        private NagaAction lastAction;
        private int lastAge = -1;
        private double authoritativeTick;

        private CombatController(NagaVisual visual) {
            super(visual, "combat", 4, state -> PlayState.CONTINUE);
        }

        @Override
        public void process(CoreGeoModel<NagaVisual> model, AnimationState<NagaVisual> state,
                            Map<String, CoreGeoBone> bones, Map<String, BoneSnapshot> snapshots,
                            double seekTime, boolean crashWhenCantFindBone) {
            if (!(state.getData(DataTickets.ENTITY) instanceof Naga naga)) return;
            var combat = ((NagaAccess) naga).twilightWonderland$combat();
            NagaAction action = naga.isDeadOrDying() ? NagaAction.STAGGER : combat.renderAction(state.getPartialTick());
            double displayedAge=naga.isDeadOrDying()?naga.deathTime+state.getPartialTick():combat.renderAge(state.getPartialTick());
            int age = (int)displayedAge;
            if (action != lastAction || age < lastAge) {
                forceAnimationReset();
                setAnimation(action == NagaAction.IDLE
                        ? RawAnimation.begin().thenLoop("animation.naga.idle")
                        : RawAnimation.begin().thenPlayAndHold(action.burrow()
                        ? "animation.naga.dig" : "animation.naga." + action.clip));
                lastAction = action;
            }
            lastAge = age;
            authoritativeTick = action == NagaAction.IDLE
                    ? (naga.tickCount + state.getPartialTick()) % 90
                    : Math.min(displayedAge, action.burrow()
                        ? dev.twilightwonderland.combat.naga.NagaBurrow.LOCK-0.001 : action.duration - 0.001);
            super.process(model, state, bones, snapshots, seekTime, crashWhenCantFindBone);
        }

        @Override protected double adjustTick(double tick) {
            double bootstrap = super.adjustTick(tick);
            // Preserve GeckoLib's initial queue/transition setup before seeking the active clip.
            return getAnimationState() == State.RUNNING ? authoritativeTick : bootstrap;
        }
    }
}
