package dev.twilightwonderland.combat.naga;

import net.minecraft.core.particles.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.*;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.*;
import org.joml.Vector3f;

/** Decorative blood haze with no potion effects, terrain damage or damage hitbox. */
public final class NagaSeverEffects {
    private static final DustParticleOptions BLOOD=new DustParticleOptions(new Vector3f(.48F,.025F,.065F),2.2F);
    public static void burst(ServerLevel level,Vec3 at){
        var hit=level.clip(new ClipContext(at.add(0,2,0),at.add(0,-64,0),ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,null));
        Vec3 ground=hit.getType()==HitResult.Type.MISS?at:hit.getLocation();
        level.sendParticles(BLOOD,at.x,at.y,at.z,48,1,.8,1,.02);
        level.playSound(null,at.x,at.y,at.z,SoundEvents.SLIME_SQUISH,SoundSource.HOSTILE,1.5F,.55F);
        AreaEffectCloud mist=new AreaEffectCloud(level,ground.x,ground.y+.12,ground.z);
        mist.setParticle(BLOOD);mist.setRadius(2.8F);mist.setWaitTime(0);mist.setDuration(180);mist.setRadiusPerTick(-.011F);
        level.addFreshEntity(mist);
    }
    private NagaSeverEffects(){}
}
