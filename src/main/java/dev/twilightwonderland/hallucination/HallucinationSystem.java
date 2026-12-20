package dev.twilightwonderland.hallucination;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.companion.CompanionRecord;
import dev.twilightwonderland.companion.CompanionVessel;
import dev.twilightwonderland.companion.SevenCursesWatch;
import dev.twilightwonderland.config.WonderlandConfig;
import dev.twilightwonderland.item.SedativeItem;
import dev.twilightwonderland.item.WonderlandItems;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.entity.living.LivingEntityUseItemEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Server-authoritative hallucination coordinator:
 * - Escalates per-player hallucination tier with every reversed watch stage (1-6) and meltdown.
 * - Sends strictly per-player sync packets so no other player sees or hears the hallucinations.
 * - Handles Module D (food aversion) during heavy unsedated hallucinations.
 */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID)
public final class HallucinationSystem {
    private static final int FOOD_AVERSION_LINES = 4;
    private static final Map<UUID, Snapshot> LAST_SYNCED = new HashMap<>();

    private record Snapshot(int activeTier, int rawTier, boolean rewinding, boolean sedated, int phaseInvuln) {}

    public static int currentFeatureFlags() {
        int flags = 0;
        if (WonderlandConfig.HALLUCINATION_ENTITY_DESYNC.get()) flags |= HallucinationState.FLAG_ENTITY_DESYNC;
        if (WonderlandConfig.HALLUCINATION_BLOOD_DECALS.get()) flags |= HallucinationState.FLAG_BLOOD_DECALS;
        if (WonderlandConfig.HALLUCINATION_SENSORY_DISTORTION.get()) flags |= HallucinationState.FLAG_SENSORY_DISTORTION;
        if (WonderlandConfig.HALLUCINATION_FOOD_AVERSION.get()) flags |= HallucinationState.FLAG_FOOD_AVERSION;
        return flags;
    }

    public static void sync(ServerPlayer player, boolean clearNow) {
        if (player == null || player instanceof FakePlayer || player.connection == null) return;
        CompanionRecord rec = CompanionVessel.record(player);
        boolean equipped = SevenCursesWatch.isEquipped(player);
        boolean enabled = WonderlandConfig.HALLUCINATIONS_ENABLED.get();
        int rawTier = HallucinationState.computeRawTier(equipped, rec.progressMask(), rec.rewinding());
        int activeTier = HallucinationState.computeEffectiveTier(
                equipped, rec.progressMask(), rec.rewinding(), rec.sedated(), enabled);

        // Creative / spectator players stay clear so building/testing is undisturbed
        if (dev.twilightwonderland.morrow.Morrow.in(player.level())
                || dev.twilightwonderland.companion.RuleFortyTwo.signedOff(player)) {
            rawTier = activeTier = 0;
            clearNow = true;
        } else if (player.isCreative() || player.isSpectator()) {
            activeTier = 0;
        }

        HallucinationNetwork.SyncPacket packet = new HallucinationNetwork.SyncPacket(
                activeTier,
                rawTier,
                rec.rewinding(),
                rec.sedationTicks(),
                rec.strongSedation(),
                rec.phaseInvulnTicks(),
                currentFeatureFlags(),
                WonderlandConfig.HALLUCINATION_HOSTILE_DESYNC_MIN_STAGE.get(),
                WonderlandConfig.HALLUCINATION_INTENSITY.get().floatValue(),
                clearNow
        );
        HallucinationNetwork.send(player, packet);
        LAST_SYNCED.put(player.getUUID(), new Snapshot(
                activeTier, rawTier, rec.rewinding(), rec.sedated(), rec.phaseInvulnTicks()));
    }

