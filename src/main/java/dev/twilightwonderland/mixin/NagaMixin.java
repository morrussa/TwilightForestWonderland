package dev.twilightwonderland.mixin;

import dev.twilightwonderland.combat.naga.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import twilightforest.entity.ai.goal.*;
import twilightforest.entity.boss.Naga;
import twilightforest.entity.boss.NagaSegment;
import java.util.UUID;
import java.util.List;
import net.minecraft.server.level.ServerBossEvent;

/** Keep TF's identity, home, loot and progression; replace snake combat ownership. */
@Mixin(Naga.class)
public abstract class NagaMixin extends Monster implements NagaAccess {
    @Shadow(remap = false) private NagaMovementPattern movementAI;
    @Shadow(remap = false) private int currentSegmentCount;
    @Shadow(remap = false) private NagaSegment[] bodySegments;
    @Shadow(remap = false) private int damageDuringCurrentStun;
    @Shadow(remap = false) private int ticksSinceDamaged;
    @Shadow(remap = false) @Final private ServerBossEvent bossInfo;
    @Shadow(remap = false) @Final private List<ServerPlayer> hurtBy;
    @Unique private NagaCombat twilightWonderland$controller;
    @Unique private float twilightWonderland$beforeHealth;
    protected NagaMixin(EntityType<? extends Monster> type, Level level) { super(type, level); }
    @Override public NagaCombat twilightWonderland$combat() {
        if (twilightWonderland$controller == null) twilightWonderland$controller = new NagaCombat((Naga) (Object) this);
        return twilightWonderland$controller;
    }
    @Override public void twilightWonderland$creditPlayer(ServerPlayer player){if(!hurtBy.contains(player))hurtBy.add(player);}
    @Inject(method = "registerAttributes", at = @At("RETURN"), remap = false)
    private static void twilightWonderland$attributes(CallbackInfoReturnable<AttributeSupplier.Builder> cir) {
        cir.getReturnValue().add(Attributes.MAX_HEALTH, NagaCombat.MAX_HEALTH);
    }
    @Inject(method = "finalizeSpawn", at = @At("RETURN"))
    private void twilightWonderland$spawnHealth(ServerLevelAccessor level, DifficultyInstance difficulty,
            MobSpawnType type, SpawnGroupData group, CompoundTag tag, CallbackInfoReturnable<SpawnGroupData> cir) {
        var health = getAttribute(Attributes.MAX_HEALTH);
        if (health != null && twilightWonderland$removeDifficultyHealth(health)) setHealth(getMaxHealth());
    }
    @Unique private static boolean twilightWonderland$removeDifficultyHealth(AttributeInstance health) {
        var boosts = health.getModifiers().stream().filter(mod -> mod.getName().equals("Difficulty Health Boost")
                && mod.getOperation() == AttributeModifier.Operation.ADDITION && (mod.getAmount() == 80 || mod.getAmount() == 130)).toList();
        boosts.forEach(health::removeModifier);
        return !boosts.isEmpty();
    }
    @Unique private void twilightWonderland$migrateHealth(CompoundTag tag) {
        var health = getAttribute(Attributes.MAX_HEALTH);
        if (level().isClientSide || health == null || tag.getBoolean("WonderlandNagaHealthV2") || !tag.contains("Health", Tag.TAG_ANY_NUMERIC)) return;
        var attributes = tag.getList("Attributes", Tag.TAG_COMPOUND);
        boolean savedMax = false;
        for (int i = 0; i < attributes.size(); i++)
            savedMax |= attributes.getCompound(i).getString("Name").equals("minecraft:generic.max_health");
        if (!savedMax) health.setBaseValue(120); // Old unmodified base values were not always serialized.
        float fraction = Math.max(0, Math.min(1, tag.getFloat("Health") / Math.max(1, getMaxHealth())));
        twilightWonderland$removeDifficultyHealth(health);
        health.setBaseValue(NagaCombat.MAX_HEALTH);
        if (!twilightWonderland$combat().dismembered()) setHealth(fraction * getMaxHealth());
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
    @Override public boolean isPushable() {
        return !twilightWonderland$combat().hidden() && super.isPushable();
    }
    @Override public boolean isInvisible() {
        return twilightWonderland$combat().hidden() || super.isInvisible();
    }
    @Override public boolean isPickable() {
        return !twilightWonderland$combat().hidden() && super.isPickable();
    }
    @Override public LivingEntity getControllingPassenger() {
        return null; // The mouth holds riders; it never gives them control of the boss.
    }
    @Override protected boolean canAddPassenger(Entity passenger) {
        return twilightWonderland$combat().air().canCarry(passenger);
    }
    @Override protected void positionRider(Entity passenger,Entity.MoveFunction move) {
        var air=twilightWonderland$combat().air();
        if(air.isCaptured(passenger)&&twilightWonderland$combat().hasPose()){
            Vec3 seat=air.seat(passenger);move.accept(passenger,seat.x,seat.y,seat.z);
        }else super.positionRider(passenger,move);
    }
    @Inject(method="isOtherEntityWithinHomeArea",at=@At("HEAD"),cancellable=true,remap=false)
    private void twilightWonderland$airspace(Entity entity,CallbackInfoReturnable<Boolean> cir){
        Naga naga=(Naga)(Object)this;
        if(naga.isRestrictionPointValid(level().dimension())){
            var home=naga.getRestrictionPoint().pos();
            cir.setReturnValue(Math.abs(entity.getX()-home.getX())<=46&&Math.abs(entity.getZ()-home.getZ())<=46
                    &&entity.getY()>=home.getY()-64&&entity.getY()<=home.getY()+64);
        }
    }
    @Inject(method="isMobWithinHomeArea",at=@At("HEAD"),cancellable=true,remap=false)
    private void twilightWonderland$terrainHeight(Entity entity,CallbackInfoReturnable<Boolean> cir){
        Naga naga=(Naga)(Object)this;
        if(naga.isRestrictionPointValid(level().dimension())){
            var home=naga.getRestrictionPoint().pos();
            cir.setReturnValue(Math.abs(entity.getX()-home.getX())<=46&&Math.abs(entity.getZ()-home.getZ())<=46
                    &&Math.abs(entity.getY()-home.getY())<=64);
        }
    }
    @Redirect(method="customServerAiStep",at=@At(value="INVOKE",target="Ltwilightforest/entity/boss/Naga;getY()D"))
    private double twilightWonderland$allowSlopeDescent(Naga naga){
        return naga.isRestrictionPointValid(naga.level().dimension())?naga.getRestrictionPoint().pos().getY():naga.getY();
    }
    @Inject(method = "setSegmentsPerHealth", at = @At("HEAD"), cancellable = true, remap = false)
    private void twilightWonderland$segments(CallbackInfo ci) {
        if (isDeadOrDying()) return;
        ci.cancel();
        currentSegmentCount = twilightWonderland$combat().count();
        boolean posed = twilightWonderland$combat().hasPose();
        for (int i = 0; i < bodySegments.length; i++) {
            if (twilightWonderland$combat().dismembered()||twilightWonderland$combat().hidden()){if(bodySegments[i].getBbWidth()>0)bodySegments[i].deactivate();}
            else if (posed && i < currentSegmentCount && bodySegments[i].getBbWidth() == 0) bodySegments[i].activate();
            else if (i >= currentSegmentCount && bodySegments[i].getBbWidth() > 0) bodySegments[i].deactivate();
        }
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
    @Inject(method = "customServerAiStep", at = @At("HEAD"),cancellable=true)
    private void twilightWonderland$protectRecovery(CallbackInfo ci) {
        damageDuringCurrentStun = 0;
        if(twilightWonderland$combat().dismembered()){
            ticksSinceDamaged=0;bossInfo.setProgress(twilightWonderland$combat().battleProgress());
            bossInfo.setName(net.minecraft.network.chat.Component.translatable("boss.twilight_wonderland.naga_remnants",
                    twilightWonderland$combat().remainingRemnants()));ci.cancel();return;
        }
        if (getTarget() != null) ticksSinceDamaged = 0;
    }
    @Redirect(method = "customServerAiStep", at = @At(value = "INVOKE", target = "Ltwilightforest/entity/boss/Naga;isPathFinding()Z"))
    private boolean twilightWonderland$keepNavigationWaypoints(Naga naga) { return false; }
    @Inject(method = "doHurtTarget", at = @At("HEAD"), cancellable = true)
    private void twilightWonderland$noLegacyContact(Entity target, CallbackInfoReturnable<Boolean> cir) { cir.setReturnValue(false); }
    @Inject(method = "shouldDestroyAllBlocks", at = @At("HEAD"), cancellable = true, remap = false)
    private void twilightWonderland$noAttackGrief(CallbackInfoReturnable<Boolean> cir) { cir.setReturnValue(false); }
    @Redirect(method = "customServerAiStep", at = @At(value = "INVOKE",
            target = "Lnet/minecraftforge/event/ForgeEventFactory;getMobGriefingEvent(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/Entity;)Z",
            remap = false))
    private boolean twilightWonderland$ownObstructionClearing(Level level, Entity entity) { return false; }
    @Inject(method = "hurt", at = @At("HEAD"),cancellable=true)
    private void twilightWonderland$beforeHit(DamageSource source, float amount, CallbackInfoReturnable<Boolean> cir) {
        var combat = twilightWonderland$combat();
        if(combat.dismembered() || !combat.headExposed() && !combat.bodyDamage() && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)
                || combat.suppressesRetaliation(source)){
            cir.setReturnValue(false);return;
        }
        twilightWonderland$beforeHealth = getHealth();
    }
    @Inject(method = "hurt", at = @At("RETURN"))
    private void twilightWonderland$headHit(DamageSource source, float amount, CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValueZ()) twilightWonderland$combat().onDamage(source, Math.max(0, twilightWonderland$beforeHealth - getHealth()));
    }
    @Inject(method = "startSeenByPlayer", at = @At("TAIL"))
    private void twilightWonderland$tracking(ServerPlayer player, CallbackInfo ci) { NagaNetwork.send(player, (Naga) (Object) this); }
    @Inject(method = "addAdditionalSaveData", at = @At("TAIL"))
    private void twilightWonderland$save(CompoundTag tag, CallbackInfo ci) {
        twilightWonderland$combat().saveTail(tag);
        tag.putBoolean("WonderlandNagaHealthV2", true);
    }
    @Inject(method = "readAdditionalSaveData", at = @At("TAIL"))
    private void twilightWonderland$load(CompoundTag tag, CallbackInfo ci) {
        twilightWonderland$combat().loadTail(tag);
        twilightWonderland$migrateHealth(tag);
    }
    @Inject(method = "die", at = @At("HEAD"),cancellable=true)
    private void twilightWonderland$death(DamageSource source, CallbackInfo ci) {
        if(twilightWonderland$combat().deferDeath(source)){ci.cancel();return;}
        twilightWonderland$combat().cleanUp();
    }
    @Inject(method = "remove", at = @At("HEAD"))
    private void twilightWonderland$removed(RemovalReason reason, CallbackInfo ci) { twilightWonderland$combat().cleanUp(); }
}
