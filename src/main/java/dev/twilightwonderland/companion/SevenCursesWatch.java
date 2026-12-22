package dev.twilightwonderland.companion;

import com.google.common.collect.LinkedHashMultimap;
import com.google.common.collect.Multimap;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.config.WonderlandConfig;
import dev.twilightwonderland.hallucination.HallucinationSystem;
import dev.twilightwonderland.item.RabbitCharmItem;
import dev.twilightwonderland.item.WonderlandItems;
import dev.twilightwonderland.mixin.MobEffectInstanceAccessor;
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
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobType;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.event.entity.living.LivingChangeTargetEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.living.LivingKnockBackEvent;
import net.minecraftforge.event.entity.living.MobEffectEvent;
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
 * Bound Zero-Hour Watch ("停在零点的白兔" ⇄ "去往未来的白兔") 6-stage offense-to-reversal system.
 *
 * <p>Unreversed marks provide restrained offensive traits. As each Twilight Forest milestone is
 * conquered, the corresponding mark permanently flips into an anomalous/foreshadowing body trait:
 * <ol>
 *   <li>Stage I (Naga): Keep one red HP, convert remaining health into a healable violet pool
 *       capped by the unclamped panel. Independently reduce incoming damage by 10/30/60/90% by SEN.</li>
 *   <li>Stage II (Lich): Fall damage increased by +90% (settled normally with damage reduction).</li>
 *   <li>Stage III (Labyrinth/Hydra): Armor value doubled.</li>
 *   <li>Stage IV (Ur-Ghast/Knights): Armor durability loss reduced by 50%.</li>
 *   <li>Stage V (Glacier/Yeti): Newly gained potion durations (beneficial & harmful) doubled,
 *       excluding infinite, instantaneous, and beacon/ambient effects.</li>
 *   <li>Stage VI (Highlands/Troll): On player death while the White Rabbit is NOT manifested,
 *       preferentially shatters "Rabbit at Midnight" before totems and grants 10 seconds of
 *       high-priority phase invulnerability.</li>
 * </ol>
 * While shattered/rewinding, all 6 marks suspend until the clock crawls back to 00:00.
 */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID)
public final class SevenCursesWatch {
    public static final String SLOT_CHARM = "charm";
    public static final UUID WATCH_ONE_HP_MOD_ID =
            UUID.nameUUIDFromBytes("twilight_wonderland:watch_one_hp_clamp".getBytes(StandardCharsets.UTF_8));

    public record PoolDamage(float temporarySpent, float baseSpent, float redHealthDamage) {}

    public static PoolDamage allocatePoolDamage(float damage, float temporaryPool, float basePool) {
        float remaining = Math.max(0.0F, damage);
        float temporarySpent = Math.min(Math.max(0.0F, temporaryPool), remaining);
        remaining -= temporarySpent;
        float baseSpent = Math.min(Math.max(0.0F, basePool), remaining);
        remaining -= baseSpent;
        return new PoolDamage(temporarySpent, baseSpent, remaining);
    }

    private static final Map<UUID, CombatState> STATES = new HashMap<>();

    public enum Stage {
        NAGA("naga", List.of(milestone("progress_naga"))),
        LICH("lich", List.of(milestone("progress_lich"))),
        LABYRINTH("labyrinth", List.of(milestone("progress_labyrinth"), milestone("progress_hydra"))),
        UR_GHAST("ur_ghast", List.of(milestone("progress_ur_ghast"), milestone("progress_knights"))),
        GLACIER("glacier", List.of(milestone("progress_glacier"), milestone("progress_yeti"))),
        HIGHLANDS("highlands", List.of(milestone("progress_troll"), milestone("progress_merge")));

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

        public String curseTooltipKey() {
            return offenseTooltipKey();
        }

        public String blessingTooltipKey() {
            return defenseTooltipKey();
        }
    }

    private static final class CombatState {
        // Unreversed offense state
        final Map<UUID, Long> openingStrikeCooldowns = new HashMap<>();
        long killHasteCooldownUntil;
        @Nullable UUID comboTarget;
        int comboCount;
        long comboExpiresAt;
        float lastMeleeCharge = 1.0F;
        long lastMeleeChargeTick = -100L;
        long pierceCooldownUntil;
        @Nullable UUID markedTarget;
        long markedUntil;
        long markCritCooldownUntil;
        boolean nextHitCrit;
        long nextHitCritTick = -100L;