    public static void tick(ServerPlayer player) {
        if (dev.twilightwonderland.morrow.Morrow.in(player.level())
                || dev.twilightwonderland.companion.RuleFortyTwo.signedOff(player)) {
            var last = LAST_SYNCED.get(player.getUUID());
            if (last == null || last.activeTier > 0 || last.rawTier > 0 || player.tickCount % 20 == 0) sync(player, true);
            return;
        }
        CompanionRecord rec = CompanionVessel.record(player);
        boolean equipped = SevenCursesWatch.isEquipped(player);

        // Warn 30 seconds before medicine wears off if reversed watch hallucinations will return
        if (rec.sedationTicks() == 600 && equipped && (rec.reversedCount() > 0 || rec.rewinding())
                && WonderlandConfig.HALLUCINATIONS_ENABLED.get()
                && !player.isCreative() && !player.isSpectator()) {
            var pulse = dev.twilightwonderland.sound.WonderlandSounds.HEARTBEAT_CLOSE.isPresent()
                    ? dev.twilightwonderland.sound.WonderlandSounds.HEARTBEAT_CLOSE.get()
                    : SoundEvents.WARDEN_HEARTBEAT;
            player.playNotifySound(pulse, SoundSource.AMBIENT, 0.45F, 0.90F);
            player.displayClientMessage(Component.translatable("message.twilight_wonderland.sedation_fading")
                    .withStyle(ChatFormatting.DARK_RED), true);
        }

        // Clinical withdrawal tinnitus at 15 seconds remaining
        if (rec.sedationTicks() == 300 && equipped && (rec.reversedCount() > 0 || rec.rewinding())
                && WonderlandConfig.HALLUCINATIONS_ENABLED.get()
                && !player.isCreative() && !player.isSpectator()) {
            if (dev.twilightwonderland.sound.WonderlandSounds.TINNITUS_RING.isPresent()) {
                player.playNotifySound(dev.twilightwonderland.sound.WonderlandSounds.TINNITUS_RING.get(),
                        SoundSource.AMBIENT, 0.36F, 1.00F);
            }
        }

        boolean enabled = WonderlandConfig.HALLUCINATIONS_ENABLED.get();
        int rawTier = HallucinationState.computeRawTier(equipped, rec.progressMask(), rec.rewinding());
        int activeTier = (player.isCreative() || player.isSpectator()) ? 0
                : HallucinationState.computeEffectiveTier(equipped, rec.progressMask(), rec.rewinding(), rec.sedated(), enabled);

        Snapshot prev = LAST_SYNCED.get(player.getUUID());
        // Withdrawal rebound the instant Batch 115 wears off completely
        if (prev != null && prev.sedated && !rec.sedated() && equipped
                && (rec.reversedCount() > 0 || rec.rewinding())
                && enabled && !player.isCreative() && !player.isSpectator()) {
            if (dev.twilightwonderland.sound.WonderlandSounds.CHEST_CLOCK_PULSE.isPresent()) {
                player.playNotifySound(dev.twilightwonderland.sound.WonderlandSounds.CHEST_CLOCK_PULSE.get(),
                        SoundSource.AMBIENT, 0.72F, 0.88F);
            }
            if (dev.twilightwonderland.sound.WonderlandSounds.RABBIT_GIGGLE_EERIE.isPresent()) {
                player.playNotifySound(dev.twilightwonderland.sound.WonderlandSounds.RABBIT_GIGGLE_EERIE.get(),
                        SoundSource.NEUTRAL, 0.44F, 0.94F);
            }
            player.displayClientMessage(Component.translatable("message.twilight_wonderland.sedation_expired")
                    .withStyle(ChatFormatting.DARK_RED, ChatFormatting.ITALIC), true);
        }
        boolean stateChanged = prev == null
                || prev.activeTier != activeTier
                || prev.rawTier != rawTier
                || prev.rewinding != rec.rewinding()
                || prev.sedated != rec.sedated()
                || (prev.phaseInvuln > 0) != (rec.phaseInvulnTicks() > 0);

        if (stateChanged || player.tickCount % 20 == 0) {
            sync(player, prev != null && !prev.sedated && rec.sedated());
        }
    }

    /**
     * Module D: Heavy unsedated hallucinations cause physiological repulsion to ordinary food,
     * nudging the wearer toward Batch 115 sedatives to eat normally.
     */
    @SubscribeEvent
    public static void onItemFinishUse(LivingEntityUseItemEvent.Finish event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player instanceof FakePlayer) return;
        if (dev.twilightwonderland.morrow.Morrow.in(player.level())
                || dev.twilightwonderland.companion.RuleFortyTwo.signedOff(player)) return;
        if (player.isCreative() || player.isSpectator() || !player.isAlive()) return;
        if (dev.twilightwonderland.lake.AbyssalAnchorCharmItem.isEquipped(player)) return;
        ItemStack stack = event.getItem();
        if (stack.isEmpty() || !stack.isEdible()) return;
        if (stack.getItem() instanceof SedativeItem
                || stack.is(WonderlandItems.EAT_ME.get())
                || stack.is(WonderlandItems.DRINK_ME.get())) {
            return;
        }

