package dev.twilightwonderland.combat.naga;

/** Seven physical rays and six membrane sectors share a gradual open/close envelope. */
public final class NagaTailFan {
    public static final double[] RAYS={-70,-47,-24,0,24,47,70};
    public static double target(NagaAction action,int age) {
        if(action==NagaAction.TAIL||action==NagaAction.SCATTER||action==NagaAction.BURROW)
            return age < (action==NagaAction.BURROW?36:action==NagaAction.SCATTER?40:76) ? 1 : .18;
        if(action==NagaAction.ROAR||action==NagaAction.RESONATE)return .85;
        if(action==NagaAction.AIR_HUNT)return .12;
        return .12;
    }
    public static double step(double current,NagaAction action,int age) {
        double wanted=target(action,age);
        return current+Math.max(-.055,Math.min(.075,wanted-current));
    }
    public static double rattle(NagaAction action,double age,double openness) {
        boolean warning=action==NagaAction.TAIL&&age<37||action==NagaAction.SCATTER&&age<30
                ||action==NagaAction.BURROW&&age<30;
        return warning?Math.sin(age*2.2)*.07*openness:0;
    }
    private NagaTailFan(){}
}
