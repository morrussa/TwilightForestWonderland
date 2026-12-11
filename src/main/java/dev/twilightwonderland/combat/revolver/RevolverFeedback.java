package dev.twilightwonderland.combat.revolver;

import dev.twilightwonderland.TwilightWonderland;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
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
    private static final DustParticleOptions TRACER_DUST = new DustParticleOptions(
            Vec3.fromRGB24(Cartridge.TRACER.color()).toVector3f(), 0.85F);
    private static final DustParticleOptions ARTERIAL_MIST = new DustParticleOptions(
            Vec3.fromRGB24(0x7A060E).toVector3f(), 1.35F);
    private static final BlockParticleOption BLOOD_DROPS = new BlockParticleOption(
            ParticleTypes.BLOCK, Blocks.REDSTONE_BLOCK.defaultBlockState());

    static void discharge(ServerLevel level, Player player, InteractionHand hand, Vec3 eye, Vec3 forward,
                          double muzzleDistance, SoundEvent report, Cartridge cartridge) {
        level.playSound(null, player, report, SoundSource.PLAYERS, 0.91F, 1.0F);
        HumanoidArm arm = hand == InteractionHand.MAIN_HAND ? player.getMainArm() : player.getMainArm().getOpposite();
        double side = arm == HumanoidArm.RIGHT ? 0.24D : -0.24D;
        Vec3 lateral = new Vec3(-forward.z, 0.0D, forward.x).normalize().scale(side);
        Vec3 muzzle = eye.add(forward.scale(muzzleDistance)).add(lateral).add(0.0D, -0.17D, 0.0D);
        PENDING_SMOKE.computeIfAbsent(level, unused -> new ArrayList<>()).add(new Smoke(level.getGameTime() + 2, muzzle));
        if (cartridge == Cartridge.BLANK) {
            level.sendParticles(ParticleTypes.SMALL_FLAME, muzzle.x, muzzle.y, muzzle.z, 3, 0.02D, 0.02D, 0.02D, 0.01D);
        }
    }

    static void tracer(ServerLevel level, Vec3 start, Vec3 end) {
        double length = start.distanceTo(end);
        if (length <= 0.0D) return;
        int samples = Mth.clamp(Mth.ceil(length), 1, 32);
        // Keep each particle on the clipped ray itself, not on a line from the offset muzzle.
        for (int i = 0; i < samples; i++) {
            Vec3 at = start.lerp(end, (i + 0.5D) / samples);
            level.sendParticles(TRACER_DUST, at.x, at.y, at.z, 1, 0.0D, 0.0D, 0.0D, 0.0D);
        }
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

    static void hitSelf(ServerLevel level, Player shooter, Vec3 eye, Vec3 forward, Cartridge cartridge) {
        int scale = cartridge == Cartridge.SCATTER ? 2 : 1;
        Vec3 exit = eye.subtract(forward.scale(0.28D));
        level.sendParticles(BLOOD_DROPS, exit.x, exit.y, exit.z, 18 * scale, 0.16, 0.14, 0.16, 0.22);
        level.sendParticles(ARTERIAL_MIST, exit.x, exit.y, exit.z, 14 * scale, 0.22, 0.18, 0.22, 0.06);
        level.sendParticles(ParticleTypes.DAMAGE_INDICATOR, eye.x, eye.y, eye.z, 4 * scale, 0.12, 0.12, 0.12, 0.05);
        impactSound(level, shooter, eye, RevolverSounds.HIT_ENTITY.get(), SoundSource.PLAYERS, 0.88F);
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
