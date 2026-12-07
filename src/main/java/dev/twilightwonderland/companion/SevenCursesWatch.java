package dev.twilightwonderland.companion;

import com.google.common.collect.LinkedHashMultimap;
import com.google.common.collect.Multimap;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.config.WonderlandConfig;
import dev.twilightwonderland.item.RabbitCharmItem;
import dev.twilightwonderland.item.WonderlandItems;
import dev.twilightwonderland.sen.PlayerSen;
import net.minecraft.ChatFormatting;
import net.minecraft.advancements.Advancement;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobType;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHealEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.living.ShieldBlockEvent;
import net.minecraftforge.event.entity.player.AdvancementEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.event.entity.player.CriticalHitEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.SlotContext;
import top.theillusivec4.curios.api.SlotResult;
import top.theillusivec4.curios.api.type.inventory.IDynamicStackHandler;

import javax.annotation.Nullable;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Bound Zero-Hour Watch ("停在零时的白兔" ⇄ "去往未来的白兔") 6-stage offense-to-defense reversal system.
 *
 * <p>Unreversed marks provide restrained, mechanics-driven offensive traits. As each Twilight Forest
 * milestone is conquered, the corresponding mark permanently flips into a defensive/survival trait.
 * Stage VI reversed acts as an automatic lethal-damage shell revive (no manifested rabbit required)
 * at the cost of immediately shattering the watch into the Future Rabbit mental pollution state.
 * While shattered/rewinding, all 6 marks suspend until the clock crawls back to 00:00.
 */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID)
public final class SevenCursesWatch {
    public static final String SLOT_CHARM = "charm";

    private static final Map<UUID, CombatState> STATES = new HashMap<>();

    public enum Stage {
        NAGA("naga", List.of(tf("progress_naga"))),
        LICH("lich", List.of(tf("progress_lich"))),
        LABYRINTH("labyrinth", List.of(tf("progress_labyrinth"), tf("progress_hydra"))),
        UR_GHAST("ur_ghast", List.of(tf("progress_ur_ghast"), tf("progress_knights"))),
        GLACIER("glacier", List.of(tf("progress_glacier"), tf("progress_yeti"))),
        HIGHLANDS("highlands", List.of(tf("progress_troll"), tf("progress_merge")));

        private final String key;
        private final List<ResourceLocation> advancements;

        Stage(String key, List<ResourceLocation> advancements) {
            this.key = key;
            this.advancements = advancements;
        }

        public String key() {
            return key;
        }

        public int bit() {
            return 1 << ordinal();
        }

        public List<ResourceLocation> advancements() {
            return advancements;
        }

        public String offenseTooltipKey() {
            return "tooltip.twilight_wonderland.watch_offense." + key;
        }

        public String defenseTooltipKey() {
            return "tooltip.twilight_wonderland.watch_defense." + key;
        }

        /** Legacy aliases kept for test/external clarity. */
        public String curseTooltipKey() {
            return offenseTooltipKey();
        }

        public String blessingTooltipKey() {
            return defenseTooltipKey();
        }
    }

    private static final class CombatState {
        // Stage I offense: per-target opening strike cooldown
        final Map<UUID, Long> openingStrikeCooldowns = new HashMap<>();
        // Stage I defense: off-beat step cooldown
        long stepCooldownUntil;
        // Stage II offense: kill haste cooldown
        long killHasteCooldownUntil;
        // Stage II defense: low-hp lock shield cooldown
        long zeroLockCooldownUntil;
        // Stage III offense: 3-hit combo tracking
        @Nullable UUID comboTarget;
        int comboCount;
        long comboExpiresAt;
        float lastMeleeCharge = 1.0F;
        long lastMeleeChargeTick = -100L;
        // Stage III defense: delayed damage pool
        float delayedPool;
        int delayedStepsRemaining;
        long nextDelayedTickAt;
        long lastDelayedMitigateTick = -100L;
        boolean applyingDelayedTick;
        // Stage IV offense: armor pierce cooldown
        long pierceCooldownUntil;
        // Stage IV defense: projectile deflect cooldown
        long deflectCooldownUntil;
        // Stage V defense: last hurt game tick for out-of-combat rewind heal
        long lastHurtTick = -1000L;
        // Stage VI offense: marked target for rabbit co-op & crit bonus
        @Nullable UUID markedTarget;
        long markedUntil;
        long markCritCooldownUntil;
        boolean nextHitCrit;
        long nextHitCritTick = -100L;

