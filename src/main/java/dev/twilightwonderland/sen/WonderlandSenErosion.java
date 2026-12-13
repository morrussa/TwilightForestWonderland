package dev.twilightwonderland.sen;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.WonderlandLevels;
import dev.twilightwonderland.companion.CompanionRecord;
import dev.twilightwonderland.companion.CompanionVessel;
import dev.twilightwonderland.config.WonderlandConfig;
import dev.twilightwonderland.narrative.WonderlandBiomeWhispers;
import dev.twilightwonderland.sound.WonderlandSounds;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.Rabbit;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Natural environmental and trauma-driven SEN erosion in Wonderland so players entering through
 * the live-rabbit portal (SEN=100) still gradually experience the painted fairytale peeling away
 * during their first 10-15 minutes, unless they actively maintain sanity via Eat Me, swings, or sedatives.
 */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID)
public final class WonderlandSenErosion {
    private static final int CHECK_PERIOD_TICKS = 40; // every 2 seconds
    private static final long KILL_COOLDOWN_TICKS = 100L; // 5s anti-farm rate limit
    private static final long HURT_COOLDOWN_TICKS = 160L; // 8s
    private static final long THRESHOLD_CUE_COOLDOWN_TICKS = 2400L; // 2 minutes

    private static final Map<UUID, Integer> ACCUMULATOR = new HashMap<>();
    private static final Map<UUID, Long> LAST_KILL_DRAIN = new HashMap<>();
    private static final Map<UUID, Long> LAST_HURT_DRAIN = new HashMap<>();
    private static final Map<UUID, Long> LAST_THRESHOLD_CUE = new HashMap<>();

    /**
     * Pure deterministic passive drain interval in ticks for losing 1 SEN in Wonderland.
     * Returns <= 0 when no passive drain should occur.
     */
    public static int computePassiveDrainIntervalTicks(
            boolean inWonderland,
            boolean sedated,
            boolean inDarkness,
            boolean ominousBiome,
            boolean underwater,
            int currentSen) {
        if (!inWonderland || sedated || currentSen <= 12) return 0;
        if (inDarkness && ominousBiome) return 420;   // ~21s per -1 SEN
        if (inDarkness || underwater) return 560;     // ~28s per -1 SEN
        if (ominousBiome) return 720;                 // ~36s per -1 SEN
        // Even bright woodland slowly peels away above SEN 45 (so tourists reach cracks within ~10-15 min)
        return currentSen > 45 ? 1100 : 1600;         // ~55s..80s per -1 SEN
    }

    /** Pure deterministic SEN loss when slaying a living creature inside Wonderland. */
    public static int computeKillSenLoss(boolean isRabbit, boolean isPassiveAnimal, boolean isHostile) {
        if (isRabbit) return 6;
        if (isPassiveAnimal) return 3;
        if (isHostile) return 1;
        return 0;
    }

