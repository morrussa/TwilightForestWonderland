package dev.twilightwonderland.companion;

import dev.twilightwonderland.item.WonderlandItems;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.ElderGuardian;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.*;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.Tags;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Set;
import java.util.function.Predicate;

/**
 * TouhouLittleMaid-inspired tactical AI engine for the White Rabbit companion.
 * Supports 4 targeting/behavior strategies (Focus Small, Focus Boss, Balanced, Survival),
 * 2 combat styles (Melee, Ranged with Bow/Crossbow/Trident/spectral clock-needle),
 * offhand shield blocking, backpack auto-eating, strafing/kiting, defensive phase blink,
 * and Pocket Watch tactical anchor positioning.
 */
public final class CompanionAI {
    private static final Set<String> KNOWN_BOSS_PATHS = Set.of(
            "naga", "lich", "minoshroom", "hydra", "knight_phantom",
            "ur_ghast", "alpha_yeti", "snow_queen", "wither", "ender_dragon",
            "warden", "elder_guardian"
    );

    public static boolean isBossEntity(@Nullable LivingEntity entity) {
        if (entity == null) return false;
        if (entity.getType().is(Tags.EntityTypes.BOSSES)) return true;
        if (entity instanceof WitherBoss || entity instanceof EnderDragon
                || entity instanceof ElderGuardian || entity instanceof Warden) {
            return true;
        }
        if (entity.getMaxHealth() >= 80.0F) return true;
        ResourceLocation key = ForgeRegistries.ENTITY_TYPES.getKey(entity.getType());
        if (key != null) {
            String path = key.getPath().toLowerCase(Locale.ROOT);
            if (KNOWN_BOSS_PATHS.contains(path) || path.contains("boss")) {
                return true;
            }
        }
        return false;
    }

    /**
     * Pure deterministic target priority scorer (higher = better target) for unit testing and AI selection.
     */
    public static double scoreTarget(
            boolean isBoss,
            double distSqr,
            float targetMaxHp,
            boolean attackingOwner,
            boolean ownerLastTarget,
            boolean attackingCompanion,
            CompanionTargetStrategy strategy) {
        double dist = Math.sqrt(Math.max(0.0, distSqr));
        double proximity = Math.max(0.0, 26.0 - dist) * 4.5;
        double score = proximity;

        if (attackingOwner) score += 45.0;
        if (ownerLastTarget) score += 35.0;
        if (attackingCompanion) score += 25.0;

        return switch (strategy) {
            case FOCUS_SMALL -> {
                if (isBoss) {
                    yield score - 1000.0;
                }
                double smallBonus = Math.max(0.0, 60.0 - targetMaxHp) * 1.4;
                yield score + 500.0 + smallBonus;
            }
            case FOCUS_BOSS -> {
                if (isBoss) {
                    yield score + 1200.0 + Math.min(300.0, targetMaxHp * 0.5);
                }
                yield score - 120.0;
            }
            case BALANCED -> score + (isBoss && ownerLastTarget ? 40.0 : 0.0);
            case SURVIVAL -> {
                // Prefer safer, non-swarmed targets and immediate threats to self/owner; avoid diving bosses
                double safePenalty = isBoss ? -220.0 : 0.0;
                double closeThreat = dist < 5.0 ? 55.0 : 0.0;
                yield score + safePenalty + closeThreat;
            }
        };
    }

    /**
     * Pure survival check: should the companion disengage/kite away right now?
     */
    public static boolean shouldRetreatForSurvival(
            CompanionTargetStrategy strategy,
            float healthRatio,
            int nearbyEnemies,
            boolean nearestIsBoss,
            double nearestDist) {
        if (strategy != CompanionTargetStrategy.SURVIVAL) {
            // Even in non-survival strategies, back off briefly if critically low HP and surrounded
            return healthRatio < 0.25F && nearbyEnemies >= 2 && nearestDist < 4.5;
        }
        if (healthRatio < 0.65F) return true;
        if (nearbyEnemies >= 2 && nearestDist < 5.5) return true;
        return nearestIsBoss && nearestDist < 6.5;
    }

    public static void tickAuxiliarySurvival(WonderlandCompanion companion, ServerPlayer owner) {
        // Auto-eat food from backpack when hurt
        tryAutoEatFromBackpack(companion, owner);

        // Defensive phase blink in SURVIVAL mode when critically low HP
        CompanionTargetStrategy strategy = companion.targetStrategy();
        float hpRatio = companion.getHealth() / Math.max(1.0F, companion.getMaxHealth());
        if (strategy == CompanionTargetStrategy.SURVIVAL && hpRatio < 0.38F
                && !companion.seated() && companion.activeAnchorPos() == null
                && !companion.tactics().isRegrouping(companion, owner)
                && companion.defensiveBlinkCooldown() <= 0
                && (companion.hurtTime > 0 || countNearbyHostiles(companion, owner) > 0)) {
            tryDefensiveBlink(companion, owner);
        }
    }

