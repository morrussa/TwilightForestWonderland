package dev.twilightwonderland.item;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.companion.CompanionVessel;
import dev.twilightwonderland.companion.SevenCursesWatch;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import twilightforest.world.registration.TFGenerationSettings;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Progressive floor-guaranteeing yellow-heart (Absorption) armor system for the 4-piece Alice attire.
 *
 * <p>Coexists cleanly with {@link SevenCursesWatch}'s 1-HP temporary health pool:
 * the watch pool occupies the inner absorption layer {@code [0 .. watchPool]}, while Alice armor's
 * regenerating barrier sits cleanly outside it {@code [watchPool .. watchPool + alicePool]}.
 *
 * <ul>
 *   <li>Helmet (Ribbon): +2 max yellow HP; Wonderland consumables & 115 sedatives instantly refill +2 yellow HP.</li>
 *   <li>Boots (Mary Jane Shoes): +4 max yellow HP; while yellow HP > 0, -35% fall damage & +8% movement speed.</li>
 *   <li>Leggings (Pleated Skirt): +4 max yellow HP; shorter regen delay (6s -> 4s) & +20% knockback resistance while shielded.</li>
 *   <li>Chestplate (Blue Apron Dress): +6 max yellow HP; overflow damage gate prevents a single hit from breaking yellow HP and hurting true HP (10s CD).</li>
 *   <li>2-Piece Set: Yellow HP regeneration doubles (+2 per 2s) and full Alice barrier reduces first incoming hit by 15%.</li>
 *   <li>4-Piece Set: Additional +4 max yellow HP (total 20 = 10 golden hearts) and emergency +4 yellow HP + 3s Resistance I when barrier drops below half (25s CD).</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID)
public final class AliceArmorEffects {
    public static final String RIBBON_GRANTED_KEY = "aliceRibbonGranted";
    public static final String SHIELD_POOL_KEY = "aliceShieldPool";

    public static final float HELMET_CAP = 2.0F;
    public static final float BOOTS_CAP = 4.0F;
    public static final float LEGGINGS_CAP = 4.0F;
    public static final float CHESTPLATE_CAP = 6.0F;
    public static final float FOUR_PIECE_BONUS_CAP = 4.0F;

    public static final int BASE_REGEN_DELAY_TICKS = 120;
    public static final int LEGGINGS_REGEN_DELAY_TICKS = 80;
    public static final int REGEN_INTERVAL_TICKS = 40;
    public static final int OVERFLOW_GATE_COOLDOWN_TICKS = 200;
    public static final int FOUR_PIECE_CRISIS_COOLDOWN_TICKS = 500;

    private static final UUID BOOTS_SPEED_MOD_ID =
            UUID.nameUUIDFromBytes("twilight_wonderland:alice_boots_shield_speed".getBytes(StandardCharsets.UTF_8));
    private static final UUID LEGGINGS_KB_MOD_ID =
            UUID.nameUUIDFromBytes("twilight_wonderland:alice_leggings_shield_kb".getBytes(StandardCharsets.UTF_8));

    private static final Map<UUID, ShieldState> STATES = new HashMap<>();

    private static final class ShieldState {
        float pool;
        boolean loaded;
        long lastHurtTick = -1000L;
        int regenTicker;
        long overflowGateReadyAt;
        long crisisReadyAt;
    }

    public record EquippedPieces(boolean helmet, boolean chestplate, boolean leggings, boolean boots) {
        public int count() {
            return (helmet ? 1 : 0) + (chestplate ? 1 : 0) + (leggings ? 1 : 0) + (boots ? 1 : 0);
        }

        public float yellowHpCap() {
            return computeYellowHpCap(helmet, chestplate, leggings, boots);
        }
    }

    // ---- Pure deterministic helpers (used by runtime & unit tests) ----

    public static float computeYellowHpCap(boolean helmet, boolean chestplate, boolean leggings, boolean boots) {
        float cap = 0.0F;
        if (helmet) cap += HELMET_CAP;
        if (chestplate) cap += CHESTPLATE_CAP;
        if (leggings) cap += LEGGINGS_CAP;
        if (boots) cap += BOOTS_CAP;
        if (helmet && chestplate && leggings && boots) {
            cap += FOUR_PIECE_BONUS_CAP;
        }
        return cap;
    }