        CompanionRecord rec = CompanionVessel.record(player);
        boolean hallucinationsOn = WonderlandConfig.HALLUCINATIONS_ENABLED.get();
        boolean foodModuleOn = WonderlandConfig.HALLUCINATION_FOOD_AVERSION.get();
        int activeTier = HallucinationState.computeEffectiveTier(
                SevenCursesWatch.isEquipped(player),
                rec.progressMask(),
                rec.rewinding(),
                rec.sedated(),
                hallucinationsOn);
        int sen = dev.twilightwonderland.sen.PlayerSen.get(player);
        int lowThreshold = WonderlandConfig.LOW_SEN_THRESHOLD.get();
        boolean deepLowSenWonderland = !rec.sedated() && hallucinationsOn && foodModuleOn
                && dev.twilightwonderland.WonderlandLevels.isWonderland(player.serverLevel())
                && sen <= lowThreshold;

        // Saya no Uta sensory inversion: raw rabbit or rotten flesh tastes strangely warm & sweet
        // while your perception is warped by the Watch or deep Low SEN!
        if (isTabooDelicacy(stack) && (activeTier >= 3 || deepLowSenWonderland)) {
            player.removeEffect(MobEffects.HUNGER);
            FoodData food = player.getFoodData();
            food.eat(4, 0.5F);
            player.heal(2.0F);
            if (dev.twilightwonderland.sound.WonderlandSounds.RABBIT_BREATH.isPresent()) {
                player.playNotifySound(dev.twilightwonderland.sound.WonderlandSounds.RABBIT_BREATH.get(),
                        SoundSource.PLAYERS, 0.42F, 1.02F);
            }
            player.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.28F, 1.25F);
            int line = player.getRandom().nextInt(3);
            player.displayClientMessage(Component.translatable("message.twilight_wonderland.sensory_inversion." + line)
                    .withStyle(ChatFormatting.LIGHT_PURPLE, ChatFormatting.ITALIC), true);
            return;
        }

        boolean tierTrigger = HallucinationState.shouldTriggerFoodAversion(activeTier, hallucinationsOn, foodModuleOn);
        boolean lowSenTrigger = deepLowSenWonderland && sen <= Math.min(15, lowThreshold);
        if (!tierTrigger && !lowSenTrigger) {
            return;
        }

        // Trigger chance scales with tier (32% at extreme low SEN, 55% at tier 4, 75% at tier 5, 92% at tier 6)
        float chance = activeTier >= 6 ? 0.92F : (activeTier == 5 ? 0.75F : (activeTier >= 4 ? 0.55F : 0.32F));
        if (player.getRandom().nextFloat() > chance) return;

        FoodProperties props = stack.getFoodProperties(player);
        if (props != null) {
            FoodData food = player.getFoodData();
            int penalty = Math.max(1, Math.round(props.getNutrition() * 0.40F));
            food.setFoodLevel(Math.max(1, food.getFoodLevel() - penalty));
            food.setSaturation(Math.max(0.0F, food.getSaturationLevel() - props.getSaturationModifier() * penalty));
        }

        player.addEffect(new MobEffectInstance(MobEffects.CONFUSION, 75, 0, true, false, false));
        var squelch = dev.twilightwonderland.sound.WonderlandSounds.WET_SQUELCH.isPresent()
                ? dev.twilightwonderland.sound.WonderlandSounds.WET_SQUELCH.get()
                : SoundEvents.SLIME_SQUISH_SMALL;
        player.playNotifySound(squelch, SoundSource.PLAYERS, 0.62F, 0.80F);
        player.playNotifySound(SoundEvents.PLAYER_BURP, SoundSource.PLAYERS, 0.30F, 0.62F);
        int line = player.getRandom().nextInt(FOOD_AVERSION_LINES);
        player.displayClientMessage(Component.translatable("message.twilight_wonderland.hallucination_food_aversion." + line)
                .withStyle(ChatFormatting.DARK_RED), true);
    }

    public static boolean isTabooDelicacy(ItemStack stack) {
        return stack.is(net.minecraft.world.item.Items.RABBIT)
                || stack.is(net.minecraft.world.item.Items.ROTTEN_FLESH);
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) sync(player, false);
    }

    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) sync(player, true);
    }

    @SubscribeEvent
    public static void onDimensionChange(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) sync(player, true);
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        LAST_SYNCED.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onStopped(ServerStoppedEvent event) {
        LAST_SYNCED.clear();
    }

    private HallucinationSystem() {}
}
