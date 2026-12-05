package dev.twilightwonderland.combat.naga;

import net.minecraft.world.phys.Vec3;
import java.util.Random;

/** Seeded irregular rest timers and short asymmetric contractions, shared by client and server. */
public final class NagaSpasm {
    private final long seed;
    private Random random;
    private long start,end,lastAge=-1,eventSeed;
    private double strength;
    public NagaSpasm(long seed){this.seed=seed;reset();}
    private void reset(){random=new Random(seed);end=0;next();lastAge=-1;}
    private void next(){
        start=end+24+random.nextInt(100);end=start+5+random.nextInt(6);
        eventSeed=random.nextLong();strength=.18+random.nextDouble()*.23;
    }
    private void seek(long age){
        if(age<lastAge)reset();
        while(age>=end)next();
        lastAge=age;
    }
    public Vec3 offset(long age,int section){
        seek(Math.max(0,age));
        if(age<start||age>=end)return Vec3.ZERO;
        double t=(age-start)/(double)(end-start);
        double envelope=t<.18?t/.18:t<.42?1-(t-.18)/.24*.65:
                t<.60?.35+(t-.42)/.18*.3:.65*(1-(t-.60)/.40);
        Random part=new Random(eventSeed^(0x9e3779b97f4a7c15L*(section+1)));
        double x=part.nextDouble()*2-1,z=part.nextDouble()*2-1;
        double kick=t<.42?1:t<.60?-.35:.25;
        double amplitude=strength*(.25+part.nextDouble()*.75)*envelope;
        return new Vec3(x*amplitude*kick,Math.max(0,part.nextDouble()*amplitude*.7),z*amplitude);
    }
    public boolean active(long age){seek(Math.max(0,age));return age>=start&&age<end;}
}
