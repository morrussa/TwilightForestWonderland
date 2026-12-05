package dev.twilightwonderland.combat.naga;

/** Actual sustained elevation; a single jump never activates the anti-air repetition branch. */
public final class NagaAirMemory {
    private int ticks;
    public void tick(boolean elevated) { ticks=elevated?Math.min(400,ticks+1):Math.max(0,ticks-5); }
    public int ticks(){return ticks;}
    public boolean persistent(){return ticks>=100;}
    public double weight(){return persistent()?35: ticks>=30?10:1.5;}
    public void reset(){ticks=0;}
}