        // Reversed state helpers
        int armorDurabilityParity;
        boolean phaseInvisApplied;
        final Map<MobEffect, Long> lastDoubledEffectTick = new HashMap<>();

        void prune(long now) {
            if (openingStrikeCooldowns.size() > 16) {
                openingStrikeCooldowns.entrySet().removeIf(e -> e.getValue() <= now);
            }
            if (lastDoubledEffectTick.size() > 16) {
                lastDoubledEffectTick.entrySet().removeIf(e -> now - e.getValue() > 40L);
            }
        }
    }

    private static CombatState state(ServerPlayer player) {
        return STATES.computeIfAbsent(player.getUUID(), id -> new CombatState());
    }

    private static ResourceLocation milestone(String path) {
        return new ResourceLocation(TwilightWonderland.MOD_ID, path);
    }

    public static boolean isEquipped(LivingEntity entity) {
        if (entity instanceof ServerPlayer player && CompanionVessel.record(player).whiteRabbitSlain()) return false;
        return RabbitBodyWatchBridge.providesWatch(entity) || CuriosApi.getCuriosInventory(entity)
                .map(inv -> inv.isEquipped(WonderlandItems.RABBIT_CHARM.get()))
                .orElse(false);
    }

    public static Optional<SlotResult> findEquipped(LivingEntity entity) {
        return CuriosApi.getCuriosInventory(entity)
                .resolve()
                .flatMap(inv -> inv.findFirstCurio(WonderlandItems.RABBIT_CHARM.get()));
    }

    public static boolean isWatchActive(ServerPlayer player) {
        return player != null && isEquipped(player) && !CompanionVessel.record(player).rewinding();
    }

    /**
     * Checks on either server or client whether Stage I (Naga) 1-HP final clamp is currently active.
     */
    public static boolean isOneHpActive(Player player) {
        if (player == null || player instanceof FakePlayer) return false;
        if (player instanceof ServerPlayer serverPlayer) {
            return isWatchActive(serverPlayer) && CompanionVessel.record(serverPlayer).hasStage(Stage.NAGA.ordinal());
        }
        Optional<SlotResult> slot = findEquipped(player);
        if (slot.isEmpty()) return false;
        ItemStack stack = slot.get().stack();
        return !RabbitCharmItem.isFutureState(stack) && (getMaskFromStack(stack) & Stage.NAGA.bit()) != 0;
    }

    public static boolean isPhaseInvulnerable(ServerPlayer player) {
        if (player == null || player instanceof FakePlayer) return false;
        return CompanionVessel.record(player).phaseInvulnerable();
    }

    public static boolean isArmorDurabilityHalved(ServerPlayer player) {
        if (player == null || player instanceof FakePlayer) return false;
        return isWatchActive(player)
                && (CompanionVessel.record(player).progressMask() & Stage.UR_GHAST.bit()) != 0;
    }

    public static boolean isArmorStackOfPlayer(ItemStack stack, ServerPlayer player) {
        if (stack.isEmpty() || player == null) return false;
        for (ItemStack armor : player.getArmorSlots()) {
            if (armor == stack) return true;
        }
        return false;
    }

