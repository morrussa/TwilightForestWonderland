package dev.twilightwonderland.mixin;

import dev.twilightwonderland.combat.naga.NagaInternalAccess;
import dev.twilightwonderland.combat.naga.WonderlandNaga;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import twilightforest.entity.ai.goal.NagaMovementPattern;
import twilightforest.entity.boss.Naga;
import twilightforest.entity.boss.NagaSegment;

import java.util.List;

/**
 * Minimal private-method/field bridge so {@link WonderlandNaga} can own its segment lifecycle and
 * server AI without altering upstream {@code twilightforest:naga} in any way.
 */
@Mixin(Naga.class)
public abstract class NagaMixin extends Monster implements NagaInternalAccess {
    @Shadow(remap = false) private NagaMovementPattern movementAI;
    @Shadow(remap = false) private int currentSegmentCount;
    @Shadow(remap = false) private NagaSegment[] bodySegments;
    @Shadow(remap = false) private int damageDuringCurrentStun;
    @Shadow(remap = false) private int ticksSinceDamaged;
    @Shadow(remap = false) @Final private ServerBossEvent bossInfo;
    @Shadow(remap = false) @Final private List<ServerPlayer> hurtBy;

    protected NagaMixin(EntityType<? extends Monster> type, Level level) {
        super(type, level);
    }

    @Override public NagaSegment[] twilightWonderland$bodySegments() { return bodySegments; }
    @Override public void twilightWonderland$setCurrentSegmentCount(int count) { currentSegmentCount = count; }
    @Override public void twilightWonderland$setMovementAI(NagaMovementPattern movementAI) { this.movementAI = movementAI; }
    @Override public void twilightWonderland$setDamageDuringCurrentStun(int damage) { damageDuringCurrentStun = damage; }
    @Override public int twilightWonderland$ticksSinceDamaged() { return ticksSinceDamaged; }
    @Override public void twilightWonderland$setTicksSinceDamaged(int ticks) { ticksSinceDamaged = ticks; }
    @Override public ServerBossEvent twilightWonderland$bossInfo() { return bossInfo; }
    @Override public List<ServerPlayer> twilightWonderland$hurtBy() { return hurtBy; }

    @Inject(method = "setSegmentsPerHealth", at = @At("HEAD"), cancellable = true, remap = false)
    private void twilightWonderland$segments(CallbackInfo ci) {
        if ((Object) this instanceof WonderlandNaga wn && !isDeadOrDying()) {
            wn.syncWonderlandSegments();
            ci.cancel();
        }
    }

    @Inject(method = "moveSegments", at = @At("HEAD"), cancellable = true, remap = false)
    private void twilightWonderland$body(CallbackInfo ci) {
        if ((Object) this instanceof WonderlandNaga wn && !isDeadOrDying()) {
            wn.tickWonderlandSegments();
            ci.cancel();
        }
    }

    @Inject(method = "customServerAiStep", at = @At("HEAD"), cancellable = true)
    private void twilightWonderland$serverAi(CallbackInfo ci) {
        if ((Object) this instanceof WonderlandNaga wn) {
            super.customServerAiStep();
            wn.tickWonderlandServerAi();
            ci.cancel();
        }
    }
}
