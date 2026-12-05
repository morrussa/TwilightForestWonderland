package dev.twilightwonderland.combat.naga;

import net.minecraft.core.particles.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.*;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.*;
import org.joml.Vector3f;

/** A brief ground splash followed by a procedural blood decal; no cloud or potion effects. */
public final class NagaSeverEffects {
    private static final DustParticleOptions BLOOD=new DustParticleOptions(new Vector3f(.48F,.025F,.065F),2.2F);
    public static void burst(ServerLevel level,Vec3 at){
        var hit=level.clip(new ClipContext(at.add(0,2,0),at.add(0,-64,0),ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,null));
        Vec3 ground=hit.getType()==HitResult.Type.MISS?at:hit.getLocation();
        level.sendParticles(BLOOD,ground.x,ground.y+.15,ground.z,12,.8,.06,.8,.025);
        level.playSound(null,at.x,at.y,at.z,SoundEvents.SLIME_SQUISH,SoundSource.HOSTILE,1.5F,.55F);
        NagaBloodStain.spawn(level,at);
    }
    private NagaSeverEffects(){}
}
