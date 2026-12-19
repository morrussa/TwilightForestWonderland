package dev.twilightwonderland.dealer;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.companion.CompanionNetwork;
import dev.twilightwonderland.item.WonderlandItems;
import dev.twilightwonderland.lake.WonderlandLakeContent;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.BossEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * Standing combat mini-boss form of the Devil's Roulette Dealer ({@code twilight_wonderland:dealer_boss}).
 * Emerges directly after the 6.5-second glove-removal {@link Roulette.Scene#AWAKEN} sequence.
 */
public class DealerBoss extends Monster implements GeoEntity {
    private static final int LEASH_DESPAWN_TICKS = 300;
    private static final int DEATH_ANIMATION_TICKS = 56;

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
    private final ServerBossEvent bossBar = new ServerBossEvent(
            Dealer.text("boss.phase1", 6), BossEvent.BossBarColor.YELLOW, BossEvent.BossBarOverlay.NOTCHED_6);

    private DealerBossCombat combat;
    @Nullable private UUID contractPlayerUuid;
    private int ticksWithoutTarget;
    private int deathTicksCustom;
    private boolean applyingResonance;
    private boolean settled;
    private DealerBossAction lastClientAction = DealerBossAction.IDLE;
    private int lastClientSequence = -1;

    public DealerBoss(EntityType<? extends DealerBoss> type, Level level) {
        super(type, level);
        this.xpReward = 0; // Awarded directly in settleVictory()
        this.setMaxUpStep(1.1F);
    }

    public static AttributeSupplier.Builder attributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, DealerBossCombat.MAX_HEALTH)
                .add(Attributes.ATTACK_DAMAGE, DealerBossCombat.BASE_ATTACK_DAMAGE)
                .add(Attributes.ARMOR, DealerBossCombat.BASE_ARMOR)
                .add(Attributes.ARMOR_TOUGHNESS, DealerBossCombat.BASE_ARMOR_TOUGHNESS)
                .add(Attributes.KNOCKBACK_RESISTANCE, 0.75D)
                .add(Attributes.MOVEMENT_SPEED, 0.30D)
                .add(Attributes.FOLLOW_RANGE, 48.0D);
    }

    public DealerBossCombat combat() {
        if (combat == null) combat = new DealerBossCombat(this);
        return combat;
    }

    public void bindContractPlayer(ServerPlayer player) {
        this.contractPlayerUuid = player.getUUID();
        this.setTarget(player);
        combat().startEmerge();
    }

    @Override protected float getStandingEyeHeight(Pose pose, EntityDimensions dimensions) { return 2.05F; }
    @Override public boolean removeWhenFarAway(double distance) { return false; }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        targetSelector.addGoal(1, new HurtByTargetGoal(this));
        targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true));
    }

    @Override
    public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel sl)) return;

        // Check if bound player died -> gracious parting taunt + timed debt + vanish so we don't spawn-camp
        if (contractPlayerUuid != null && !isDeadOrDying()) {
            Entity bound = sl.getPlayerByUUID(contractPlayerUuid);
            if (bound instanceof ServerPlayer sp && !sp.isAlive()) {
                settlePlayerDefeat(sp);
                return;
            }
        }

        DealerBossCombat c = combat();
        c.tickServer();

        if (!isDeadOrDying()) {
            if (getTarget() != null && c.validTarget(getTarget())) {
                ticksWithoutTarget = 0;
            } else {
                ticksWithoutTarget++;
                if (ticksWithoutTarget >= LEASH_DESPAWN_TICKS) {
                    if (contractPlayerUuid != null && sl.getPlayerByUUID(contractPlayerUuid) instanceof ServerPlayer sp) {
                        settlePlayerDefeat(sp);
                    } else {
                        vanishInSmoke(sl);
                    }
                    return;
                }
            }
        }
        updateBossBar(c);
    }

    @Override
    protected void tickDeath() {
        deathTicksCustom++;
        if (level() instanceof ServerLevel sl) {
            // t=0.60s (12t): revolver clatters onto the floor
            if (deathTicksCustom == 12) {
                sl.playSound(null, getX(), getY(), getZ(), SoundEvents.CHAIN_STEP, SoundSource.HOSTILE, 0.85F, 1.35F);
                sl.sendParticles(ParticleTypes.SMOKE, getX(), getY() + 0.4, getZ(), 8, 0.25, 0.1, 0.25, 0.02);
            }
            // t=1.45s (29t): gentleman's curtain-call hat sweep & approving chord
            if (deathTicksCustom == 29) {
                sl.playSound(null, getX(), getY(), getZ(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.HOSTILE, 0.75F, 0.92F);
                sl.sendParticles(ParticleTypes.END_ROD, getX(), getY() + 1.5, getZ(), 14, 0.45, 0.45, 0.45, 0.04);
            }
            if (deathTicksCustom % 4 == 0) {
                double rise = 0.7 + (deathTicksCustom / (double) DEATH_ANIMATION_TICKS) * 0.9;
                sl.sendParticles(ParticleTypes.ASH, getX(), getY() + rise, getZ(), 10, 0.38, 0.65, 0.38, 0.03);
                sl.sendParticles(ParticleTypes.SMOKE, getX(), getY() + 0.8, getZ(), 5, 0.32, 0.45, 0.32, 0.02);
            }
        }
        if (deathTicksCustom >= DEATH_ANIMATION_TICKS && !level().isClientSide) {
            if (level() instanceof ServerLevel sl) {
                vanishInSmoke(sl);
            } else {
                remove(RemovalReason.KILLED);
            }
        }
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (level().isClientSide || isDeadOrDying()) return false;
        boolean bypass = source.is(DamageTypeTags.BYPASSES_INVULNERABILITY);
        DealerBossCombat c = combat();
        float effective = DealerBossCombat.computeEffectiveDamage(amount, c.action(), bypass, applyingResonance);
        if (effective <= 0.0F) return false;
        boolean ok = super.hurt(source, effective);
        if (ok) {
            c.onDamageTaken(effective, applyingResonance);
        }
        return ok;
    }

    public void onDeflectedTrumpCardHit(DealerCardProjectile card, @Nullable Entity deflector) {
        if (level().isClientSide || isDeadOrDying()) return;
        applyingResonance = true;
        try {
            DamageSource src = deflector instanceof LivingEntity l
                    ? damageSources().indirectMagic(card, l)
                    : damageSources().magic();
            hurt(src, DealerBossCombat.TRUMP_CARD_RESONANCE_DAMAGE);
        } finally {
            applyingResonance = false;
        }
        combat().onDeflectedTrumpCardHit(card);
        if (level() instanceof ServerLevel sl) {
            sl.sendParticles(ParticleTypes.ENCHANTED_HIT, getX(), getY() + 1.4, getZ(), 20, 0.45, 0.45, 0.45, 0.14);
        }
    }

    public void onPerfectShieldParry(Player player) {
        if (!level().isClientSide) combat().onPerfectShieldParry();
    }

    void applyBackfireDamage(float amount) {
        if (level().isClientSide || isDeadOrDying()) return;
        applyingResonance = true;
        try {
            hurt(damageSources().magic(), amount);
        } finally {
            applyingResonance = false;
        }
    }

    @Override
    public void die(DamageSource source) {
        super.die(source);
        if (level().isClientSide || settled) return;
        settled = true;
        ServerPlayer victor = null;
        if (source.getEntity() instanceof ServerPlayer sp) victor = sp;
        else if (getKillCredit() instanceof ServerPlayer sp) victor = sp;
        else if (contractPlayerUuid != null && level() instanceof ServerLevel sl
                && sl.getPlayerByUUID(contractPlayerUuid) instanceof ServerPlayer sp) victor = sp;
        settleVictory(victor);
    }

    private void settleVictory(@Nullable ServerPlayer victor) {
        if (victor != null) {
            Dealer.clearDebt(victor);
            giveOrDrop(victor, new ItemStack(WonderlandItems.REVOLVER.get()));
            giveOrDrop(victor, new ItemStack(WonderlandItems.STANDARD_CARTRIDGE.get(), 6));
            giveOrDrop(victor, new ItemStack(WonderlandLakeContent.BRINE_CARTRIDGE.get(), 6));
            victor.giveExperiencePoints(180);
            var adv = victor.server.getAdvancements()
                    .getAdvancement(ResourceLocation.fromNamespaceAndPath(TwilightWonderland.MOD_ID, "lost_and_found"));
            if (adv != null) victor.getAdvancements().award(adv, "won");
            CompanionNetwork.sendRabbitWhisper(victor, CompanionNetwork.DialogueSpeaker.INNER_VOICE,
                    Dealer.text("boss.victory_line"));
        } else if (level() instanceof ServerLevel) {
            spawnAtLocation(new ItemStack(WonderlandItems.REVOLVER.get()));
            spawnAtLocation(new ItemStack(WonderlandItems.STANDARD_CARTRIDGE.get(), 6));
            spawnAtLocation(new ItemStack(WonderlandLakeContent.BRINE_CARTRIDGE.get(), 6));
        }
        level().playSound(null, getX(), getY(), getZ(), SoundEvents.AMETHYST_BLOCK_CHIME,
                SoundSource.HOSTILE, 0.9F, 0.72F);
    }

    private void settlePlayerDefeat(ServerPlayer sp) {
        if (settled) return;
        settled = true;
        Dealer.setDebt(sp, 180);
        CompanionNetwork.sendRabbitWhisper(sp, CompanionNetwork.DialogueSpeaker.INNER_VOICE,
                Dealer.text("boss.defeat_line"));
        if (level() instanceof ServerLevel sl) vanishInSmoke(sl);
        else discard();
    }

    private void vanishInSmoke(ServerLevel sl) {
        sl.sendParticles(ParticleTypes.LARGE_SMOKE, getX(), getY() + 1.2, getZ(), 32, 0.45, 0.75, 0.45, 0.03);
        sl.sendParticles(ParticleTypes.ASH, getX(), getY() + 1.2, getZ(), 24, 0.5, 0.7, 0.5, 0.04);
        sl.playSound(null, getX(), getY(), getZ(), SoundEvents.FIRE_EXTINGUISH, SoundSource.HOSTILE, 0.75F, 0.7F);
        discard();
    }

    private static void giveOrDrop(ServerPlayer player, ItemStack stack) {
        if (!player.addItem(stack)) {
            var drop = player.drop(stack, false);
            if (drop != null) drop.setTarget(player.getUUID());
        }
    }

    private void updateBossBar(DealerBossCombat c) {
        bossBar.setProgress(Math.max(0.0F, Math.min(1.0F, getHealth() / Math.max(1.0F, getMaxHealth()))));
        if (c.phase() >= 2) {
            bossBar.setColor(BossEvent.BossBarColor.RED);
            bossBar.setOverlay(BossEvent.BossBarOverlay.NOTCHED_6);
            bossBar.setName(Dealer.text("boss.phase2", c.remainingChambers()));
        } else {
            bossBar.setColor(BossEvent.BossBarColor.YELLOW);
            bossBar.setOverlay(BossEvent.BossBarOverlay.NOTCHED_6);
            bossBar.setName(Dealer.text("boss.phase1", c.remainingChambers()));
        }
    }

    @Override
    public void startSeenByPlayer(ServerPlayer player) {
        super.startSeenByPlayer(player);
        bossBar.addPlayer(player);
    }

    @Override
    public void stopSeenByPlayer(ServerPlayer player) {
        super.stopSeenByPlayer(player);
        bossBar.removePlayer(player);
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (contractPlayerUuid != null) tag.putUUID("ContractPlayer", contractPlayerUuid);
        tag.putInt("BossPhase", combat().phase());
        tag.putInt("RemainingChambers", combat().remainingChambers());
        tag.putBoolean("Settled", settled);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.hasUUID("ContractPlayer")) contractPlayerUuid = tag.getUUID("ContractPlayer");
        combat().restoreSaved(tag.getInt("BossPhase"), tag.contains("RemainingChambers") ? tag.getInt("RemainingChambers") : 6);
        settled = tag.getBoolean("Settled");
    }

    void onClientActionChanged(DealerBossAction next) {
        // Consumed by GeckoLib controller to reset one-shot clips cleanly
    }

    @Override public AnimatableInstanceCache getAnimatableInstanceCache() { return cache; }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "combat", 0, state -> {
            DealerBossCombat c = combat();
            DealerBossAction act = isDeadOrDying() ? DealerBossAction.DEATH : c.action();
            int seq = c.sequence();
            if (act != lastClientAction || seq != lastClientSequence) {
                if (act != DealerBossAction.IDLE) {
                    state.getController().forceAnimationReset();
                }
                lastClientAction = act;
                lastClientSequence = seq;
            }
            if (act != DealerBossAction.IDLE) {
                return state.setAndContinue(RawAnimation.begin().thenPlayAndHold(act.animationName));
            }
            if (c.isStrafing()) {
                return state.setAndContinue(RawAnimation.begin().thenLoop("animation.dealer_boss.strafe"));
            }
            if (state.isMoving()) {
                return state.setAndContinue(RawAnimation.begin().thenLoop("animation.dealer_boss.walk"));
            }
            return state.setAndContinue(RawAnimation.begin().thenLoop("animation.dealer_boss.idle"));
        }));
    }
}