    public static int computeRegenDelayTicks(boolean leggings) {
        return leggings ? LEGGINGS_REGEN_DELAY_TICKS : BASE_REGEN_DELAY_TICKS;
    }

    public static float computeRegenStep(int pieceCount) {
        if (pieceCount <= 0) return 0.0F;
        return pieceCount >= 2 ? 2.0F : 1.0F;
    }

    public static float adjustIncomingHurtDamage(
            float damage,
            boolean isFall,
            boolean hasBoots,
            int pieceCount,
            float currentTotalAbsorption,
            float currentAlicePool,
            float aliceCap) {
        if (damage <= 0.0F) return damage;
        float adjusted = damage;
        if (isFall && hasBoots && currentTotalAbsorption > 0.01F) {
            adjusted *= 0.65F;
        }
        if (pieceCount >= 2 && aliceCap > 0.0F && currentAlicePool >= aliceCap - 0.01F) {
            adjusted *= 0.85F;
        }
        return adjusted;
    }

    /**
     * Clamps a single hit so it breaks the yellow-heart barrier instead of spilling into true health.
     * Returns the clamped damage if gated, or the original damage if not applicable.
     */
    public static float applyOverflowDamageGate(
            float finalDamage,
            float currentTotalAbsorption,
            boolean hasChestplate,
            boolean cooldownReady) {
        if (!hasChestplate || !cooldownReady) return finalDamage;
        if (currentTotalAbsorption < 1.0F) return finalDamage;
        if (finalDamage > currentTotalAbsorption + 0.01F) {
            return currentTotalAbsorption;
        }
        return finalDamage;
    }

    public static float syncOuterAlicePool(float trackedPool, float currentTotalAbsorption, float innerWatchPool) {
        float outerAvailable = Math.max(0.0F, currentTotalAbsorption - Math.max(0.0F, innerWatchPool));
        return Math.max(0.0F, Math.min(trackedPool, outerAvailable));
    }

    // ---- Player inspection & persistence ----

    public static EquippedPieces inspect(Player player) {
        boolean helmet = player.getItemBySlot(EquipmentSlot.HEAD).is(WonderlandItems.ALICE_RIBBON.get());
        boolean chest = player.getItemBySlot(EquipmentSlot.CHEST).is(WonderlandItems.ALICE_DRESS.get());
        boolean legs = player.getItemBySlot(EquipmentSlot.LEGS).is(WonderlandItems.ALICE_SKIRT.get());
        boolean boots = player.getItemBySlot(EquipmentSlot.FEET).is(WonderlandItems.ALICE_SHOES.get());
        return new EquippedPieces(helmet, chest, legs, boots);
    }

    private static ShieldState state(ServerPlayer player) {
        ShieldState st = STATES.computeIfAbsent(player.getUUID(), id -> new ShieldState());
        if (!st.loaded) {
            CompoundTag root = player.getPersistentData().getCompound(TwilightWonderland.MOD_ID);
            st.pool = Math.max(0.0F, root.getFloat(SHIELD_POOL_KEY));
            st.loaded = true;
        }
        return st;
    }

    public static void writeSnapshot(ServerPlayer player) {
        ShieldState st = STATES.get(player.getUUID());
        if (st == null || !st.loaded) return;
        CompoundTag root = player.getPersistentData().getCompound(TwilightWonderland.MOD_ID);
        root.putFloat(SHIELD_POOL_KEY, Math.max(0.0F, st.pool));
        player.getPersistentData().put(TwilightWonderland.MOD_ID, root);
    }

    public static void forgetState(ServerPlayer player) {
        STATES.remove(player.getUUID());
    }

    private static float innerWatchPool(ServerPlayer player) {
        if (!SevenCursesWatch.isOneHpActive(player)) return 0.0F;
        return Math.max(0.0F, CompanionVessel.record(player).watchTempHpPool());
    }

    // ---- Opening delivery: Maiden's Ribbon on first entry into Twilight Forest ----