    public static void tickCombatTask(
            WonderlandCompanion companion,
            ServerPlayer owner,
            boolean proactiveHunt,
            boolean allowMovement) {
        CompanionTargetStrategy strategy = companion.targetStrategy();
        CompanionCombatStyle style = companion.combatStyle();
        CompanionTactics tactics = companion.tactics();
        Vec3 anchor = companion.activeAnchorPos();
        LivingEntity focus = CompanionOrders.activeFocus(companion, owner);
        double leash = anchor != null ? (style == CompanionCombatStyle.RANGED ? 3.5 : 7.0)
                : focus != null ? 26.0 : 11.0;
        Vec3 home = anchor != null ? anchor : owner.position();
        if (allowMovement && (tactics.isRegrouping(companion, owner)
                || companion.position().distanceToSqr(home) > leash * leash)) {
            if (companion.getTarget() != null) {
                if (anchor == null && focus == null) tactics.regroup(companion, owner);
                companion.engage(null);
            }
            moveTowardRestPoint(companion, owner, anchor, 3.2, 7.0);
            return;
        }

        LivingEntity threat = focus != null ? focus : findBestThreat(companion, owner, proactiveHunt);
        companion.engage(threat);
        if (threat == null) {
            if (allowMovement) {
                moveTowardRestPoint(companion, owner, anchor, 3.4, 7.5);
            } else if (companion.distanceToSqr(owner) <= 10 * 10) {
                companion.getLookControl().setLookAt(owner, 25.0F, 25.0F);
            }
            return;
        }

        companion.getLookControl().setLookAt(threat, 35.0F, 35.0F);
        double dist = companion.distanceTo(threat);
        float hpRatio = companion.getHealth() / Math.max(1.0F, companion.getMaxHealth());
        int nearbyEnemies = strategy == CompanionTargetStrategy.SURVIVAL || hpRatio < 0.25F
                ? countNearbyHostiles(companion, owner) : 0;
        boolean retreat = shouldRetreatForSurvival(strategy, hpRatio, nearbyEnemies, isBossEntity(threat), dist);
        updateShieldBlocking(companion, dist, retreat || style == CompanionCombatStyle.MELEE);

        if (retreat && allowMovement) {
            tactics.clearApproach();
            tryRetreat(companion, owner, threat, home, leash);
            if (style == CompanionCombatStyle.RANGED && dist <= 24.0 && companion.hasLineOfSight(threat)
                    && CompanionShots.clearLane(companion, owner, threat, firingOrigin(companion, companion.position()))) {
                tickRangedAttack(companion, threat);
            } else {
                stopDrawing(companion);
            }
            return;
        }

        boolean ranged = style == CompanionCombatStyle.RANGED;
        double reach = ranged ? (anchor == null && allowMovement ? 17.5 : 24.0)
                : (companion.getBbWidth() + threat.getBbWidth()) * 0.65 + 2.15;
        if (dist > reach || !companion.hasLineOfSight(threat)) {
            stopDrawing(companion);
            if (tactics.stalled(companion.tickCount, dist)) {
                tactics.abandon(threat, companion.tickCount);
                if (focus != null) {
                    CompanionOrders.finishFocus(owner, companion, "unreachable");
                }
                companion.engage(null);
                if (allowMovement) moveTowardRestPoint(companion, owner, anchor, 3.4, 7.5);
            } else if (allowMovement && tactics.shouldRepath(companion.tickCount)) {
                if (ranged && anchor != null) {
                    tryFiringAngle(companion, owner, threat, home, leash);
                } else {
                    double speed = dist > 5.0 ? 1.3D : 1.12D;
                    companion.setRunning(companion.getNavigation().moveTo(threat, speed) && dist > 5.0);
                }
            }
            return;
        }
        tactics.clearApproach();

        if (ranged && !CompanionShots.clearLane(companion, owner, threat, firingOrigin(companion, companion.position()))) {
            stopDrawing(companion);
            if (allowMovement && tactics.shouldRepath(companion.tickCount)) {
                tryFiringAngle(companion, owner, threat, home, leash);
            }
            return;
        }
        if (ranged && allowMovement && dist < 4.5) {
            tryRetreat(companion, owner, threat, home, leash);
        } else {
            companion.getNavigation().stop();
            companion.setRunning(false);
        }
        if (ranged) {
            tickRangedAttack(companion, threat);
        } else if (companion.strikeCooldown() == 0) {
            companion.stopBlockingOrDrawing();
            performMeleeStrike(companion, threat);
        }
    }