    public static int halveArmorDurabilityLoss(ServerPlayer player, int amount) {
        if (amount <= 0) return 0;
        CombatState st = state(player);
        int combined = amount + st.armorDurabilityParity;
        st.armorDurabilityParity = combined & 1;
        return combined >> 1;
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
        if (CompanionVessel.record(player).whiteRabbitSlain()
                || RuleFortyTwo.signedOff(player) || RuleFortyTwo.absent(player)) return false;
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
            CompanionVessel.onContractEquipmentChanged(player);
            player.playNotifySound(SoundEvents.CHAIN_PLACE, SoundSource.PLAYERS, 0.85F, 0.75F);
            player.playNotifySound(SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 0.7F, 0.65F);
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

    /** Recomputes and persists the player's Wonderland progression reversal mask; returns newly unlocked bits. */
    public static int refreshProgressMask(ServerPlayer player) {
        CompanionRecord rec = CompanionVessel.record(player);
        if (rec.whiteRabbitSlain()) return 0;
        int oldMask = rec.progressMask();
        int computed = oldMask | computeAdvancementMask(player);
        if (rec.setProgressMask(computed)) {
            CompanionVessel.commitChanges(player);
            return computed & ~oldMask;
        }
        return 0;
    }

    /**
     * Passive attribute modifiers applied via Curios (suspended whenever shattered into Future Rabbit):
     * - Stage I (Naga) reversed: MAX_HEALTH MULTIPLY_TOTAL -1.0 (clamps attribute to 1.0 alongside mixin)
     * - Stage III (Labyrinth) reversed: ARMOR MULTIPLY_TOTAL +1.0 (doubles armor value)
     */
    public static Multimap<Attribute, AttributeModifier> buildAttributeModifiers(
            SlotContext slotContext, UUID slotUuid, ItemStack stack) {
        Multimap<Attribute, AttributeModifier> map = LinkedHashMultimap.create();
        if (!SLOT_CHARM.equals(slotContext.identifier())) return map;
        if (RabbitCharmItem.isFutureState(stack)) return map;

        int mask = getMaskFromStack(stack);
        if ((mask & Stage.NAGA.bit()) != 0) {
            map.put(Attributes.MAX_HEALTH, new AttributeModifier(
                    WATCH_ONE_HP_MOD_ID,
                    "Zero-Hour Watch 1-HP Shell Clamp",
                    -1.0D,
                    AttributeModifier.Operation.MULTIPLY_TOTAL));
        }
        if ((mask & Stage.LABYRINTH.bit()) != 0) {
            map.put(Attributes.ARMOR, new AttributeModifier(
                    modifierId(slotUuid, "labyrinth_double_armor"),
                    "Zero-Hour Watch Double Shell Armor",
                    1.0D,
                    AttributeModifier.Operation.MULTIPLY_TOTAL));
        }
        return map;
    }

    /**
     * Computes the player's true panel max health across all mods and items by evaluating
     * Attributes.MAX_HEALTH while excluding this watch's final 1-HP clamp modifier.
     */
    public static float computePanelMaxHealthWithoutClamp(ServerPlayer player) {
        AttributeInstance inst = player.getAttribute(Attributes.MAX_HEALTH);
        if (inst == null) return 20.0F;
        if (inst.getModifier(WATCH_ONE_HP_MOD_ID) == null) return (float) inst.getValue();
        double base = inst.getBaseValue();
        for (AttributeModifier mod : inst.getModifiers(AttributeModifier.Operation.ADDITION)) {
            if (!WATCH_ONE_HP_MOD_ID.equals(mod.getId())) {
                base += mod.getAmount();
            }
        }
        double value = base;
        for (AttributeModifier mod : inst.getModifiers(AttributeModifier.Operation.MULTIPLY_BASE)) {
            if (!WATCH_ONE_HP_MOD_ID.equals(mod.getId())) {
                value += base * mod.getAmount();
            }
        }
        for (AttributeModifier mod : inst.getModifiers(AttributeModifier.Operation.MULTIPLY_TOTAL)) {
            if (!WATCH_ONE_HP_MOD_ID.equals(mod.getId())) {
                value *= 1.0D + mod.getAmount();
            }
        }
        return (float) inst.getAttribute().sanitizeValue(value);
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

    /** Damage taken, independent of the watch's capacity, current balance and healing. */
    public static float senDamageMultiplier(int sen) {
        if (sen <= 25) return 0.10F;
        if (sen <= 50) return 0.40F;
        if (sen <= 75) return 0.70F;
        return 0.90F;
    }

    /** Apply the Lich's fall penalty and the Naga's SEN reduction once, before absorption. */
    public static float adjustIncomingWatchDamage(float baseDamage, int progressMask, boolean rewinding,
                                                  int sen, boolean isFall) {
        if (rewinding || baseDamage <= 0.0F) return baseDamage;
        float dmg = baseDamage;
        if (isFall && (progressMask & Stage.LICH.bit()) != 0) {
            dmg *= 1.90F;
        }
        return (progressMask & Stage.NAGA.bit()) != 0 ? dmg * senDamageMultiplier(sen) : dmg;
    }

    /**
     * Stage V (Glacier) reversed potion doubling helper (excludes infinite, instantaneous, ambient).
     */
    public static int computeDoubledEffectDuration(int originalDuration, boolean infinite,
                                                   boolean instantaneous, boolean ambient) {
        if (infinite || instantaneous || ambient || originalDuration <= 0) {
            return originalDuration;
        }
        long doubled = (long) originalDuration * 2L;
        return (int) Math.min(Integer.MAX_VALUE / 2, doubled);
    }

    public static int getMaskFromStack(ItemStack stack) {
        CompoundTag mirror = stack.getTagElement(CompanionVessel.CHARM_MIRROR_TAG);
        return mirror == null ? 0 : (mirror.getInt("ProgMask") & 0x3F);
    }

    private static UUID modifierId(UUID slotUuid, String salt) {
        String key = slotUuid + ":" + TwilightWonderland.MOD_ID + ":" + salt;
        return UUID.nameUUIDFromBytes(key.getBytes(StandardCharsets.UTF_8));
    }

    // ---- High-priority Phase Invulnerability guards ----

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onLivingAttack(LivingAttackEvent event) {
        if (event.getEntity() instanceof ServerPlayer player
                && isPhaseInvulnerable(player)
                && !event.getSource().is(DamageTypes.GENERIC_KILL)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onLivingDamage(LivingDamageEvent event) {
        if (event.getEntity() instanceof ServerPlayer player
                && isPhaseInvulnerable(player)
                && !event.getSource().is(DamageTypes.GENERIC_KILL)) {
            event.setAmount(0.0F);
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onLivingKnockBack(LivingKnockBackEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && isPhaseInvulnerable(player)) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onLivingChangeTarget(LivingChangeTargetEvent event) {
        if (event.getNewTarget() instanceof ServerPlayer player && isPhaseInvulnerable(player)) {
            event.setNewTarget(null);
            event.setCanceled(true);
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onEffectApplicable(MobEffectEvent.Applicable event) {
        if (event.getEntity() instanceof ServerPlayer player
                && isPhaseInvulnerable(player)
                && event.getEffectInstance().getEffect().getCategory() == MobEffectCategory.HARMFUL) {
            event.setResult(Event.Result.DENY);
        }
    }

    // ---- Stage V (Glacier) Reversed: Double all potion durations ----

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onEffectAdded(MobEffectEvent.Added event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player instanceof FakePlayer) return;
        if (!isWatchActive(player)) return;
        CompanionRecord rec = CompanionVessel.record(player);
        if ((rec.progressMask() & Stage.GLACIER.bit()) == 0) return;

        MobEffectInstance incoming = event.getEffectInstance();
        if (incoming == null) return;
        int original = incoming.getDuration();
        int doubled = computeDoubledEffectDuration(
                original,
                incoming.isInfiniteDuration(),
                incoming.getEffect().isInstantenous(),
                incoming.isAmbient());
        if (doubled == original) return;

        // Avoid infinite compounding from aura/beacon-like periodic refreshes
        MobEffectInstance old = event.getOldEffectInstance();
        long now = player.serverLevel().getGameTime();
        CombatState st = state(player);
        if (old != null && old.getAmplifier() == incoming.getAmplifier()) {
            long lastTick = st.lastDoubledEffectTick.getOrDefault(incoming.getEffect(), -1000L);
            if (now - lastTick <= 10L || Math.abs(old.getDuration() - original) <= 5) {
                return;
            }
        }
        st.lastDoubledEffectTick.put(incoming.getEffect(), now);
        ((MobEffectInstanceAccessor) incoming).twilightWonderland$setDuration(doubled);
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

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onLivingHurt(LivingHurtEvent event) {
        if (event.getEntity() instanceof ServerPlayer phased
                && isPhaseInvulnerable(phased)
                && !event.getSource().is(DamageTypes.GENERIC_KILL)) {
            event.setAmount(0.0F);
            event.setCanceled(true);
            return;
        }
        if (event.getAmount() <= 0.0F) return;

        // 1) Offense hooks (unreversed marks): player is the attacker
        if (event.getSource().getEntity() instanceof ServerPlayer attacker
                && !(attacker instanceof FakePlayer)
                && event.getEntity() != attacker
                && isWatchActive(attacker)) {
            handlePlayerOffense(attacker, event);
        }

        // 2) Reversed damage hooks: player is the victim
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

        // Stage III (Labyrinth) Offense: Clockwork 3-Hit Combo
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

        // Stage IV (Ur-Ghast) Offense: Etching Needle
        if ((mask & Stage.UR_GHAST.bit()) == 0 && now >= st.pierceCooldownUntil) {
            int armor = target.getArmorValue();
            if (armor > 0 || target.isBlocking()) {
                float bonus = (target.getMobType() == MobType.UNDEAD || armor >= 12) ? 2.0F : 1.5F;
                damage += bonus;
                st.pierceCooldownUntil = now + 30L;
            }
        }

        // Stage V (Glacier) Offense: Rift Pursuit
        if ((mask & Stage.GLACIER.bit()) == 0) {
            boolean targetImpaired = target.isOnFire() || target.getActiveEffects().stream()
                    .anyMatch(eff -> eff.getEffect().getCategory() == MobEffectCategory.HARMFUL);
            boolean ownerLowSen = PlayerSen.get(player) <= WonderlandConfig.LOW_SEN_THRESHOLD.get();
            damage = applyRiftPursuit(damage, targetImpaired, ownerLowSen);
            if (ownerLowSen && rec.covenantLevel() >= 3 && rec.syncBoostTicks() > 0) {
                damage *= 1.06F;
            }
        }

        // Stage VI (Highlands) Offense: Twin-Hand Mark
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

        int mask = CompanionVessel.record(player).progressMask();
        int sen = PlayerSen.get(player);
        boolean isFall = source.is(DamageTypeTags.IS_FALL);
        float adjusted = adjustIncomingWatchDamage(event.getAmount(), mask, false, sen, isFall);
        event.setAmount(adjusted);
    }

    public static boolean needsHealing(ServerPlayer player) {
        return player.isAlive() && isOneHpActive(player) && CompanionVessel.record(player).oneHpInitialized()
                && AbsorptionPools.watch(player) < basePoolCapacity(player);
    }

    public static float basePool(ServerPlayer player) {
        return isOneHpActive(player) ? AbsorptionPools.watch(player) : 0;
    }

    /** Absorption supplied by food, effects or other equipment remains temporary and refillable. */
    public static float temporaryAbsorptionPool(ServerPlayer player) {
        return totalExtraHealth(player) - AbsorptionPools.watch(player);
    }

    public static float totalExtraHealth(ServerPlayer player) {
        return RuleFortyTwo.ordinary(player);
    }

    public static float basePoolCapacity(ServerPlayer player) {
        return dev.twilightwonderland.relic.RabbitRelics.capacity(player);
    }

    /** Amount is already in watch HP. Relic charges and consumed slices pay this cost directly. */
    public static void refillWatch(ServerPlayer player, float amount) {
        if (!(amount > 0) || !Float.isFinite(amount) || !player.isAlive() || !isOneHpActive(player)) return;
        CompanionRecord rec = CompanionVessel.record(player);
        if (!rec.oneHpInitialized()) tickOneHpShell(player, rec);
        float current = AbsorptionPools.watch(player);
        float next = Math.min(basePoolCapacity(player), current + amount);
        if (next > current) AbsorptionPools.setWatch(player, next);
    }

    public static boolean spendBasePool(ServerPlayer player, float amount) {
        if (!(amount > 0.0F) || !Float.isFinite(amount) || !isOneHpActive(player)) return false;
        float current = AbsorptionPools.watch(player);
        if (current < amount) return false;
        AbsorptionPools.setWatch(player, current - amount);
        return true;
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

        // Stage VI Reversed fallback + active phase invulnerability guard
        if (!(event.getEntity() instanceof ServerPlayer player) || player instanceof FakePlayer) return;
        if (isPhaseInvulnerable(player) && !event.getSource().is(DamageTypes.GENERIC_KILL)) {
            if (player.getHealth() <= 0.0F) player.setHealth(1.0F);
            event.setCanceled(true);
            return;
        }
        if (tryTriggerPhaseRevive(player, event.getSource())) {
            event.setCanceled(true);
        }
    }

    /**
     * Stage VI (Highlands) reversed:
     * When the player would die AND the White Rabbit is NOT manifested on the field, preferentially
     * shatters "Rabbit at Midnight" (ahead of Totem of Undying) into "Rabbit Bound for Tomorrow"
     * and grants 10 seconds of high-priority phase invulnerability.
     */
    public static boolean tryTriggerPhaseRevive(ServerPlayer player, DamageSource source) {
        if (player == null || player instanceof FakePlayer) return false;
        if (source.is(DamageTypes.GENERIC_KILL)) return false;
        if (!isWatchActive(player)) return false;

        CompanionRecord rec = CompanionVessel.record(player);
        if ((rec.progressMask() & Stage.HIGHLANDS.bit()) == 0) return false;

        // Only triggers when the White Rabbit is NOT manifested on the field.
        if (CompanionVessel.active(player) != null) return false;

        // Shattering owns the transition out of the shell, including disposal of its remaining HP.
        CompanionVessel.shatterWatchIntoFuture(player, true);

        int phaseTicks = WonderlandConfig.WATCH_PHASE_INVULNERABILITY_TICKS.get();
        rec.startPhaseInvulnerability(phaseTicks);
        CompanionVessel.commitChanges(player);
        HallucinationSystem.sync(player, false);

        // Stabilize player with high-priority phase protection
        player.setHealth(Math.max(1.0F, Math.min(player.getMaxHealth(), 4.0F)));
        player.clearFire();
        player.setTicksFrozen(0);
        player.setAirSupply(player.getMaxAirSupply());
        player.fallDistance = 0.0F;
        player.invulnerableTime = Math.max(player.invulnerableTime, 40);
        clearHarmfulEffects(player);
        clearNearbyMobTargets(player);

        CombatState st = state(player);
        player.setInvisible(true);
        st.phaseInvisApplied = true;

        if (player.level() instanceof ServerLevel server) {
            server.sendParticles(ParticleTypes.REVERSE_PORTAL,
                    player.getX(), player.getY() + 1.0, player.getZ(),
                    32, 0.45, 0.65, 0.45, 0.08);
            server.sendParticles(ParticleTypes.ASH,
                    player.getX(), player.getY() + 1.0, player.getZ(),
                    24, 0.5, 0.5, 0.5, 0.04);
        }
        player.playNotifySound(SoundEvents.GLASS_BREAK, SoundSource.PLAYERS, 0.95F, 0.65F);
        player.playNotifySound(SoundEvents.BEACON_DEACTIVATE, SoundSource.PLAYERS, 0.75F, 0.7F);
        return true;
    }

    private static void clearHarmfulEffects(ServerPlayer player) {
        List<MobEffect> harmful = player.getActiveEffects().stream()
                .map(MobEffectInstance::getEffect)
                .filter(eff -> eff.getCategory() == MobEffectCategory.HARMFUL)
                .toList();
        for (MobEffect eff : harmful) {
            player.removeEffect(eff);
        }
    }

    private static void clearNearbyMobTargets(ServerPlayer player) {
        if (!(player.level() instanceof ServerLevel server)) return;
        for (Mob mob : server.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(32.0D))) {
            if (mob.getTarget() == player) {
                mob.setTarget(null);
            }
        }
    }

    public static void tick(ServerPlayer player) {
        if (!player.isAlive()) return;
        CompanionRecord rec = CompanionVessel.record(player);
        CombatState st = state(player);

        // Maintain high-priority phase invulnerability visual & safety state
        if (rec.phaseInvulnerable()) {
            player.clearFire();
            player.setTicksFrozen(0);
            player.setAirSupply(player.getMaxAirSupply());
            player.fallDistance = 0.0F;
            if (!player.isInvisible()) {
                player.setInvisible(true);
            }
            st.phaseInvisApplied = true;
            if (player.tickCount % 10 == 0) {
                clearNearbyMobTargets(player);
            }
        } else if (st.phaseInvisApplied) {
            st.phaseInvisApplied = false;
            if (!player.hasEffect(MobEffects.INVISIBILITY)) {
                player.setInvisible(false);
            }
            player.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.6F, 0.8F);
        }

        // Maintain Stage I (Naga) reversed 1-HP + temporary health conversion
        tickOneHpShell(player, rec);
    }

    private static void tickOneHpShell(ServerPlayer player, CompanionRecord rec) {
        boolean active = isOneHpActive(player);
        if (!active) {
            if (rec.oneHpInitialized()) {
                restoreFromOneHpMode(player, rec, true);
            }
            return;
        }

        float cap = basePoolCapacity(player);
        float health = player.getHealth();
        if (!rec.oneHpInitialized()) {
            // A staged balance survives Curios applying the clamp before our first tick.
            float excess = health > 1 ? health - 1 : rec.watchBaseHpPool();
            if (health > 1) player.setHealth(1);
            AbsorptionPools.setWatch(player, Math.min(cap, excess));
            return;
        }

        // A shrinking panel / expiring 115 slice trims only violet HP, never another mod's hearts.
        float next = Math.min(cap, AbsorptionPools.watch(player) + Math.max(0, health - 1));
        if (health > 1) player.setHealth(1);
        if (next != rec.watchBaseHpPool()) AbsorptionPools.setWatch(player, next);
    }

    /**
     * Converts the watch's temporary health pool cleanly back into regular HP when the 1-HP clamp
     * suspends (e.g., during Future Rabbit meltdown or creative unequip).
     */
    public static void restoreFromOneHpMode(ServerPlayer player, CompanionRecord rec, boolean restoreHealth) {
        if (!rec.oneHpInitialized()) return;
        float pool = AbsorptionPools.watch(player);
        AbsorptionPools.setWatch(player, 0);
        rec.setOneHpInitialized(false);
        // Curios can leave the old transient modifier attached until the next equipment tick.
        var maxHealth = player.getAttribute(Attributes.MAX_HEALTH);
        if (maxHealth != null) maxHealth.removeModifier(WATCH_ONE_HP_MOD_ID);
        if (restoreHealth && player.isAlive() && pool > 0) {
            player.setHealth(Math.min(player.getMaxHealth(), player.getHealth() + pool));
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
        if ((newlyUnlockedBits & Stage.NAGA.bit()) != 0 && !rec.oneHpInitialized()) {
            rec.setWatchBaseHpPool(Math.max(0, player.getHealth() - 1));
        }
        WonderlandCompanion active = CompanionVessel.active(player);
        int highestTier = -1;
        for (Stage stage : Stage.values()) {
            if ((newlyUnlockedBits & stage.bit()) != 0) {
                int reached = rec.addBond(6);
                if (reached > highestTier) highestTier = reached;

                player.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.8F, 1.55F);
                // Progress reversal is a stat change: no chat ticker and no modal popup. If she is
                // already out in the world, she reacts with a non-blocking overhead bubble.
                CompanionSync.sendRabbitBubble(player, active, Component.translatable(
                                "dialogue.twilight_wonderland.companion.reversal." + stage.key())
                        .withStyle(ChatFormatting.WHITE));
            }
        }
        CompanionVessel.commitChanges(player);
        HallucinationSystem.sync(player, false);
        if (highestTier > 0) {
            CompanionSync.announceCalibrationRankUp(player, active, highestTier);
        }
        CompanionSync.tryDeliverLateCalibrationHint(player);
    }

    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (!event.isEndConquered() && event.getEntity() instanceof ServerPlayer player) {
            CompanionRecord rec = CompanionVessel.record(player);
            rec.setOneHpInitialized(false);
            rec.setWatchBaseHpPool(rec.hasStage(Stage.NAGA.ordinal())
                    ? Math.max(0, computePanelMaxHealthWithoutClamp(player) - 1) : 0);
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
