package dev.twilightwonderland.companion;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.sen.PlayerSen;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID)
public final class LucidWarning {
    @SubscribeEvent
    public static void warn(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p)
                || p.tickCount % 4 != 0 || !p.isAlive() || p.isSpectator() || PlayerSen.get(p) < 76
                || !SevenCursesWatch.isWatchActive(p)) return;
        var level = p.serverLevel();
        var box = p.getBoundingBox().inflate(0.45);
        for (var shot : level.getEntitiesOfClass(Projectile.class, box.inflate(22))) {
            if (shot.getOwner() == p || !p.hasLineOfSight(shot)) continue;
            Vec3 velocity = shot.getDeltaMovement();
            if (velocity.lengthSqr() < 0.04 || box.clip(shot.position(), shot.position().add(velocity.scale(12))).isEmpty()) continue;
            for (int i = 0; i < 6; i++) {
                Vec3 point = shot.position().add(velocity.scale(i * 0.65));
                level.sendParticles(p, ParticleTypes.ELECTRIC_SPARK, true, point.x, point.y, point.z, 1, 0, 0, 0, 0);
            }
            if (p.getPersistentData().getLong("twilight_wonderland:warn") <= level.getGameTime()) {
                p.getPersistentData().putLong("twilight_wonderland:warn", level.getGameTime() + 20);
                p.playNotifySound(SoundEvents.TRIPWIRE_CLICK_ON, p.getSoundSource(), 0.65F, 1.8F);
            }
            return;
        }
    }
}
