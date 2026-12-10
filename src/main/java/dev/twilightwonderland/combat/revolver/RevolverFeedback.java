package dev.twilightwonderland.combat.revolver;

import dev.twilightwonderland.TwilightWonderland;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID)
public final class RevolverFeedback {
    private static final Map<ServerLevel, List<Smoke>> PENDING_SMOKE = new WeakHashMap<>();

    static void queueSmoke(ServerLevel level, Vec3 point) {
        PENDING_SMOKE.computeIfAbsent(level, unused -> new ArrayList<>()).add(new Smoke(level.getGameTime() + 2, point));
    }

    @SubscribeEvent
    public static void tick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level)) return;
        List<Smoke> pending = PENDING_SMOKE.get(level);
        if (pending == null) return;
        long tick = level.getGameTime();
        pending.removeIf(smoke -> {
            if (smoke.tick() > tick) return false;
            Vec3 at = smoke.point();
            level.sendParticles(ParticleTypes.SMOKE, at.x, at.y, at.z, 1, 0.01, 0.01, 0.01, 0.01);
            return true;
        });
        if (pending.isEmpty()) PENDING_SMOKE.remove(level);
    }

    static void hitBlock(ServerLevel level, Player shooter, BlockHitResult hit) {
        Vec3 at = hit.getLocation().add(Vec3.atLowerCornerOf(hit.getDirection().getNormal()).scale(0.035));
        var state = level.getBlockState(hit.getBlockPos());
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, state), at.x, at.y, at.z, 6, 0.035, 0.045, 0.035, 0.09);
        impactSound(level, shooter, at, RevolverSounds.HIT_BLOCK.get(), SoundSource.BLOCKS, 0.76F);
    }

    static void hitEntity(ServerLevel level, Player shooter, Vec3 at) {
        level.sendParticles(ParticleTypes.DAMAGE_INDICATOR, at.x, at.y, at.z, 3, 0.055, 0.07, 0.055, 0.04);
        impactSound(level, shooter, at, RevolverSounds.HIT_ENTITY.get(), SoundSource.PLAYERS, 0.66F);
    }

    private static void impactSound(ServerLevel level, Player shooter, Vec3 at, SoundEvent sound, SoundSource source, float volume) {
        float radius = sound.getRange(volume);
        ServerPlayer listener = shooter instanceof ServerPlayer serverPlayer && serverPlayer.connection != null
                && shooter.distanceToSqr(at) >= radius * radius ? serverPlayer : null;
        level.playSound(listener, at.x, at.y, at.z, sound, source, volume, 1.0F);
        // Keep the world sound local to contact; a distant shooter still gets a quiet confirmation.
        if (listener != null) listener.playNotifySound(sound, source, volume * 0.48F, 1.0F);
    }

    private record Smoke(long tick, Vec3 point) {}

    private RevolverFeedback() {}
}