    public static boolean grantOpeningRibbonIfNeeded(ServerPlayer player) {
        if (player == null || player instanceof FakePlayer || !player.isAlive()) return false;
        if (!player.level().dimension().equals(TFGenerationSettings.DIMENSION_KEY)) return false;

        CompoundTag root = player.getPersistentData().getCompound(TwilightWonderland.MOD_ID);
        if (root.getBoolean(RIBBON_GRANTED_KEY)) return false;

        root.putBoolean(RIBBON_GRANTED_KEY, true);
        player.getPersistentData().put(TwilightWonderland.MOD_ID, root);

        ItemStack ribbon = new ItemStack(WonderlandItems.ALICE_RIBBON.get());
        if (!player.getInventory().add(ribbon)) {
            ItemEntity drop = player.drop(ribbon, false);
            if (drop != null) {
                drop.setTarget(player.getUUID());
                drop.setNoPickUpDelay();
            }
        }
        player.inventoryMenu.broadcastChanges();
        player.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.55F, 1.35F);
        player.sendSystemMessage(Component.translatable("message.twilight_wonderland.alice_ribbon_found")
                .withStyle(ChatFormatting.AQUA));
        return true;
    }

    // ---- Consumable & Medicine yellow-heart refill (Helmet trait) ----

    public static void onWonderlandConsumableUsed(ServerPlayer player) {
        if (player == null || player instanceof FakePlayer || !player.isAlive()) return;
        EquippedPieces eq = inspect(player);
        if (!eq.helmet()) return;
        float cap = eq.yellowHpCap();
        if (cap <= 0.0F) return;

        ShieldState st = state(player);
        float currentAbs = player.getAbsorptionAmount();
        st.pool = syncOuterAlicePool(st.pool, currentAbs, innerWatchPool(player));
        float room = Math.max(0.0F, cap - st.pool);
        if (room > 0.01F) {
            float add = Math.min(2.0F, room);
            st.pool += add;
            player.setAbsorptionAmount(currentAbs + add);
        }
    }

    // ---- Per-tick barrier maintenance ----

    public static void tick(ServerPlayer player) {
        if (!player.isAlive()) return;
        ShieldState st = state(player);
        EquippedPieces eq = inspect(player);
        float cap = eq.yellowHpCap();
        float currentAbs = player.getAbsorptionAmount();
        float watchPool = innerWatchPool(player);

        // Sync tracked Alice outer barrier down when external damage consumed it
        st.pool = syncOuterAlicePool(st.pool, currentAbs, watchPool);

        // Trim only the excess Alice shield if pieces were removed
        if (st.pool > cap) {
            float trim = st.pool - cap;
            st.pool = cap;
            currentAbs = Math.max(0.0F, currentAbs - trim);
            player.setAbsorptionAmount(currentAbs);
        }

        // Regenerate Alice yellow hearts out of combat
        if (cap > 0.0F && st.pool < cap - 0.01F) {
            long now = player.serverLevel().getGameTime();
            int delay = computeRegenDelayTicks(eq.leggings());
            if (now - st.lastHurtTick >= delay) {
                st.regenTicker++;
                if (st.regenTicker >= REGEN_INTERVAL_TICKS) {
                    st.regenTicker = 0;
                    float step = computeRegenStep(eq.count());
                    float add = Math.min(step, cap - st.pool);
                    if (add > 0.01F) {
                        st.pool += add;
                        currentAbs += add;
                        player.setAbsorptionAmount(currentAbs);
                    }
                }
            } else {
                st.regenTicker = 0;
            }
        } else {
            st.regenTicker = 0;
        }

        // Maintain conditional yellow-heart attributes (Boots speed & Leggings knockback resistance)
        boolean shielded = currentAbs > 0.01F;
        syncModifier(player.getAttribute(Attributes.MOVEMENT_SPEED), BOOTS_SPEED_MOD_ID,
                "Alice Mary Jane Shield Speed", 0.08D, AttributeModifier.Operation.MULTIPLY_TOTAL,
                eq.boots() && shielded);
        syncModifier(player.getAttribute(Attributes.KNOCKBACK_RESISTANCE), LEGGINGS_KB_MOD_ID,
                "Alice Skirt Shield Steadiness", 0.20D, AttributeModifier.Operation.ADDITION,
                eq.leggings() && shielded);
    }

    private static void syncModifier(
            AttributeInstance inst,
            UUID id,
            String name,
            double amount,
            AttributeModifier.Operation op,
            boolean active) {
        if (inst == null) return;
        boolean present = inst.getModifier(id) != null;
        if (active && !present) {
            inst.addTransientModifier(new AttributeModifier(id, name, amount, op));
        } else if (!active && present) {
            inst.removeModifier(id);
        }
    }

    // ---- Forge event hooks ----

    @SubscribeEvent
    public static void onChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            grantOpeningRibbonIfNeeded(player);
        }
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            grantOpeningRibbonIfNeeded(player);
        }
    }

    @SubscribeEvent(priority = EventPriority.NORMAL)
    public static void onLivingHurt(LivingHurtEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player instanceof FakePlayer) return;
        if (event.getAmount() <= 0.0F) return;
        DamageSource source = event.getSource();
        if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return;

        EquippedPieces eq = inspect(player);
        if (eq.count() == 0) return;

        ShieldState st = state(player);
        float currentAbs = player.getAbsorptionAmount();
        st.pool = syncOuterAlicePool(st.pool, currentAbs, innerWatchPool(player));
        st.lastHurtTick = player.serverLevel().getGameTime();
        st.regenTicker = 0;

        float adjusted = adjustIncomingHurtDamage(
                event.getAmount(),
                source.is(DamageTypeTags.IS_FALL),
                eq.boots(),
                eq.count(),
                currentAbs,
                st.pool,
                eq.yellowHpCap());
        event.setAmount(adjusted);
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onLivingDamage(LivingDamageEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player instanceof FakePlayer) return;
        if (event.getAmount() <= 0.0F) return;
        DamageSource source = event.getSource();
        if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY) || source.is(DamageTypes.GENERIC_KILL)) return;

        EquippedPieces eq = inspect(player);
        if (eq.count() == 0) return;

        ShieldState st = state(player);
        long now = player.serverLevel().getGameTime();
        float currentAbs = player.getAbsorptionAmount();
        float cap = eq.yellowHpCap();
        st.pool = syncOuterAlicePool(st.pool, currentAbs, innerWatchPool(player));
        st.lastHurtTick = now;
        st.regenTicker = 0;

        // Chestplate: overflow damage gate stops a lethal blow from breaking through yellow hearts into true HP
        boolean gateReady = now >= st.overflowGateReadyAt;
        float gated = applyOverflowDamageGate(event.getAmount(), currentAbs, eq.chestplate(), gateReady);
        if (gated < event.getAmount() - 0.01F) {
            event.setAmount(gated);
            st.overflowGateReadyAt = now + OVERFLOW_GATE_COOLDOWN_TICKS;
            player.playNotifySound(SoundEvents.GLASS_BREAK, SoundSource.PLAYERS, 0.65F, 1.35F);
            if (player.level() instanceof ServerLevel server) {
                server.sendParticles(ParticleTypes.END_ROD,
                        player.getX(), player.getY() + 1.0, player.getZ(),
                        12, 0.35, 0.5, 0.35, 0.04);
            }
            player.displayClientMessage(Component.translatable("message.twilight_wonderland.alice_overflow_blocked")
                    .withStyle(ChatFormatting.GOLD), true);
        }

        // 4-Piece Set: emergency sugar-shell boost if this hit drops Alice barrier below half cap
        if (eq.count() >= 4 && now >= st.crisisReadyAt && cap > 0.0F) {
            float postAbs = Math.max(0.0F, currentAbs - event.getAmount());
            float postOuter = syncOuterAlicePool(st.pool, postAbs, innerWatchPool(player));
            if (postOuter < cap * 0.5F) {
                st.crisisReadyAt = now + FOUR_PIECE_CRISIS_COOLDOWN_TICKS;
                float emergencyAdd = Math.min(4.0F, cap - postOuter);
                if (emergencyAdd > 0.01F) {
                    float boostedAbs = currentAbs + emergencyAdd;
                    player.setAbsorptionAmount(boostedAbs);
                    float expectedPostAbs = Math.max(0.0F, boostedAbs - event.getAmount());
                    st.pool = Math.min(cap, Math.max(0.0F, expectedPostAbs - innerWatchPool(player)));
                }
                player.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 60, 0, false, true, true));
                player.playNotifySound(SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 0.7F, 1.5F);
            }
        }
    }

    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            ShieldState st = state(player);
            st.pool = 0.0F;
            st.regenTicker = 0;
            st.lastHurtTick = player.serverLevel().getGameTime();
        }
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            writeSnapshot(player);
            STATES.remove(player.getUUID());
        }
    }

    @SubscribeEvent
    public static void onStopped(ServerStoppedEvent event) {
        STATES.clear();
    }

    private AliceArmorEffects() {}
}