    private static void tickRangedAttack(WonderlandCompanion companion, LivingEntity target) {
        if (companion.isUsingItem() && companion.getUsedItemHand() == InteractionHand.OFF_HAND) return;

        ItemStack mainHand = companion.getMainHandItem();
        if (mainHand.getItem() instanceof BowItem) {
            if (findAmmoSlot(companion, ((BowItem) mainHand.getItem()).getAllSupportedProjectiles()) >= 0
                    || EnchantmentHelper.getTagEnchantmentLevel(Enchantments.INFINITY_ARROWS, mainHand) > 0) {
                if (!companion.isUsingItem()) {
                    if (companion.rangedCooldown() <= 0) {
                        companion.startUsingItem(InteractionHand.MAIN_HAND);
                    }
                } else if (companion.getTicksUsingItem() >= 15) {
                    companion.stopUsingItem();
                    fireBowArrow(companion, target, BowItem.getPowerForTime(20));
                    companion.setRangedCooldown(10);
                }
                return;
            }
        } else if (mainHand.getItem() instanceof CrossbowItem) {
            int quickCharge = EnchantmentHelper.getTagEnchantmentLevel(Enchantments.QUICK_CHARGE, mainHand);
            int chargeTicks = Math.max(8, 22 - quickCharge * 4);
            if (findAmmoSlot(companion, ((CrossbowItem) mainHand.getItem()).getAllSupportedProjectiles()) >= 0) {
                if (!companion.isUsingItem()) {
                    if (companion.rangedCooldown() <= 0) {
                        companion.startUsingItem(InteractionHand.MAIN_HAND);
                    }
                } else if (companion.getTicksUsingItem() >= chargeTicks) {
                    companion.stopUsingItem();
                    fireCrossbowBolts(companion, target);
                    companion.setRangedCooldown(12);
                }
                return;
            }
        } else if (mainHand.getItem() instanceof TridentItem) {
            if (companion.rangedCooldown() <= 0) {
                throwTridentAt(companion, target, mainHand);
                companion.setRangedCooldown(24);
            }
            return;
        }

        stopDrawing(companion);
        if (companion.rangedCooldown() <= 0) {
            fireClockNeedle(companion, target);
            companion.setRangedCooldown(22);
        }
    }

    public static boolean performMeleeStrike(WonderlandCompanion companion, LivingEntity target) {
        if (companion.strikeCooldown() > 0 || target == null || !target.isAlive() || target.level() != companion.level()) {
            return false;
        }
        ItemStack mainHand = companion.getMainHandItem();
        int cooldown = mainHand.getItem() instanceof AxeItem ? 20
                : (mainHand.getItem() instanceof SwordItem ? 14 : 16);
        companion.setStrikeCooldown(cooldown);
        companion.triggerAttackAnim();

        boolean hit = companion.doHurtTarget(target);
        if (hit && companion.level() instanceof ServerLevel server) {
            if (!mainHand.isEmpty() && mainHand.isDamageableItem()) {
                mainHand.hurtAndBreak(1, companion, e -> e.broadcastBreakEvent(InteractionHand.MAIN_HAND));
                ServerPlayer owner = companion.resolveOwner();
                if (owner != null) {
                    companion.saveEquipmentToRecord(CompanionVessel.record(owner));
                }
            }
            applyCompanionBonusEffects(companion, target, server);
            server.playSound(null, companion.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME,
                    SoundSource.NEUTRAL, 0.45F, 1.35F);
            if (!target.isAlive() && companion.canTriggerVictoryCheer()) {
                ServerPlayer owner = companion.resolveOwner();
                if (owner != null && companion.distanceToSqr(owner) <= 14.0 * 14.0) {
                    companion.triggerHappy(36);
                    String key = "dialogue.twilight_wonderland.companion.victory." + owner.getRandom().nextInt(2);
                    CompanionSync.sendRabbitLine(owner, companion,
                            net.minecraft.network.chat.Component.translatable(key)
                                    .withStyle(net.minecraft.ChatFormatting.WHITE));
                }
            }
        }
        return hit;
    }