        void prune(long now) {
            if (openingStrikeCooldowns.size() > 16) {
                openingStrikeCooldowns.entrySet().removeIf(e -> e.getValue() <= now);
            }
        }
    }

    private static CombatState state(ServerPlayer player) {
        return STATES.computeIfAbsent(player.getUUID(), id -> new CombatState());
    }

    private static ResourceLocation tf(String path) {
        return new ResourceLocation("twilightforest", path);
    }

    public static boolean isEquipped(LivingEntity entity) {
        return CuriosApi.getCuriosInventory(entity)
                .map(inv -> inv.isEquipped(WonderlandItems.RABBIT_CHARM.get()))
                .orElse(false);
    }

    public static Optional<SlotResult> findEquipped(LivingEntity entity) {
        return CuriosApi.getCuriosInventory(entity)
                .resolve()
                .flatMap(inv -> inv.findFirstCurio(WonderlandItems.RABBIT_CHARM.get()));
    }

    public static boolean isWatchActive(ServerPlayer player) {
        return isEquipped(player) && !CompanionVessel.record(player).rewinding();
    }

    public static boolean isTargetMarkedForCompanion(ServerPlayer owner, LivingEntity target) {
        CombatState st = STATES.get(owner.getUUID());
        if (st == null || st.markedTarget == null) return false;
        return st.markedTarget.equals(target.getUUID())
                && owner.serverLevel().getGameTime() <= st.markedUntil
                && isWatchActive(owner)
                && !CompanionVessel.record(owner).hasStage(Stage.HIGHLANDS.ordinal());
    }

    /**
     * Welds a Rabbit Charm into the player's Curios 'charm' slot if they are not already wearing one.
     */
    public static boolean tryForceEquip(ServerPlayer player, ItemStack sourceStack) {
        if (sourceStack.isEmpty() || !sourceStack.is(WonderlandItems.RABBIT_CHARM.get())) return false;
        if (isEquipped(player)) return false;

        return CuriosApi.getCuriosInventory(player).map(inv -> {
            if (inv.getCurios().isEmpty()) inv.reset();
            var handlerOpt = inv.getStacksHandler(SLOT_CHARM);
            if (handlerOpt.isEmpty()) return false;
            IDynamicStackHandler stacks = handlerOpt.get().getStacks();
            if (stacks.getSlots() <= 0) return false;

            int targetSlot = -1;
            for (int i = 0; i < stacks.getSlots(); i++) {
                if (stacks.getStackInSlot(i).isEmpty()) {
                    targetSlot = i;
                    break;
                }
            }

            ItemStack toEquip = sourceStack.copyWithCount(1);
            refreshProgressMask(player);
            CompanionVessel.syncCharmStack(toEquip, CompanionVessel.record(player));

            if (targetSlot >= 0) {
                stacks.setStackInSlot(targetSlot, toEquip);
            } else {
                ItemStack displaced = stacks.getStackInSlot(0).copy();
                stacks.setStackInSlot(0, toEquip);
                if (!displaced.isEmpty() && !player.getInventory().add(displaced)) {
                    ItemEntity drop = player.drop(displaced, false);
                    if (drop != null) {
                        drop.setTarget(player.getUUID());
                        drop.setNoPickUpDelay();
                    }
                }
            }

            sourceStack.shrink(1);
            player.playNotifySound(SoundEvents.CHAIN_PLACE, SoundSource.PLAYERS, 0.85F, 0.75F);
            player.playNotifySound(SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 0.7F, 0.65F);
            player.sendSystemMessage(Component.translatable("message.twilight_wonderland.watch_bound_forever")
                    .withStyle(ChatFormatting.DARK_PURPLE));
            return true;
        }).orElse(false);
    }