    public static boolean isOminousChapter(@Nullable WonderlandBiomeWhispers.Chapter chapter) {
        if (chapter == null) return false;
        return switch (chapter) {
            case NAMELESS_WOODS, TEA_WOODS, BOILING_KITCHEN, WINTERBELL_MIRROR, BRIAR_COURT, WHITE_CASTLE -> true;
            default -> false;
        };
    }

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player)
                || player instanceof FakePlayer) {
            return;
        }
        if (player.tickCount % CHECK_PERIOD_TICKS != 11) return;
        if (!WonderlandConfig.NATURAL_SEN_DRAIN_ENABLED.get()) return;
        if (!player.isAlive() || player.isCreative() || player.isSpectator() || player.isSleeping()) return;

        boolean inWonderland = WonderlandLevels.isWonderland(player.serverLevel());
        if (!inWonderland) {
            ACCUMULATOR.remove(player.getUUID());
            return;
        }

        CompanionRecord rec = CompanionVessel.record(player);
        int currentSen = PlayerSen.get(player);
        BlockPos pos = player.blockPosition();
        ServerLevel level = player.serverLevel();
        int blockLight = level.getBrightness(LightLayer.BLOCK, pos);
        int skyLight = level.getBrightness(LightLayer.SKY, pos);
        boolean inDarkness = blockLight <= 5 && skyLight <= 7;
        boolean underwater = player.isUnderWater();

        Holder<Biome> biomeHolder = level.getBiome(pos);
        ResourceLocation biomeId = biomeHolder.unwrapKey().map(ResourceKey::location).orElse(null);
        Optional<WonderlandBiomeWhispers.Chapter> chapter = WonderlandBiomeWhispers.chapterForBiome(biomeId);
        boolean ominous = isOminousChapter(chapter.orElse(null));

        int interval = computePassiveDrainIntervalTicks(true, rec.sedated(), inDarkness, ominous, underwater, currentSen);
        if (interval <= 0) return;

        int acc = ACCUMULATOR.getOrDefault(player.getUUID(), 0) + CHECK_PERIOD_TICKS;
        if (acc >= interval) {
            ACCUMULATOR.put(player.getUUID(), acc - interval);
            applyErosion(player, 1);
        } else {
            ACCUMULATOR.put(player.getUUID(), acc);
        }
    }

    @SubscribeEvent
    public static void onLivingDeath(LivingDeathEvent event) {
        if (!WonderlandConfig.NATURAL_SEN_DRAIN_ENABLED.get()) return;
        LivingEntity victim = event.getEntity();
        if (victim.level().isClientSide) return;
        if (!(event.getSource().getEntity() instanceof ServerPlayer player) || player instanceof FakePlayer) return;
        if (!player.isAlive() || player.isCreative() || player.isSpectator()) return;
        if (!WonderlandLevels.isWonderland(player.serverLevel())) return;
        if (CompanionVessel.record(player).sedated()) return;

        int loss = computeKillSenLoss(
                victim instanceof Rabbit,
                victim instanceof Animal && !(victim instanceof Enemy),
                victim instanceof Enemy);
        if (loss <= 0) return;

        long now = player.serverLevel().getGameTime();
        long last = LAST_KILL_DRAIN.getOrDefault(player.getUUID(), -9999L);
        if (now - last < KILL_COOLDOWN_TICKS && !(victim instanceof Rabbit)) return;
        LAST_KILL_DRAIN.put(player.getUUID(), now);

        applyErosion(player, loss);
        if (victim instanceof Rabbit) {
            player.displayClientMessage(Component.translatable("message.twilight_wonderland.sen_kill_rabbit")
                    .withStyle(ChatFormatting.DARK_RED, ChatFormatting.ITALIC), true);
        }
    }

    @SubscribeEvent
    public static void onPlayerDamaged(LivingDamageEvent event) {
        if (!WonderlandConfig.NATURAL_SEN_DRAIN_ENABLED.get()) return;
        if (!(event.getEntity() instanceof ServerPlayer player) || player instanceof FakePlayer) return;
        if (player.level().isClientSide || player.isCreative() || player.isSpectator()) return;
        if (!WonderlandLevels.isWonderland(player.serverLevel())) return;
        if (CompanionVessel.record(player).sedated()) return;

        float amount = event.getAmount();
        float maxHp = dev.twilightwonderland.companion.SevenCursesWatch.isOneHpActive(player)
                ? dev.twilightwonderland.companion.SevenCursesWatch.computePanelMaxHealthWithoutClamp(player)
                : Math.max(1.0F, player.getMaxHealth());
        if (amount < maxHp * 0.25F && amount < 5.0F) return;

        long now = player.serverLevel().getGameTime();
        long last = LAST_HURT_DRAIN.getOrDefault(player.getUUID(), -9999L);
        if (now - last < HURT_COOLDOWN_TICKS) return;
        LAST_HURT_DRAIN.put(player.getUUID(), now);

        applyErosion(player, 3);
    }

    private static void applyErosion(ServerPlayer player, int amount) {
        if (amount <= 0) return;
        int before = PlayerSen.get(player);
        int after = Math.max(0, before - amount);
        if (after == before) return;
        PlayerSen.set(player, after);

        int threshold = WonderlandConfig.LOW_SEN_THRESHOLD.get();
        if (before > threshold && after <= threshold) {
            long now = player.serverLevel().getGameTime();
            long last = LAST_THRESHOLD_CUE.getOrDefault(player.getUUID(), -99999L);
            if (now - last >= THRESHOLD_CUE_COOLDOWN_TICKS) {
                LAST_THRESHOLD_CUE.put(player.getUUID(), now);
                var pulse = WonderlandSounds.CHEST_CLOCK_PULSE.isPresent()
                        ? WonderlandSounds.CHEST_CLOCK_PULSE.get()
                        : SoundEvents.WARDEN_HEARTBEAT;
                player.playNotifySound(pulse, SoundSource.AMBIENT, 0.52F, 0.90F);
                player.displayClientMessage(Component.translatable("message.twilight_wonderland.sen_silence_descends")
                        .withStyle(ChatFormatting.DARK_PURPLE, ChatFormatting.ITALIC), true);
            }
        }
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        UUID id = event.getEntity().getUUID();
        ACCUMULATOR.remove(id);
        LAST_KILL_DRAIN.remove(id);
        LAST_HURT_DRAIN.remove(id);
        LAST_THRESHOLD_CUE.remove(id);
    }

    @SubscribeEvent
    public static void onStopped(ServerStoppedEvent event) {
        ACCUMULATOR.clear();
        LAST_KILL_DRAIN.clear();
        LAST_HURT_DRAIN.clear();
        LAST_THRESHOLD_CUE.clear();
    }

    private WonderlandSenErosion() {}
}
