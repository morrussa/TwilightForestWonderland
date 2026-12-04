package dev.twilightwonderland.mixin;

import dev.twilightwonderland.combat.naga.*;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import twilightforest.entity.ai.goal.NagaMovementPattern;
import twilightforest.entity.ai.goal.NagaSmashGoal;
import twilightforest.entity.ai.goal.SimplifiedAttackGoal;
import twilightforest.entity.boss.Naga;
import twilightforest.entity.boss.NagaSegment;

import java.util.UUID;

@Mixin(Naga.class)
public abstract class NagaMixin extends Monster implements NagaAccess {
    @Shadow(remap = false) private NagaMovementPattern movementAI;
    @Shadow(remap = false) private int currentSegmentCount;
    @Shadow(remap = false) private NagaSegment[] bodySegments;
    @Shadow(remap = false) private int damageDuringCurrentStun;
    @Shadow(remap = false) private int ticksSinceDamaged;
    @Unique private NagaCombat twilightWonderland$controller;
    @Unique private float twilightWonderland$beforeHealth;
    protected NagaMixin(EntityType<? extends Monster> type, Level level) { super(type, level); }
    @Override public NagaCombat twilightWonderland$combat() {
        if (twilightWonderland$controller == null) twilightWonderland$controller = new NagaCombat((Naga) (Object) this);
        return twilightWonderland$controller;
    }
    @Inject(method = "registerGoals", at = @At("TAIL"))
    private void twilightWonderland$goals(CallbackInfo ci) {
        goalSelector.getAvailableGoals().stream().map(g -> g.getGoal()).filter(g ->
                g instanceof NagaMovementPattern || g instanceof SimplifiedAttackGoal || g instanceof NagaSmashGoal)
                .toList().forEach(goalSelector::removeGoal);
        movementAI = new NagaCombatGoal((Naga) (Object) this);
        goalSelector.addGoal(2, movementAI);
        moveControl = new NagaMoveControl((Naga) (Object) this);
    }
    @Inject(method = "setSegmentsPerHealth", at = @At("HEAD"), cancellable = true, remap = false)
    private void twilightWonderland$segments(CallbackInfo ci) {
        if (isDeadOrDying()) return;
        ci.cancel();
        int next = twilightWonderland$combat().count();
        for (int i = 0; i < bodySegments.length; i++) {
            if (i < next && (i >= currentSegmentCount || bodySegments[i].getBbWidth() == 0)) bodySegments[i].activate();
            else if (i >= next) bodySegments[i].deactivate();
        }
        currentSegmentCount = next;
        var speed = getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null) speed.removeModifier(UUID.fromString("1fe84ad2-3b63-4922-ade7-546aae84a9e1"));
    }
    @Inject(method = "moveSegments", at = @At("HEAD"), cancellable = true, remap = false)
    private void twilightWonderland$body(CallbackInfo ci) {
        if (isDeadOrDying()) return;
        ci.cancel();
        for (NagaSegment part : bodySegments) part.tick();
        twilightWonderland$combat().updateBody();
    }
    @Inject(method = "customServerAiStep", at = @At("HEAD"))
    private void twilightWonderland$protectRecovery(CallbackInfo ci) {
        damageDuringCurrentStun = 0;
        if (getTarget() != null) ticksSinceDamaged = 0;
    }
    @Redirect(method = "customServerAiStep", at = @At(value = "INVOKE",
            target = "Ltwilightforest/entity/boss/Naga;isPathFinding()Z"))
    private boolean twilightWonderland$keepNavigationWaypoints(Naga naga) {
        // Vanilla navigation already advances reached nodes. TF's extra width*4 loop
        // skips corners up to 16 blocks away with our enlarged locomotion box.
        return false;
    }
    @Inject(method = "doHurtTarget", at = @At("HEAD"), cancellable = true)
    private void twilightWonderland$noLegacyContact(Entity target, CallbackInfoReturnable<Boolean> cir) { cir.setReturnValue(false); }
    @Inject(method = "shouldDestroyAllBlocks", at = @At("HEAD"), cancellable = true, remap = false)
    private void twilightWonderland$noAttackGrief(CallbackInfoReturnable<Boolean> cir) { cir.setReturnValue(false); }
    @Inject(method = "isMobWithinHomeArea", at = @At("HEAD"), cancellable = true, remap = false)
    private void twilightWonderland$airspace(Entity entity, CallbackInfoReturnable<Boolean> cir) {
        Naga naga = (Naga) (Object) this;
        if (!naga.isRestrictionPointValid(level().dimension())) return;
        var home = naga.getRestrictionPoint().pos();
        var pos = entity.blockPosition();
        cir.setReturnValue(Math.abs(pos.getX() - home.getX()) <= 46 && Math.abs(pos.getZ() - home.getZ()) <= 46
                && pos.getY() >= home.getY() - 7 && pos.getY() <= home.getY() + 48);
    }
    @Inject(method = "hurt", at = @At("HEAD"), cancellable = true)
    private void twilightWonderland$beforeHit(DamageSource source, float amount, CallbackInfoReturnable<Boolean> cir) {
        twilightWonderland$beforeHealth = getHealth();
        if (twilightWonderland$combat().underground() && !twilightWonderland$combat().bodyDamage()
                && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY))
            cir.setReturnValue(false);
    }
    @Inject(method = "hurt", at = @At("RETURN"))
    private void twilightWonderland$headHit(DamageSource source, float amount, CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValueZ()) twilightWonderland$combat().onHeadDamage(Math.max(0, twilightWonderland$beforeHealth - getHealth()));
    }
    @Inject(method = "startSeenByPlayer", at = @At("TAIL"))
    private void twilightWonderland$tracking(ServerPlayer player, CallbackInfo ci) { NagaNetwork.send(player, (Naga) (Object) this); }
    @Inject(method = "addAdditionalSaveData", at = @At("TAIL"))
    private void twilightWonderland$saveTail(CompoundTag tag, CallbackInfo ci) { twilightWonderland$combat().saveTail(tag); }
    @Inject(method = "readAdditionalSaveData", at = @At("TAIL"))
    private void twilightWonderland$loadTail(CompoundTag tag, CallbackInfo ci) { twilightWonderland$combat().loadTail(tag); }
    @Inject(method = "die", at = @At("HEAD"))
    private void twilightWonderland$death(DamageSource source, CallbackInfo ci) { twilightWonderland$combat().cleanUp(); }
    @Inject(method = "remove", at = @At("HEAD"))
    private void twilightWonderland$removed(RemovalReason reason, CallbackInfo ci) { twilightWonderland$combat().cleanUp(); }
    @Override public void positionRider(Entity passenger, Entity.MoveFunction callback) {
        var combat=twilightWonderland$combat();
        if(combat.action().burrow()&&combat.hasPose()){
            var mouth=combat.mouthPosition(passenger,0);
            callback.accept(passenger,mouth.x,mouth.y,mouth.z);
        } else super.positionRider(passenger,callback);
    }
    @Override protected void removePassenger(Entity passenger) {
        super.removePassenger(passenger);
        twilightWonderland$combat().passengerReleased(passenger);
    }
    @Override public boolean canRiderInteract() { return true; }
    @Override public void travel(Vec3 input) {
        var combat=twilightWonderland$combat();
        if (!level().isClientSide && isAlive() && combat.action().burrow()) {
            // Burrow root movement already happened in Entity.move. Do not integrate it twice.
            setDeltaMovement(Vec3.ZERO);
        } else super.travel(input);
    }
}