    private static void fireBowArrow(WonderlandCompanion companion, LivingEntity target, float velocityFactor) {
        ItemStack mainHand = companion.getMainHandItem();
        if (!(mainHand.getItem() instanceof BowItem bow)) return;
        boolean infinity = EnchantmentHelper.getTagEnchantmentLevel(Enchantments.INFINITY_ARROWS, mainHand) > 0;
        AmmoRef ammo = consumeOrPeekAmmo(companion, bow.getAllSupportedProjectiles(), !infinity);
        ItemStack arrowStack = ammo != null ? ammo.stack() : new ItemStack(Items.ARROW);

        AbstractArrow arrow = ProjectileUtil.getMobArrow(companion, arrowStack, velocityFactor);
        arrow = bow.customArrow(arrow);
        int power = EnchantmentHelper.getTagEnchantmentLevel(Enchantments.POWER_ARROWS, mainHand);
        if (power > 0) {
            arrow.setBaseDamage(arrow.getBaseDamage() + power * 0.5D + 0.5D);
        }
        int punch = EnchantmentHelper.getTagEnchantmentLevel(Enchantments.PUNCH_ARROWS, mainHand);
        if (punch > 0) {
            arrow.setKnockback(punch);
        }
        if (EnchantmentHelper.getTagEnchantmentLevel(Enchantments.FLAMING_ARROWS, mainHand) > 0) {
            arrow.setSecondsOnFire(100);
        }
        arrow.pickup = infinity ? AbstractArrow.Pickup.CREATIVE_ONLY : AbstractArrow.Pickup.ALLOWED;

        aimProjectile(arrow, target, 2.4F, 1.2F, 0.0F);

        companion.triggerAttackAnim();
        mainHand.hurtAndBreak(1, companion, e -> e.broadcastBreakEvent(InteractionHand.MAIN_HAND));
        CompanionShots.launch(companion, arrow);
        companion.playSound(SoundEvents.ARROW_SHOOT, 0.9F, 1.0F / (companion.getRandom().nextFloat() * 0.4F + 0.9F));
        syncOwnerInventory(companion);
    }

    private static void fireCrossbowBolts(WonderlandCompanion companion, LivingEntity target) {
        ItemStack mainHand = companion.getMainHandItem();
        if (!(mainHand.getItem() instanceof CrossbowItem crossbow)) return;
        AmmoRef ammo = consumeOrPeekAmmo(companion, crossbow.getAllSupportedProjectiles(), true);
        if (ammo == null) return;

        int multishot = EnchantmentHelper.getTagEnchantmentLevel(Enchantments.MULTISHOT, mainHand);
        int piercing = EnchantmentHelper.getTagEnchantmentLevel(Enchantments.PIERCING, mainHand);
        float[] spreadAngles = multishot > 0 ? new float[]{-8.0F, 0.0F, 8.0F} : new float[]{0.0F};

        for (float angleDeg : spreadAngles) {
            AbstractArrow bolt = ProjectileUtil.getMobArrow(companion, ammo.stack(), 1.0F);
            bolt.setCritArrow(true);
            bolt.setShotFromCrossbow(true);
            if (piercing > 0) bolt.setPierceLevel((byte) piercing);
            bolt.pickup = angleDeg == 0.0F ? AbstractArrow.Pickup.ALLOWED : AbstractArrow.Pickup.CREATIVE_ONLY;

            aimProjectile(bolt, target, 2.8F, 0.8F, angleDeg);
            CompanionShots.launch(companion, bolt);
        }
        companion.triggerAttackAnim();
        mainHand.hurtAndBreak(1, companion, e -> e.broadcastBreakEvent(InteractionHand.MAIN_HAND));
        companion.playSound(SoundEvents.CROSSBOW_SHOOT, 0.9F, 1.05F);
        syncOwnerInventory(companion);
    }

    private static void throwTridentAt(WonderlandCompanion companion, LivingEntity target, ItemStack tridentStack) {
        ThrownTrident trident = new ThrownTrident(companion.level(), companion, tridentStack.copy());
        trident.pickup = AbstractArrow.Pickup.CREATIVE_ONLY;
        aimProjectile(trident, target, 2.1F, 1.4F, 0.0F);
        companion.triggerAttackAnim();
        tridentStack.hurtAndBreak(1, companion, e -> e.broadcastBreakEvent(InteractionHand.MAIN_HAND));
        CompanionShots.launch(companion, trident);
        companion.playSound(SoundEvents.TRIDENT_THROW, 0.9F, 1.1F);
        syncOwnerInventory(companion);
    }

