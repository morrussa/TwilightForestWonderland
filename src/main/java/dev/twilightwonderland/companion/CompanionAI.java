package dev.twilightwonderland.companion;

import dev.twilightwonderland.item.WonderlandItems;
import dev.twilightwonderland.messenger.RabbitMessenger;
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
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.ElderGuardian;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.*;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.Tags;
import net.minecraftforge.entity.PartEntity;
import net.minecraftforge.registries.ForgeRegistries;

import javax.annotation.Nullable;
import java.util.List;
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
                && companion.defensiveBlinkCooldown() <= 0
                && (companion.hurtTime > 0 || countNearbyHostiles(companion, 5.0) > 0)) {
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

        double searchRadius = style == CompanionCombatStyle.RANGED ? 22.0 : 16.0;
        Vec3 anchor = companion.activeAnchorPos();
        Vec3 center = anchor != null ? anchor : owner.position();

        // Check leash distance from anchor or owner
        double maxLeash = anchor != null ? 24.0 : (style == CompanionCombatStyle.RANGED ? 26.0 : 22.0);
        if (allowMovement && companion.position().distanceToSqr(center) > maxLeash * maxLeash) {
            companion.setTarget(null);
            companion.stopBlockingOrDrawing();
            moveTowardRestPoint(companion, owner, anchor, 3.2, 7.0);
            return;
        }

        LivingEntity threat = findBestThreat(companion, owner, center, searchRadius, proactiveHunt, strategy, style);
        if (threat == null) {
            companion.setTarget(null);
            companion.stopBlockingOrDrawing();
            if (allowMovement) {
                moveTowardRestPoint(companion, owner, anchor, 3.4, 7.5);
            } else if (companion.distanceToSqr(owner) <= 10 * 10) {
                companion.getLookControl().setLookAt(owner, 25.0F, 25.0F);
            }
            return;
        }

        companion.setTarget(threat);
        companion.getLookControl().setLookAt(threat, 35.0F, 35.0F);

        double dist = companion.distanceTo(threat);
        float hpRatio = companion.getHealth() / Math.max(1.0F, companion.getMaxHealth());
        int nearbyEnemies = countNearbyHostiles(companion, 5.5);
        boolean retreat = shouldRetreatForSurvival(strategy, hpRatio, nearbyEnemies, isBossEntity(threat), dist);

        // Shield management (THM MaidUseShieldTask style)
        updateShieldBlocking(companion, threat, dist, retreat || style == CompanionCombatStyle.MELEE);

        if (retreat && allowMovement) {
            // Kite away from threat toward owner/open space
            Vec3 away = companion.position().subtract(threat.position());
            Vec3 horizontal = new Vec3(away.x, 0.0, away.z);
            Vec3 dir = horizontal.lengthSqr() > 1e-4 ? horizontal.normalize() : Vec3.directionFromRotation(0.0F, owner.getYRot());
            Vec3 biasToOwner = owner.position().subtract(companion.position());
            Vec3 ownerDir = new Vec3(biasToOwner.x, 0.0, biasToOwner.z);
            if (ownerDir.lengthSqr() > 4.0) {
                dir = dir.scale(0.65).add(ownerDir.normalize().scale(0.35)).normalize();
            }
            Vec3 retreatPos = companion.position().add(dir.scale(6.0));
            companion.setRunning(true);
            if (companion.tickCount % 6 == 0 || companion.getNavigation().isDone()) {
                companion.getNavigation().moveTo(retreatPos.x, retreatPos.y, retreatPos.z, 1.30D);
            }
            // In RANGED mode, still fire harassing shots while kiting!
            if (style == CompanionCombatStyle.RANGED && dist >= 4.0 && companion.hasLineOfSight(threat)) {
                tickRangedAttack(companion, threat, dist, false);
            }
            return;
        }

        if (style == CompanionCombatStyle.RANGED) {
            tickRangedAttack(companion, threat, dist, allowMovement);
        } else {
            tickMeleeAttack(companion, threat, dist, allowMovement);
        }
    }

    private static void tickMeleeAttack(
            WonderlandCompanion companion,
            LivingEntity target,
            double dist,
            boolean allowMovement) {
        double reach = (companion.getBbWidth() + target.getBbWidth()) * 0.65 + 2.15;
        if (allowMovement) {
            if (dist > reach * 0.85) {
                companion.setRunning(dist > 4.0);
                if (companion.tickCount % 5 == 0 || companion.getNavigation().isDone()) {
                    companion.getNavigation().moveTo(target, dist > 5.0 ? 1.32D : 1.12D);
                }
            } else {
                companion.setRunning(false);
                // Light tactical strafe around large enemies so she doesn't get cornered
                float strafeDir = ((companion.tickCount / 30) % 2 == 0) ? 0.28F : -0.28F;
                companion.getMoveControl().strafe(0.05F, strafeDir);
            }
        }

        if (dist <= reach && companion.hasLineOfSight(target)) {
            if (companion.isUsingItem() && companion.getUsedItemHand() == InteractionHand.OFF_HAND) {
                companion.stopUsingItem();
            }
            performMeleeStrike(companion, target);
        }
    }

    private static void tickRangedAttack(
            WonderlandCompanion companion,
            LivingEntity target,
            double dist,
            boolean allowMovement) {
        boolean canSee = companion.hasLineOfSight(target);
        if (allowMovement) {
            if (!canSee || dist > 15.5) {
                companion.setRunning(dist > 14.0);
                if (companion.tickCount % 6 == 0 || companion.getNavigation().isDone()) {
                    companion.getNavigation().moveTo(target, 1.22D);
                }
            } else if (dist < 5.5) {
                // Back up while keeping eyes on target (THM strafing)
                companion.setRunning(true);
                companion.getNavigation().stop();
                companion.getMoveControl().strafe(-0.65F, ((companion.tickCount / 25) % 2 == 0) ? 0.35F : -0.35F);
            } else {
                companion.setRunning(false);
                companion.getNavigation().stop();
                float strafe = ((companion.tickCount / 35) % 2 == 0) ? 0.35F : -0.35F;
                companion.getMoveControl().strafe(0.0F, strafe);
            }
        }

        if (!canSee || dist > 24.0) {
            if (companion.isUsingItem() && companion.getUsedItemHand() == InteractionHand.MAIN_HAND) {
                companion.stopUsingItem();
            }
            return;
        }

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

        // Fallback: Zero-Hour Clock-Needle spectral ranged bolt so Ranged mode always functions smoothly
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

        double dx = target.getX() - companion.getX();
        double dy = target.getY(0.45) - arrow.getY();
        double dz = target.getZ() - companion.getZ();
        double horiz = Math.sqrt(dx * dx + dz * dz);
        arrow.shoot(dx, dy + horiz * 0.14, dz, 2.4F, 1.2F);

        companion.triggerAttackAnim();
        mainHand.hurtAndBreak(1, companion, e -> e.broadcastBreakEvent(InteractionHand.MAIN_HAND));
        companion.level().addFreshEntity(arrow);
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

            Vec3 dir = new Vec3(
                    target.getX() - companion.getX(),
                    target.getY(0.45) - bolt.getY(),
                    target.getZ() - companion.getZ()
            ).yRot(angleDeg * Mth.DEG_TO_RAD);
            double horiz = Math.sqrt(dir.x * dir.x + dir.z * dir.z);
            bolt.shoot(dir.x, dir.y + horiz * 0.10, dir.z, 2.8F, 0.8F);
            companion.level().addFreshEntity(bolt);
        }
        companion.triggerAttackAnim();
        mainHand.hurtAndBreak(1, companion, e -> e.broadcastBreakEvent(InteractionHand.MAIN_HAND));
        companion.playSound(SoundEvents.CROSSBOW_SHOOT, 0.9F, 1.05F);
        syncOwnerInventory(companion);
    }

    private static void throwTridentAt(WonderlandCompanion companion, LivingEntity target, ItemStack tridentStack) {
        ThrownTrident trident = new ThrownTrident(companion.level(), companion, tridentStack.copy());
        trident.pickup = AbstractArrow.Pickup.CREATIVE_ONLY;
        double dx = target.getX() - companion.getX();
        double dy = target.getY(0.45) - trident.getY();
        double dz = target.getZ() - companion.getZ();
        double horiz = Math.sqrt(dx * dx + dz * dz);
        trident.shoot(dx, dy + horiz * 0.16, dz, 2.1F, 1.4F);
        companion.triggerAttackAnim();
        tridentStack.hurtAndBreak(1, companion, e -> e.broadcastBreakEvent(InteractionHand.MAIN_HAND));
        companion.level().addFreshEntity(trident);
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
        double dx = target.getX() - companion.getX();
        double dy = target.getY(0.5) - needle.getY();
        double dz = target.getZ() - companion.getZ();
        needle.shoot(dx, dy, dz, 2.5F, 0.9F);
        companion.triggerAttackAnim();
        companion.level().addFreshEntity(needle);
        if (companion.level() instanceof ServerLevel server) {
            server.sendParticles(ParticleTypes.END_ROD,
                    companion.getX(), companion.getEyeY() - 0.1, companion.getZ(),
                    4, 0.12, 0.12, 0.12, 0.02);
            server.playSound(null, companion.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME,
                    SoundSource.NEUTRAL, 0.55F, 1.55F);
        }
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
            LivingEntity threat,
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
                    companion.smoke(10);
                    companion.getNavigation().stop();
                    companion.moveTo(spot.x, spot.y, spot.z, owner.getYRot(), 0.0F);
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
                companion.setRunning(catchUp);
                if (companion.tickCount % 8 == 0 || companion.getNavigation().isDone()) {
                    companion.getNavigation().moveTo(anchor.x, anchor.y, anchor.z, catchUp ? 1.25D : 0.95D);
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
    public static LivingEntity findBestThreat(
            WonderlandCompanion companion,
            ServerPlayer owner,
            Vec3 center,
            double radius,
            boolean proactiveHunt,
            CompanionTargetStrategy strategy,
            CompanionCombatStyle style) {
        LivingEntity hurtBy = owner.tickCount - owner.getLastHurtByMobTimestamp() < 160 ? owner.getLastHurtByMob() : null;
        LivingEntity ownerLast = owner.tickCount - owner.getLastHurtMobTimestamp() < 160 ? owner.getLastHurtMob() : null;
        LivingEntity compHurtBy = companion.tickCount - companion.getLastHurtByMobTimestamp() < 120 ? companion.getLastHurtByMob() : null;

        List<LivingEntity> pool = companion.level().getEntitiesOfClass(
                LivingEntity.class,
                new net.minecraft.world.phys.AABB(center, center).inflate(radius, 8.0, radius),
                entity -> isValidThreat(companion, owner, entity, style, proactiveHunt, hurtBy, ownerLast, compHurtBy));

        if (validDirectCandidate(companion, owner, hurtBy, center, radius, style) && !pool.contains(hurtBy)) {
            pool.add(hurtBy);
        }
        if (validDirectCandidate(companion, owner, ownerLast, center, radius, style) && !pool.contains(ownerLast)) {
            pool.add(ownerLast);
        }
        if (validDirectCandidate(companion, owner, compHurtBy, center, radius, style) && !pool.contains(compHurtBy)) {
            pool.add(compHurtBy);
        }

        LivingEntity best = null;
        double bestScore = Double.NEGATIVE_INFINITY;
        for (LivingEntity candidate : pool) {
            boolean boss = isBossEntity(candidate);
            boolean atkOwner = candidate == hurtBy || (candidate instanceof Mob m && m.getTarget() == owner);
            boolean isOwnerTarget = candidate == ownerLast;
            boolean atkComp = candidate == compHurtBy || (candidate instanceof Mob m && m.getTarget() == companion);
            double sc = scoreTarget(boss, companion.distanceToSqr(candidate), candidate.getMaxHealth(),
                    atkOwner, isOwnerTarget, atkComp, strategy);
            if (sc > bestScore) {
                bestScore = sc;
                best = candidate;
            }
        }
        return best;
    }

    private static boolean validDirectCandidate(
            WonderlandCompanion companion,
            ServerPlayer owner,
            @Nullable LivingEntity entity,
            Vec3 center,
            double radius,
            CompanionCombatStyle style) {
        if (entity == null || !isBasicValidTarget(companion, owner, entity, style)) return false;
        return entity.position().distanceToSqr(center) <= (radius + 4.0) * (radius + 4.0);
    }

    private static boolean isValidThreat(
            WonderlandCompanion companion,
            ServerPlayer owner,
            LivingEntity entity,
            CompanionCombatStyle style,
            boolean proactiveHunt,
            @Nullable LivingEntity hurtBy,
            @Nullable LivingEntity ownerLast,
            @Nullable LivingEntity compHurtBy) {
        if (!isBasicValidTarget(companion, owner, entity, style)) return false;
        if (entity == hurtBy || entity == ownerLast || entity == compHurtBy) return true;
        if (entity instanceof Mob mob) {
            if (mob.getTarget() == owner || mob.getTarget() == companion) return true;
            if (proactiveHunt && (mob instanceof Enemy || isBossEntity(mob))) return true;
        }
        return false;
    }

    private static boolean isBasicValidTarget(
            WonderlandCompanion companion,
            ServerPlayer owner,
            @Nullable LivingEntity entity,
            CompanionCombatStyle style) {
        if (entity == null || !entity.isAlive() || entity.isInvulnerable() || entity.level() != companion.level()) {
            return false;
        }
        if (entity == owner || entity == companion || entity instanceof Player
                || entity instanceof WonderlandCompanion || entity instanceof RabbitMessenger) {
            return false;
        }
        if (entity instanceof OwnableEntity ownable && owner.getUUID().equals(ownable.getOwnerUUID())) {
            return false;
        }
        // In melee mode, avoid detonating Creepers right on top of the player; Ranged can safely snipe them
        if (entity instanceof Creeper && style == CompanionCombatStyle.MELEE) {
            return false;
        }
        return true;
    }

    private static int countNearbyHostiles(WonderlandCompanion companion, double radius) {
        return companion.level().getEntitiesOfClass(
                Mob.class,
                companion.getBoundingBox().inflate(radius, 3.0, radius),
                m -> m.isAlive() && (m instanceof Enemy || isBossEntity(m)) && !(m instanceof Creeper)).size();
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