    public static int computeAdvancementMask(ServerPlayer player) {
        MinecraftServer server = player.server;
        int mask = 0;
        for (Stage stage : Stage.values()) {
            for (ResourceLocation id : stage.advancements()) {
                Advancement adv = server.getAdvancements().getAdvancement(id);
                if (adv != null && player.getAdvancements().getOrStartProgress(adv).isDone()) {
                    mask |= stage.bit();
                    break;
                }
            }
        }
        return mask;
    }

    /** Recomputes and persists the player's Twilight Forest progression reversal mask; returns newly unlocked bits. */
    public static int refreshProgressMask(ServerPlayer player) {
        CompanionRecord rec = CompanionVessel.record(player);
        int oldMask = rec.progressMask();
        int computed = oldMask | computeAdvancementMask(player);
        if (rec.setProgressMask(computed)) {
            CompanionVessel.saveRecord(player);
            return computed & ~oldMask;
        }
        return 0;
    }

    /**
     * Passive attribute modifiers: only Stage VI reversed grants permanent toughness & knockback stability;
     * suspended whenever the watch is shattered into "Future Rabbit" state.
     */
    public static Multimap<Attribute, AttributeModifier> buildAttributeModifiers(
            SlotContext slotContext, UUID slotUuid, ItemStack stack) {
        Multimap<Attribute, AttributeModifier> map = LinkedHashMultimap.create();
        if (!SLOT_CHARM.equals(slotContext.identifier())) return map;
        if (RabbitCharmItem.isFutureState(stack)) return map;

        int mask = getMaskFromStack(stack);
        boolean stage6Defense = (mask & Stage.HIGHLANDS.bit()) != 0;
        if (stage6Defense) {
            map.put(Attributes.ARMOR_TOUGHNESS, new AttributeModifier(
                    modifierId(slotUuid, "highlands_toughness"),
                    "Zero-Hour Watch Shell Toughness",
                    2.0D,
                    AttributeModifier.Operation.ADDITION));
            map.put(Attributes.KNOCKBACK_RESISTANCE, new AttributeModifier(
                    modifierId(slotUuid, "highlands_kb"),
                    "Zero-Hour Watch Shell Anchor",
                    0.20D,
                    AttributeModifier.Operation.ADDITION));
        }
        return map;
    }

    // ---- Pure deterministic helpers (used by runtime & unit tests) ----

    public static float applyOpeningStrike(float damage, float targetHealth, float targetMaxHealth) {
        if (targetMaxHealth > 0.0F && targetHealth / targetMaxHealth > 0.80F) {
            return damage * 1.15F;
        }
        return damage;
    }

    public static float applyExecuteBonus(float damage, float targetHealth, float targetMaxHealth) {
        if (targetMaxHealth > 0.0F && targetHealth / targetMaxHealth < 0.35F) {
            return damage * 1.12F;
        }
        return damage;
    }

    public static float computeComboBonus(float baseDamage) {
        return Math.min(baseDamage * 0.10F, 3.5F);
    }

    public static float applyRiftPursuit(float damage, boolean targetImpaired, boolean ownerLowSen) {
        if (targetImpaired && ownerLowSen) return damage * 1.12F;
        if (targetImpaired || ownerLowSen) return damage * 1.10F;
        return damage;
    }

    public static float adjustHealing(float baseHeal, int progressMask, boolean rewinding) {
        if (rewinding) return baseHeal;
        boolean reversed = (progressMask & Stage.GLACIER.bit()) != 0;
        return reversed ? baseHeal * 1.20F : baseHeal;
    }

    public static float adjustElementalOrProjectileDamage(float baseDamage, int progressMask, boolean rewinding,
                                                          boolean isProjectile, boolean isFireOrExplosion, boolean deflectReady) {
        if (rewinding) return baseDamage;
        boolean reversed = (progressMask & Stage.UR_GHAST.bit()) != 0;
        if (!reversed) return baseDamage;
        if (isProjectile && deflectReady) {
            return baseDamage * 0.40F;
        }
        if (isProjectile || isFireOrExplosion) {
            return baseDamage * 0.75F;
        }
        return baseDamage;
    }

