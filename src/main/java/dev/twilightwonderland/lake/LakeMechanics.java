package dev.twilightwonderland.lake;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.WonderlandLevels;
import dev.twilightwonderland.scale.PlayerScaleSystem;
import dev.twilightwonderland.sen.PlayerSen;
import dev.twilightwonderland.timestop.TimeStopSystem;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.ForgeMod;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Core Phase-1 Wonderland underwater mechanics:
 * - Low-SEN "Breathe Your Own Tears": spend 3 SEN instead of taking vanilla drowning damage in Wonderland water.
 * - Abyssal Tear Vent rising bubble plumes (oxygen refill, graceful swim boost, upward lift).
 * - Abyssal Bell Lantern underwater air-bell sanctuary aura (3-block oxygen refill).
 * - Time-Stop underwater air preservation (oxygen stops draining inside a 00:00 sphere).
 * - Mushroom Scale underwater Metroidvania synergy (Grown = steady seabed stride; Shrunk = swift low-oxygen diver).
 * - Foam-Voice Locket swim speed, zero underwater mining slowdown & wet absorption regeneration.
 * - Zero-Hour Ballast Charm SEN anchoring & weighted seabed footing.
 */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID)
public final class LakeMechanics {
    private static final UUID LOCKET_SWIM_ID = UUID.nameUUIDFromBytes("twilight_wonderland:drowned_locket_swim".getBytes(StandardCharsets.UTF_8));
    private static final UUID SCALE_SHRUNK_SWIM_ID = UUID.nameUUIDFromBytes("twilight_wonderland:scale_shrunk_swim".getBytes(StandardCharsets.UTF_8));
    private static final UUID SCALE_GROWN_SWIM_ID = UUID.nameUUIDFromBytes("twilight_wonderland:scale_grown_swim".getBytes(StandardCharsets.UTF_8));

    private static final AttributeModifier LOCKET_SWIM = new AttributeModifier(
            LOCKET_SWIM_ID, "Foam-Voice Locket swim grace", 0.42D, AttributeModifier.Operation.MULTIPLY_BASE);
    private static final AttributeModifier SHRUNK_SWIM = new AttributeModifier(
            SCALE_SHRUNK_SWIM_ID, "Shrunk slipstream swim", 0.35D, AttributeModifier.Operation.MULTIPLY_BASE);
    private static final AttributeModifier GROWN_SWIM = new AttributeModifier(
            SCALE_GROWN_SWIM_ID, "Weighted giant underwater stride", 0.18D, AttributeModifier.Operation.MULTIPLY_BASE);

    private static final int TEAR_BREATH_SEN_COST = 3;
    private static final int TEAR_BREATH_AIR_GAIN = 135;
    private static final long TEAR_BREATH_MSG_COOLDOWN = 400L;

    private static final Map<UUID, Integer> LAST_AIR = new HashMap<>();
    private static final Map<UUID, Long> LAST_BREATH_MSG_TICK = new HashMap<>();