    private static void fireClockNeedle(WonderlandCompanion companion, LivingEntity target) {
        AbstractArrow needle = ProjectileUtil.getMobArrow(companion, new ItemStack(Items.ARROW), 1.0F);
        needle.pickup = AbstractArrow.Pickup.DISALLOWED;
        needle.setNoGravity(true);
        double baseDmg = 3.2;
        ServerPlayer owner = companion.resolveOwner();
        if (owner != null) {
            if (SevenCursesWatch.isTargetMarkedForCompanion(owner, target)) {
                baseDmg += 1.5;
            }
            if (CompanionVessel.record(owner).syncBoostTicks() > 0) {
                baseDmg += 1.5;
            }
        }
        needle.setBaseDamage(baseDmg);
        aimProjectile(needle, target, 2.5F, 0.9F, 0.0F);
        companion.triggerAttackAnim();
        CompanionShots.launch(companion, needle);
        if (companion.level() instanceof ServerLevel server) {
            server.sendParticles(ParticleTypes.END_ROD,
                    companion.getX(), companion.getEyeY() - 0.1, companion.getZ(),
                    4, 0.12, 0.12, 0.12, 0.02);
            server.playSound(null, companion.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME,
                    SoundSource.NEUTRAL, 0.55F, 1.55F);
        }
    }

    private static void aimProjectile(AbstractArrow arrow, LivingEntity target, float speed, float spread, float yaw) {
        Vec3 direction = target.position().add(0, target.getBbHeight() * 0.5, 0).subtract(arrow.position());
        double flightTicks = direction.length() / speed;
        // Arrows advance once before gravity starts lowering their trajectory.
        double drop = arrow.isNoGravity() ? 0 : 0.025 * flightTicks * Math.max(0, flightTicks - 1);
        Vec3 launch = direction.add(0, drop, 0).yRot(yaw * Mth.DEG_TO_RAD);
        arrow.shoot(launch.x, launch.y, launch.z, speed, spread);
    }

    private static void applyCompanionBonusEffects(WonderlandCompanion companion, LivingEntity target, ServerLevel server) {
        ServerPlayer owner = companion.resolveOwner();
        if (owner == null) return;
        float bonus = 0.0F;
        if (SevenCursesWatch.isTargetMarkedForCompanion(owner, target)) {
            bonus += 3.0F;
        }
        if (CompanionVessel.record(owner).syncBoostTicks() > 0) {
            bonus += 2.0F;
            target.addEffect(new MobEffectInstance(MobEffects.WITHER, 60, 0));
        }
        if (bonus > 0.0F) {
            target.hurt(companion.damageSources().mobAttack(companion), bonus);
        }
    }

    private static void updateShieldBlocking(
            WonderlandCompanion companion,
            double dist,
            boolean allowShield) {
        ItemStack offhand = companion.getOffhandItem();
        boolean hasShield = offhand.getItem() instanceof ShieldItem;
        if (!hasShield || !allowShield) {
            if (companion.isUsingItem() && companion.getUsedItemHand() == InteractionHand.OFF_HAND) {
                companion.stopUsingItem();
            }
            return;
        }
        boolean shouldBlock = dist < 8.0 && (companion.strikeCooldown() > 4 || companion.targetStrategy() == CompanionTargetStrategy.SURVIVAL);
        if (shouldBlock && !companion.isUsingItem()) {
            companion.startUsingItem(InteractionHand.OFF_HAND);
        } else if (!shouldBlock && companion.isUsingItem() && companion.getUsedItemHand() == InteractionHand.OFF_HAND) {
            companion.stopUsingItem();
        }
    }