    public static int getMaskFromStack(ItemStack stack) {
        CompoundTag mirror = stack.getTagElement(CompanionVessel.CHARM_MIRROR_TAG);
        return mirror == null ? 0 : (mirror.getInt("ProgMask") & 0x3F);
    }

    private static UUID modifierId(UUID slotUuid, String salt) {
        String key = slotUuid + ":" + TwilightWonderland.MOD_ID + ":" + salt;
        return UUID.nameUUIDFromBytes(key.getBytes(StandardCharsets.UTF_8));
    }

    // ---- Combat & progression Forge events ----

    @SubscribeEvent
    public static void onAttackEntity(AttackEntityEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player instanceof FakePlayer) return;
        if (!isWatchActive(player)) return;
        CombatState st = state(player);
        st.lastMeleeCharge = player.getAttackStrengthScale(0.5F);
        st.lastMeleeChargeTick = player.serverLevel().getGameTime();
    }

    @SubscribeEvent
    public static void onCriticalHit(CriticalHitEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player instanceof FakePlayer) return;
        boolean isCrit = event.getResult() == Event.Result.ALLOW
                || (event.getResult() == Event.Result.DEFAULT && event.isVanillaCritical());
        if (!isCrit) return;
        CombatState st = state(player);
        st.nextHitCrit = true;
        st.nextHitCritTick = player.serverLevel().getGameTime();
    }

    @SubscribeEvent(priority = EventPriority.NORMAL)
    public static void onLivingHurt(LivingHurtEvent event) {
        if (event.getAmount() <= 0.0F) return;

        // 1) Offense hooks: player is the attacker
        if (event.getSource().getEntity() instanceof ServerPlayer attacker
                && !(attacker instanceof FakePlayer)
                && event.getEntity() != attacker
                && isWatchActive(attacker)) {
            handlePlayerOffense(attacker, event);
        }

        // 2) Defense hooks: player is the victim
        if (event.getEntity() instanceof ServerPlayer victim
                && !(victim instanceof FakePlayer)
                && isWatchActive(victim)) {
            handlePlayerDefense(victim, event);
        }
    }

    private static void handlePlayerOffense(ServerPlayer player, LivingHurtEvent event) {
        LivingEntity target = event.getEntity();
        CompanionRecord rec = CompanionVessel.record(player);
        int mask = rec.progressMask();
        long now = player.serverLevel().getGameTime();
        CombatState st = state(player);
        st.prune(now);

        float damage = event.getAmount();
        boolean isProjectile = event.getSource().is(DamageTypeTags.IS_PROJECTILE);
        boolean fullChargeMelee = (now - st.lastMeleeChargeTick <= 2) && st.lastMeleeCharge >= 0.85F;

        // Stage I (Naga) Offense: Opening Strike (>80% HP -> +15% dmg & 2s Slowness I, 8s per-target CD)
        if ((mask & Stage.NAGA.bit()) == 0) {
            long readyAt = st.openingStrikeCooldowns.getOrDefault(target.getUUID(), 0L);
            if (now >= readyAt && target.getMaxHealth() > 0.0F && target.getHealth() / target.getMaxHealth() > 0.80F) {
                damage = applyOpeningStrike(damage, target.getHealth(), target.getMaxHealth());
                st.openingStrikeCooldowns.put(target.getUUID(), now + 160L);
                target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 40, 0, false, true, true));
            }
        }

        // Stage II (Lich) Offense: Countdown Hand (<35% HP -> +12% dmg)
        if ((mask & Stage.LICH.bit()) == 0) {
            damage = applyExecuteBonus(damage, target.getHealth(), target.getMaxHealth());
        }

        // Stage III (Labyrinth) Offense: Clockwork 3-Hit Combo (full-charge melee or projectile)
        if ((mask & Stage.LABYRINTH.bit()) == 0 && (isProjectile || fullChargeMelee)) {
            if (target.getUUID().equals(st.comboTarget) && now <= st.comboExpiresAt) {
                st.comboCount++;
            } else {
                st.comboTarget = target.getUUID();
                st.comboCount = 1;
            }
            st.comboExpiresAt = now + 60L;
            if (st.comboCount >= 3) {
                damage += computeComboBonus(damage);
                st.comboCount = 0;
                st.comboTarget = null;
                player.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.55F, 1.65F);
            }
        }

        // Stage IV (Ur-Ghast) Offense: Etching Needle (armored or blocking target -> +1.5 / +2.0 flat bonus, 1.5s CD)
        if ((mask & Stage.UR_GHAST.bit()) == 0 && now >= st.pierceCooldownUntil) {
            int armor = target.getArmorValue();
            if (armor > 0 || target.isBlocking()) {
                float bonus = (target.getMobType() == MobType.UNDEAD || armor >= 12) ? 2.0F : 1.5F;
                damage += bonus;
                st.pierceCooldownUntil = now + 30L;
            }
        }

        // Stage V (Glacier) Offense: Rift Pursuit (debuffed target OR owner low SEN -> +10% / +12%)
        if ((mask & Stage.GLACIER.bit()) == 0) {
            boolean targetImpaired = target.isOnFire() || target.getActiveEffects().stream()
                    .anyMatch(eff -> eff.getEffect().getCategory() == MobEffectCategory.HARMFUL);
            boolean ownerLowSen = PlayerSen.get(player) <= WonderlandConfig.LOW_SEN_THRESHOLD.get();
            damage = applyRiftPursuit(damage, targetImpaired, ownerLowSen);
            // Lv.3 deep-sync madness bonus while low SEN
            if (ownerLowSen && rec.covenantLevel() >= 3 && rec.syncBoostTicks() > 0) {
                damage *= 1.06F;
            }
        }

        // Stage VI (Highlands) Offense: Twin-Hand Mark (rabbit manifested within 16 blocks)
        if ((mask & Stage.HIGHLANDS.bit()) == 0) {
            WonderlandCompanion active = CompanionVessel.active(player);
            if (active != null && active.isAlive() && active.level() == player.level()
                    && active.distanceToSqr(player) <= 16.0 * 16.0) {
                boolean wasMarked = target.getUUID().equals(st.markedTarget) && now <= st.markedUntil;
                boolean critHit = st.nextHitCrit && (now - st.nextHitCritTick <= 2);
                if (wasMarked && critHit && now >= st.markCritCooldownUntil) {
                    damage *= 1.10F;
                    st.markCritCooldownUntil = now + 80L;
                }
                st.markedTarget = target.getUUID();
                st.markedUntil = now + 100L;
            }
        }

        st.nextHitCrit = false;
        event.setAmount(damage);
    }

    private static void handlePlayerDefense(ServerPlayer player, LivingHurtEvent event) {
        DamageSource source = event.getSource();
        if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return;

        CombatState st = state(player);
        if (st.applyingDelayedTick) return;

        long now = player.serverLevel().getGameTime();
        st.lastHurtTick = now;

        int mask = CompanionVessel.record(player).progressMask();
        float damage = event.getAmount();

        // Stage I (Naga) Defense: Off-Beat Step (direct mob hit -> -20% dmg & 2.5s Speed I, 8s CD)
        if ((mask & Stage.NAGA.bit()) != 0
                && source.getEntity() instanceof LivingEntity
                && !source.is(DamageTypeTags.IS_PROJECTILE)
                && now >= st.stepCooldownUntil) {
            damage *= 0.80F;
            st.stepCooldownUntil = now + 160L;
            player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 50, 0, true, false, true));
        }

        // Stage IV (Ur-Ghast) Defense: Deflecting Lid (-25% proj/fire/explosion; 12s auto-deflect -60% proj)
        if ((mask & Stage.UR_GHAST.bit()) != 0) {
            boolean isProj = source.is(DamageTypeTags.IS_PROJECTILE);
            boolean isFireOrExpl = source.is(DamageTypeTags.IS_FIRE) || source.is(DamageTypeTags.IS_EXPLOSION);
            boolean deflectReady = isProj && now >= st.deflectCooldownUntil;
            float adjusted = adjustElementalOrProjectileDamage(damage, mask, false, isProj, isFireOrExpl, deflectReady);
            if (deflectReady) {
                st.deflectCooldownUntil = now + 240L;
                player.playNotifySound(SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.PLAYERS, 0.7F, 1.45F);
            }
            damage = adjusted;
        }

        // Stage II (Lich) Defense: Zero Lock (dropping below 35% HP -> -25% dmg & 4 absorption for 6s, 25s CD)
        if ((mask & Stage.LICH.bit()) != 0 && now >= st.zeroLockCooldownUntil) {
            float threshold = player.getMaxHealth() * 0.35F;
            if (player.getHealth() <= threshold || (player.getHealth() - damage) <= threshold) {
                damage *= 0.75F;
                st.zeroLockCooldownUntil = now + 500L;
                player.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, 120, 0, true, false, true));
                player.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.65F, 0.85F);
            }
        }

        // Stage III (Labyrinth) Defense: Delayed Pain (hits > 4 dmg defer 30% over 4s; heal/block shaves 35%)
        if ((mask & Stage.LABYRINTH.bit()) != 0 && damage > 4.0F) {
            float deferred = damage * 0.30F;
            damage -= deferred;
            st.delayedPool = Math.min(st.delayedPool + deferred, player.getMaxHealth() * 0.60F);
            st.delayedStepsRemaining = 4;
            if (st.nextDelayedTickAt <= now) {
                st.nextDelayedTickAt = now + 20L;
            }
        }

        event.setAmount(damage);
    }

    @SubscribeEvent
    public static void onShieldBlock(ShieldBlockEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !isWatchActive(player)) return;
        shaveDelayedPool(player);
    }

    @SubscribeEvent
    public static void onLivingHeal(LivingHealEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !isEquipped(player)) return;
        CompanionRecord rec = CompanionVessel.record(player);
        event.setAmount(adjustHealing(event.getAmount(), rec.progressMask(), rec.rewinding()));
        if (!rec.rewinding()) {
            shaveDelayedPool(player);
        }
    }

    private static void shaveDelayedPool(ServerPlayer player) {
        CombatState st = STATES.get(player.getUUID());
        if (st == null || st.delayedPool <= 0.05F) return;
        long now = player.serverLevel().getGameTime();
        if (now - st.lastDelayedMitigateTick < 15L) return;
        st.lastDelayedMitigateTick = now;
        st.delayedPool *= 0.65F;
        if (st.delayedPool < 0.25F) {
            st.delayedPool = 0.0F;
            st.delayedStepsRemaining = 0;
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onLivingDeath(LivingDeathEvent event) {
        // Stage II Offense: kill haste trigger
        if (event.getSource().getEntity() instanceof ServerPlayer killer
                && !(killer instanceof FakePlayer)
                && event.getEntity() != killer
                && isWatchActive(killer)) {
            int mask = CompanionVessel.record(killer).progressMask();
            if ((mask & Stage.LICH.bit()) == 0) {
                CombatState st = state(killer);
                long now = killer.serverLevel().getGameTime();
                if (now >= st.killHasteCooldownUntil) {
                    st.killHasteCooldownUntil = now + 80L;
                    killer.addEffect(new MobEffectInstance(MobEffects.DIG_SPEED, 60, 0, true, false, true));
                }
            }
        }

        // Stage VI Defense: Watch-Shell Revive Armor (NO rabbit manifestation required!)
        if (!(event.getEntity() instanceof ServerPlayer player) || player instanceof FakePlayer) return;
        if (tryTriggerReviveArmor(player, event.getSource())) {
            event.setCanceled(true);
        }
    }

    /**
     * Triggers Stage VI reversed Shell Revive Armor if the player wears an active, non-shattered
     * Zero-Hour Watch with Stage VI reversed. Does not require the rabbit companion to be manifested;
     * shatters the watch straight into the Future Rabbit meltdown state.
     */
    public static boolean tryTriggerReviveArmor(ServerPlayer player, DamageSource source) {
        if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return false;
        if (!isWatchActive(player)) return false;

        CompanionRecord rec = CompanionVessel.record(player);
        if ((rec.progressMask() & Stage.HIGHLANDS.bit()) == 0) return false;

        CombatState st = state(player);
        st.delayedPool = 0.0F;
        st.delayedStepsRemaining = 0;

        float reviveHp = Math.max(4.0F, Math.min(player.getMaxHealth(), player.getMaxHealth() * 0.20F));
        player.setHealth(reviveHp);
        player.clearFire();
        player.invulnerableTime = 40;
        player.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 40, 1, true, false, true));

        if (player.level() instanceof ServerLevel server) {
            server.sendParticles(ParticleTypes.REVERSE_PORTAL,
                    player.getX(), player.getY() + 1.0, player.getZ(),
                    28, 0.45, 0.6, 0.45, 0.08);
            server.sendParticles(ParticleTypes.ASH,
                    player.getX(), player.getY() + 1.0, player.getZ(),
                    20, 0.5, 0.5, 0.5, 0.04);
        }
        player.playNotifySound(SoundEvents.GLASS_BREAK, SoundSource.PLAYERS, 0.9F, 0.7F);
        CompanionVessel.shatterWatchIntoFuture(player, true);
        return true;
    }

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END
                || !(event.player instanceof ServerPlayer player)
                || player instanceof FakePlayer
                || !player.isAlive()) {
            return;
        }
        CombatState st = STATES.get(player.getUUID());
        long now = player.serverLevel().getGameTime();

        // Process Stage III Defense delayed pain pool
        if (st != null && st.delayedPool > 0.05F && st.delayedStepsRemaining > 0 && now >= st.nextDelayedTickAt) {
            if (player.isBlocking()) {
                shaveDelayedPool(player);
            }
            if (st.delayedPool > 0.05F && st.delayedStepsRemaining > 0) {
                float slice = st.delayedPool / st.delayedStepsRemaining;
                st.delayedPool = Math.max(0.0F, st.delayedPool - slice);
                st.delayedStepsRemaining--;
                st.nextDelayedTickAt = now + 20L;
                st.applyingDelayedTick = true;
                try {
                    player.hurt(player.damageSources().magic(), slice);
                } finally {
                    st.applyingDelayedTick = false;
                }
            }
        }

        // Process Stage V Defense out-of-combat rewind heal (every 3s, 6s out of combat, soft cap 70% HP)
        if (player.tickCount % 60 == 0 && isWatchActive(player)) {
            int mask = CompanionVessel.record(player).progressMask();
            if ((mask & Stage.GLACIER.bit()) != 0) {
                long lastHurt = st == null ? -1000L : st.lastHurtTick;
                float cap = player.getMaxHealth() * 0.70F;
                if (now - lastHurt >= 120L && player.getHealth() < cap) {
                    float healAmt = Math.min(1.0F, cap - player.getHealth());
                    if (healAmt > 0.01F) {
                        player.heal(healAmt);
                    }
                }
            }
        }
    }

    @SubscribeEvent
    public static void onAdvancementEarned(AdvancementEvent.AdvancementEarnEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !isEquipped(player)) return;
        int newlyUnlocked = refreshProgressMask(player);
        if (newlyUnlocked != 0) {
            announceReversals(player, newlyUnlocked);
        }
    }

    public static void announceReversals(ServerPlayer player, int newlyUnlockedBits) {
        CompanionRecord rec = CompanionVessel.record(player);
        WonderlandCompanion active = CompanionVessel.active(player);
        int highestTier = -1;
        for (Stage stage : Stage.values()) {
            if ((newlyUnlockedBits & stage.bit()) != 0) {
                int reached = rec.addBond(6);
                if (reached > highestTier) highestTier = reached;

                player.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.8F, 1.55F);
                player.sendSystemMessage(Component.translatable(
                        "message.twilight_wonderland.watch_mark_reversed",
                        Component.translatable(stage.defenseTooltipKey()))
                        .withStyle(ChatFormatting.LIGHT_PURPLE));
                CompanionSync.sendRabbitLine(player, Component.translatable(
                        "dialogue.twilight_wonderland.companion.reversal." + stage.key())
                        .withStyle(ChatFormatting.WHITE));
            }
        }
        CompanionVessel.saveRecord(player);
        if (highestTier > 0) {
            CompanionSync.announceCalibrationRankUp(player, active, highestTier);
        }
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        STATES.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onStopped(ServerStoppedEvent event) {
        STATES.clear();
    }

    private SevenCursesWatch() {}
}