    public static void tick(ServerPlayer player) {
        if (!player.isAlive() || player.isSpectator() || player instanceof FakePlayer) return;

        // 1. Curio passive effects (work in all dimensions to keep overland rewards meaningful!)
        DrownedLocketItem.tickWetShield(player);
        AbyssalAnchorCharmItem.tickAnchor(player);

        boolean hasLocket = DrownedLocketItem.isEquipped(player);
        boolean hasAnchor = AbyssalAnchorCharmItem.isEquipped(player);
        int scaleTier = PlayerScaleSystem.data(player).tier;

        AttributeInstance swimAttr = player.getAttribute(ForgeMod.SWIM_SPEED.get());
        syncModifier(swimAttr, LOCKET_SWIM, hasLocket);
        syncModifier(swimAttr, SHRUNK_SWIM, scaleTier < 0);
        syncModifier(swimAttr, GROWN_SWIM, scaleTier > 0);

        boolean submerged = player.isEyeInFluid(FluidTags.WATER);
        boolean inWater = player.isInWater();
        boolean wonderland = WonderlandLevels.isWonderland(player.level());

        if (!inWater) {
            LAST_AIR.remove(player.getUUID());
            return;
        }

        // 2. Mushroom Scale & Ballast Charm underwater buoyancy control
        if (!player.getAbilities().flying) {
            if ((scaleTier > 0 || (hasAnchor && player.isShiftKeyDown())) && !player.onGround()) {
                Vec3 v = player.getDeltaMovement();
                // Weighted diver settling: smoothly walk the deep chasm floor without bobbing
                if (v.y > -0.14D && v.y < 0.12D) {
                    player.setDeltaMovement(v.x, Math.max(-0.14D, v.y - 0.022D), v.z);
                    player.hurtMarked = true;
                }
            }
        }

        // 3. Time-Stop underwater air freeze (00:00 stops lung depletion)
        int currentAir = player.getAirSupply();
        int prevAir = LAST_AIR.getOrDefault(player.getUUID(), currentAir);
        boolean timeStopped = TimeStopSystem.hasActiveSphere(player.getUUID());
        if (submerged && (timeStopped || (scaleTier < 0 && player.tickCount % 2 == 0))) {
            if (currentAir < prevAir) {
                player.setAirSupply(Math.min(player.getMaxAirSupply(), prevAir));
                currentAir = player.getAirSupply();
            }
        }

        // 4. Abyssal Tear Vent rising bubble column (oxygen + swift upward current)
        if (inWater && isInTearVentPlume(player.level(), player.blockPosition())) {
            player.setAirSupply(Math.min(player.getMaxAirSupply(), player.getAirSupply() + 24));
            if (player.tickCount % 15 == 0) {
                player.addEffect(new MobEffectInstance(MobEffects.DOLPHINS_GRACE, 90, 0, true, false, true));
            }
            if (!player.isShiftKeyDown() && !player.getAbilities().flying) {
                Vec3 v = player.getDeltaMovement();
                double lift = scaleTier < 0 ? 0.16D : (scaleTier > 0 ? 0.03D : 0.09D);
                player.setDeltaMovement(v.x, Math.min(0.42D, Math.max(v.y, 0.0D) + lift), v.z);
                player.hurtMarked = true;
            }
            currentAir = player.getAirSupply();
        }

        // 5. Abyssal Bell Lantern underwater air-bell sanctuary aura (3-block radius)
        if (submerged && player.tickCount % 10 == 0 && isNearBellLantern(player.level(), player.blockPosition())) {
            player.setAirSupply(Math.min(player.getMaxAirSupply(), player.getAirSupply() + 36));
            currentAir = player.getAirSupply();
        }

        // 6. Wonderland Low-SEN "Breathe Your Own Tears" (spend 3 SEN instead of drowning!)
        if (wonderland && submerged && !player.isCreative() && !player.hasEffect(MobEffects.WATER_BREATHING)
                && currentAir <= 15) {
            int sen = PlayerSen.get(player);
            if (sen >= TEAR_BREATH_SEN_COST) {
                PlayerSen.set(player, sen - TEAR_BREATH_SEN_COST);
                player.setAirSupply(Math.min(player.getMaxAirSupply(), currentAir + TEAR_BREATH_AIR_GAIN));
                currentAir = player.getAirSupply();
                player.playNotifySound(SoundEvents.BUBBLE_COLUMN_UPWARDS_INSIDE, SoundSource.PLAYERS, 0.65F, 0.72F);
                player.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.35F, 0.58F);
                if (player.level() instanceof ServerLevel server) {
                    server.sendParticles(ParticleTypes.BUBBLE,
                            player.getX(), player.getEyeY(), player.getZ(),
                            10, 0.25D, 0.22D, 0.25D, 0.04D);
                }
                long now = player.level().getGameTime();
                if (now >= LAST_BREATH_MSG_TICK.getOrDefault(player.getUUID(), 0L)) {
                    LAST_BREATH_MSG_TICK.put(player.getUUID(), now + TEAR_BREATH_MSG_COOLDOWN);
                    player.displayClientMessage(Component.translatable("message.twilight_wonderland.tear_breathing")
                            .withStyle(ChatFormatting.DARK_PURPLE, ChatFormatting.ITALIC), true);
                }
            }
        }

        LAST_AIR.put(player.getUUID(), currentAir);
    }

    /** Removes vanilla's 5x underwater mining penalty when wearing the Foam-Voice Locket without stacking over Aqua Affinity. */
    @SubscribeEvent
    public static void onBreakSpeed(PlayerEvent.BreakSpeed event) {
        Player player = event.getEntity();
        if (player == null || !player.isEyeInFluid(FluidTags.WATER)) return;
        if (DrownedLocketItem.isEquipped(player)) {
            float multiplier = 1.0F;
            if (!EnchantmentHelper.hasAquaAffinity(player)) {
                multiplier *= 4.5F;
            }
            if (!player.onGround()) {
                multiplier *= 1.35F;
            }
            if (multiplier > 1.0F) {
                event.setNewSpeed(event.getNewSpeed() * multiplier);
            }
        }
    }

    @SubscribeEvent
    public static void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        UUID id = event.getEntity().getUUID();
        LAST_AIR.remove(id);
        LAST_BREATH_MSG_TICK.remove(id);
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        LAST_AIR.clear();
        LAST_BREATH_MSG_TICK.clear();
    }

    public static boolean isInTearVentPlume(Level level, BlockPos feetPos) {
        BlockPos.MutableBlockPos cursor = feetPos.mutable();
        for (int dy = 0; dy <= TearVentBlock.PLUME_MAX_HEIGHT; dy++) {
            cursor.setY(feetPos.getY() - dy);
            if (level.isOutsideBuildHeight(cursor)) return false;
            var state = level.getBlockState(cursor);
            if (state.is(WonderlandLakeContent.TEAR_VENT.get())) {
                return true;
            }
            if (dy > 0 && !level.getFluidState(cursor).is(FluidTags.WATER)) {
                return false;
            }
        }
        return false;
    }

    private static boolean isNearBellLantern(Level level, BlockPos center) {
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int dx = -3; dx <= 3; dx++) {
            for (int dy = -2; dy <= 3; dy++) {
                for (int dz = -3; dz <= 3; dz++) {
                    if (dx * dx + dy * dy + dz * dz > 11) continue;
                    cursor.set(center.getX() + dx, center.getY() + dy, center.getZ() + dz);
                    if (level.getBlockState(cursor).is(WonderlandLakeContent.ABYSSAL_BELL_LANTERN.get())) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static void syncModifier(AttributeInstance inst, AttributeModifier mod, boolean active) {
        if (inst == null || inst.hasModifier(mod) == active) return;
        if (active) inst.addTransientModifier(mod);
        else inst.removeModifier(mod);
    }

    private LakeMechanics() {}
}
