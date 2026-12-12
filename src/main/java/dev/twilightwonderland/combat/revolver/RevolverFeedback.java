package dev.twilightwonderland.combat.revolver;

import dev.twilightwonderland.combat.revolver.menu.GunAttachmentNetwork;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.List;

public final class RevolverFeedback {
    private static final DustParticleOptions ARTERIAL_MIST = new DustParticleOptions(
            Vec3.fromRGB24(0x7A060E).toVector3f(), 1.35F);
    private static final BlockParticleOption BLOOD_DROPS = new BlockParticleOption(
            ParticleTypes.BLOCK, Blocks.REDSTONE_BLOCK.defaultBlockState());

    static void discharge(ServerLevel level, Player player, InteractionHand hand, Vec3 eye, Vec3 forward,
                          double muzzleDistance, SoundEvent report, Cartridge cartridge,
                          List<GunAttachmentNetwork.VisualRay> rays) {
        float volume = switch (cartridge) {
            case SCATTER -> 1.02F;
            case TRACER -> 0.94F;
            case BRINE -> 0.96F;
            case BLANK -> 0.78F;
            case STANDARD -> 0.92F;
        };
        float pitch = switch (cartridge) {
            case SCATTER -> 0.82F;
            case TRACER -> 1.12F;
            case BRINE -> 1.28F;
            case BLANK -> 1.24F;
            case STANDARD -> 0.97F + level.random.nextFloat() * 0.06F;
        };
        level.playSound(null, player, report, SoundSource.PLAYERS, volume, pitch);
        HumanoidArm arm = hand == InteractionHand.MAIN_HAND ? player.getMainArm() : player.getMainArm().getOpposite();
        boolean rightArm = arm == HumanoidArm.RIGHT;
        double side = rightArm ? 0.24D : -0.24D;
        Vec3 lateral = new Vec3(-forward.z, 0.0D, forward.x);
        if (lateral.lengthSqr() > 1e-6D) lateral = lateral.normalize().scale(side);
        Vec3 muzzle = eye.add(forward.scale(muzzleDistance)).add(lateral).add(0.0D, -0.17D, 0.0D);
        if (!rays.isEmpty()) {
            GunAttachmentNetwork.sendShotVisual(player, rightArm, cartridge, muzzle, rays);
        }
    }

    static void hitBlock(ServerLevel level, Player shooter, BlockHitResult hit) {
        Vec3 at = hit.getLocation().add(Vec3.atLowerCornerOf(hit.getDirection().getNormal()).scale(0.04));
        impactSound(level, shooter, at, RevolverSounds.HIT_BLOCK.get(), SoundSource.BLOCKS, 0.78F);
    }

    static void hitEntity(ServerLevel level, Player shooter, Vec3 at) {
        impactSound(level, shooter, at, RevolverSounds.HIT_ENTITY.get(), SoundSource.PLAYERS, 0.72F);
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

    private RevolverFeedback() {}
}