    private static void tryAutoEatFromBackpack(WonderlandCompanion companion, ServerPlayer owner) {
        if (companion.tickCount % 20 != 0 || companion.eatCooldown() > 0) return;
        float threshold = companion.targetStrategy() == CompanionTargetStrategy.SURVIVAL ? 0.85F : 0.72F;
        if (companion.getHealth() >= companion.getMaxHealth() * threshold) return;

        SimpleContainer satchel = CompanionVessel.record(owner).satchel();
        for (int i = 0; i < satchel.getContainerSize(); i++) {
            ItemStack stack = satchel.getItem(i);
            if (!isSafeFood(stack)) continue;
            FoodProperties food = stack.getFoodProperties(companion);
            if (food == null) continue;

            float heal = Math.max(3.0F, food.getNutrition() * 1.15F);
            companion.heal(heal);
            CompanionVessel.record(owner).setHealth(companion.getHealth());
            ItemStack crumb = stack.copy();
            stack.shrink(1);
            if (stack.isEmpty()) satchel.setItem(i, ItemStack.EMPTY);
            else satchel.setChanged();
            CompanionVessel.commitChanges(owner);
            companion.setEatCooldown(60);

            if (companion.level() instanceof ServerLevel server) {
                server.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, crumb),
                        companion.getX(), companion.getEyeY() - 0.2, companion.getZ(),
                        8, 0.18, 0.15, 0.18, 0.04);
                server.playSound(null, companion.blockPosition(), SoundEvents.GENERIC_EAT,
                        SoundSource.NEUTRAL, 0.7F, 1.15F);
            }
            return;
        }
    }

    private static boolean isSafeFood(ItemStack stack) {
        if (stack.isEmpty() || !stack.isEdible()) return false;
        if (stack.is(Items.ROTTEN_FLESH) || stack.is(Items.SPIDER_EYE)
                || stack.is(Items.PUFFERFISH) || stack.is(Items.POISONOUS_POTATO)
                || stack.is(Items.CHORUS_FRUIT) || stack.is(WonderlandItems.DRINK_ME.get())) {
            return false;
        }
        FoodProperties props = stack.getFoodProperties(null);
        return props != null && props.getNutrition() > 0;
    }

    private static void tryDefensiveBlink(WonderlandCompanion companion, ServerPlayer owner) {
        Vec3 behind = owner.position().subtract(Vec3.directionFromRotation(0.0F, owner.getYRot()).scale(2.2));
        CompanionVessel.validateSpot(owner.serverLevel(), behind)
                .or(() -> CompanionVessel.findSafeSpotNear(owner))
                .ifPresent(spot -> {
                    companion.tactics().regroup(companion, owner);
                    companion.stopCombat();
                    companion.smoke(10);
                    companion.moveTo(spot.x, spot.y, spot.z, owner.getYRot(), 0.0F);
                    companion.setDeltaMovement(Vec3.ZERO);
                    companion.setDefensiveBlinkCooldown(160);
                    if (companion.level() instanceof ServerLevel server) {
                        server.sendParticles(ParticleTypes.REVERSE_PORTAL,
                                spot.x, spot.y + 0.9, spot.z, 12, 0.3, 0.4, 0.3, 0.03);
                        server.playSound(null, companion.blockPosition(), SoundEvents.ENDERMAN_TELEPORT,
                                SoundSource.NEUTRAL, 0.55F, 1.45F);
                    }
                });
    }

    public static void moveTowardRestPoint(
            WonderlandCompanion companion,
            ServerPlayer owner,
            @Nullable Vec3 anchor,
            double stopDist,
            double runDist) {
        if (anchor != null) {
            double distSqr = companion.position().distanceToSqr(anchor);
            if (distSqr > 2.2 * 2.2) {
                boolean catchUp = distSqr > 6.0 * 6.0;
                if (companion.tactics().shouldRepath(companion.tickCount)) {
                    companion.setRunning(companion.getNavigation().moveTo(
                            anchor.x, anchor.y, anchor.z, catchUp ? 1.25D : 0.95D) && catchUp);
                }
            } else {
                companion.setRunning(false);
                companion.getNavigation().stop();
                if (companion.distanceToSqr(owner) <= 16 * 16) {
                    companion.getLookControl().setLookAt(owner, 26.0F, 26.0F);
                }
            }
            return;
        }
        CompanionTasks.followOwner(companion, owner, stopDist, runDist);
    }

    @Nullable
    private static LivingEntity findBestThreat(WonderlandCompanion companion, ServerPlayer owner, boolean proactiveHunt) {
        CompanionTactics tactics = companion.tactics();
        int tick = companion.tickCount;
        LivingEntity hurtBy = tactics.recentOwnerEvent(owner, owner.getLastHurtByMobTimestamp(), 60)
                ? owner.getLastHurtByMob() : null;
        LivingEntity ownerLast = tactics.recentOwnerEvent(owner, owner.getLastHurtMobTimestamp(), 50)
                ? owner.getLastHurtMob() : null;
        LivingEntity compHurtBy = tactics.recentRabbitEvent(companion, companion.getLastHurtByMobTimestamp(), 60)
                ? companion.getLastHurtByMob() : null;
        LivingEntity current = companion.getTarget();
        Set<LivingEntity> pool = new LinkedHashSet<>();
        pool.add(current);
        pool.add(hurtBy);
        pool.add(ownerLast);
        pool.add(compHurtBy);
        Vec3 center = battleCenter(companion, owner);
        double radius = battleRadius(companion, false);
        if (tactics.shouldScan(tick)) {
            pool.addAll(companion.level().getEntitiesOfClass(LivingEntity.class,
                    new AABB(center, center).inflate(radius), e -> e instanceof Mob || isEnemy(e)));
        }

        LivingEntity best = null;
        double bestScore = Double.NEGATIVE_INFINITY;
        for (LivingEntity candidate : pool) {
            if (!validTarget(companion, owner, candidate)
                    || !withinBattleArea(companion, owner, candidate, false)
                    || tactics.recentlyUnreachable(candidate, tick)) continue;

            boolean atkOwner = candidate == hurtBy || (candidate instanceof Mob m && m.getTarget() == owner);
            boolean isOwnerTarget = candidate == ownerLast && isEnemy(candidate);
            boolean atkComp = candidate == compHurtBy || (candidate instanceof Mob m && m.getTarget() == companion);
            if (!atkOwner && !isOwnerTarget && !atkComp) {
                if (!proactiveHunt || !isEnemy(candidate) || candidate instanceof NeutralMob) continue;
                double patrolRadius = companion.combatStyle() == CompanionCombatStyle.RANGED ? 14.0 : 10.0;
                if (candidate.getBoundingBox().distanceToSqr(center) > patrolRadius * patrolRadius
                        || (candidate != current && !companion.hasLineOfSight(candidate))) continue;
            }

            boolean imminent = atkOwner && candidate.getBoundingBox().distanceToSqr(owner.position()) <= 4.5 * 4.5
                    && companion.hasLineOfSight(candidate);
            double score = scoreTarget(isBossEntity(candidate), companion.distanceToSqr(candidate), candidate.getMaxHealth(),
                    atkOwner, isOwnerTarget, atkComp, companion.targetStrategy());
            if (imminent) score += 3000.0;
            if (candidate == current) score += 18.0;
            if (score > bestScore) {
                bestScore = score;
                best = candidate;
            }
        }
        return best;
    }

    private static Vec3 battleCenter(WonderlandCompanion rabbit, ServerPlayer owner) {
        Vec3 anchor = rabbit.activeAnchorPos();
        return rabbit.seated() ? rabbit.position() : anchor != null ? anchor : owner.position();
    }

    private static double battleRadius(WonderlandCompanion rabbit, boolean ordered) {
        boolean ranged = rabbit.combatStyle() == CompanionCombatStyle.RANGED;
        if (rabbit.seated()) return 24.0;
        if (rabbit.activeAnchorPos() != null) return ranged ? 22.0 : 6.0;
        if (ordered) return 25.0;
        return ranged ? 18.0 : 13.0;
    }

    static boolean withinBattleArea(WonderlandCompanion rabbit, ServerPlayer owner, LivingEntity entity, boolean ordered) {
        double radius = battleRadius(rabbit, ordered);
        return entity.getBoundingBox().distanceToSqr(battleCenter(rabbit, owner)) <= radius * radius;
    }

    static boolean canFocus(WonderlandCompanion rabbit, ServerPlayer owner, @Nullable LivingEntity entity) {
        return validTarget(rabbit, owner, entity) && (isEnemy(entity)
                || (entity instanceof Mob mob && (mob.getTarget() == owner || mob.getTarget() == rabbit)));
    }

    static boolean validTarget(WonderlandCompanion rabbit, ServerPlayer owner, @Nullable LivingEntity entity) {
        return entity != null && entity.isAlive() && entity.isAttackable() && !entity.isInvulnerable()
                && entity.level() == rabbit.level() && !CompanionShots.protectedAlly(rabbit, owner, entity)
                && !(entity instanceof Creeper && rabbit.combatStyle() == CompanionCombatStyle.MELEE);
    }

    private static boolean isEnemy(LivingEntity entity) {
        return entity instanceof Enemy || entity.getType().is(Tags.EntityTypes.BOSSES);
    }

    private static int countNearbyHostiles(WonderlandCompanion companion, ServerPlayer owner) {
        return companion.level().getEntitiesOfClass(Mob.class, companion.getBoundingBox().inflate(5.5, 3.0, 5.5),
                mob -> validTarget(companion, owner, mob)
                        && (mob.getTarget() == owner || mob.getTarget() == companion
                        || (isEnemy(mob) && !(mob instanceof NeutralMob) && companion.hasLineOfSight(mob)))).size();
    }

    private static void stopDrawing(WonderlandCompanion companion) {
        if (companion.isUsingItem() && companion.getUsedItemHand() == InteractionHand.MAIN_HAND) {
            companion.stopUsingItem();
        }
    }

    private static Vec3 firingOrigin(WonderlandCompanion companion, Vec3 feet) {
        return feet.add(0, companion.getEyeHeight() - 0.1, 0);
    }

    private static void tryFiringAngle(WonderlandCompanion companion, ServerPlayer owner, LivingEntity threat,
                                       Vec3 home, double leash) {
        Vec3 offset = threat.position().subtract(companion.position());
        Vec3 side = new Vec3(offset.z, 0, -offset.x).normalize().scale(2.8);
        Vec3 aim = threat.position().add(0, threat.getBbHeight() * 0.5, 0);
        for (Vec3 candidate : new Vec3[]{companion.position().add(side), companion.position().subtract(side)}) {
            Vec3 spot = CompanionVessel.validateSpot(owner.serverLevel(), candidate).orElse(null);
            if (spot == null || spot.distanceToSqr(home) > leash * leash) continue;
            Vec3 origin = firingOrigin(companion, spot);
            if (!CompanionShots.clearLane(companion, owner, threat, origin)) continue;
            if (companion.level().clip(new ClipContext(origin, aim,
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, companion)).getType() != HitResult.Type.MISS) continue;
            Path path = companion.getNavigation().createPath(spot.x, spot.y, spot.z, 0);
            if (path != null && path.canReach() && companion.getNavigation().moveTo(path, 1.1D)) {
                companion.setRunning(false);
                return;
            }
        }
        companion.getNavigation().stop();
        companion.setRunning(false);
    }

    private static void tryRetreat(WonderlandCompanion companion, ServerPlayer owner, LivingEntity threat,
                                   Vec3 home, double leash) {
        if (!companion.tactics().shouldRepath(companion.tickCount)) return;
        Vec3 offset = companion.position().subtract(threat.position());
        Vec3 away = new Vec3(offset.x, 0, offset.z).normalize();
        for (float angle : new float[]{0, 0.9F, -0.9F}) {
            Vec3 candidate = companion.position().add(away.yRot(angle).scale(3.5));
            if (candidate.distanceToSqr(home) > leash * leash) continue;
            Vec3 spot = CompanionVessel.validateSpot(owner.serverLevel(), candidate).orElse(null);
            if (spot != null && companion.getNavigation().moveTo(spot.x, spot.y, spot.z, 1.25D)) {
                companion.setRunning(true);
                return;
            }
        }
        companion.getNavigation().stop();
        companion.setRunning(false);
    }

    private record AmmoRef(ItemStack stack) {}

    private static int findAmmoSlot(WonderlandCompanion companion, Predicate<ItemStack> predicate) {
        if (predicate.test(companion.getOffhandItem())) return -2;
        ServerPlayer owner = companion.resolveOwner();
        if (owner == null) return -1;
        SimpleContainer satchel = CompanionVessel.record(owner).satchel();
        for (int i = 0; i < satchel.getContainerSize(); i++) {
            if (predicate.test(satchel.getItem(i))) return i;
        }
        return -1;
    }

    @Nullable
    private static AmmoRef consumeOrPeekAmmo(
            WonderlandCompanion companion,
            Predicate<ItemStack> predicate,
            boolean consume) {
        if (predicate.test(companion.getOffhandItem())) {
            ItemStack off = companion.getOffhandItem();
            ItemStack copy = off.copy();
            if (consume) {
                off.shrink(1);
                if (off.isEmpty()) companion.setItemSlot(net.minecraft.world.entity.EquipmentSlot.OFFHAND, ItemStack.EMPTY);
            }
            return new AmmoRef(copy);
        }
        ServerPlayer owner = companion.resolveOwner();
        if (owner == null) return null;
        SimpleContainer satchel = CompanionVessel.record(owner).satchel();
        for (int i = 0; i < satchel.getContainerSize(); i++) {
            ItemStack stack = satchel.getItem(i);
            if (predicate.test(stack)) {
                ItemStack copy = stack.copy();
                if (consume) {
                    stack.shrink(1);
                    if (stack.isEmpty()) satchel.setItem(i, ItemStack.EMPTY);
                    else satchel.setChanged();
                }
                return new AmmoRef(copy);
            }
        }
        return null;
    }

    private static void syncOwnerInventory(WonderlandCompanion companion) {
        ServerPlayer owner = companion.resolveOwner();
        if (owner != null) {
            CompanionRecord rec = CompanionVessel.record(owner);
            companion.saveEquipmentToRecord(rec);
            CompanionVessel.commitChanges(owner);
        }
    }

    private CompanionAI() {}
}
