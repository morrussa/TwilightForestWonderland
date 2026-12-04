package dev.twilightwonderland.combat.naga;

import org.joml.Quaterniondc;
import org.joml.Vector3d;
import net.minecraft.util.Mth;

/** Correct ZYX decomposition. JOML 1.10.5's getEulerAnglesZYX has an incorrect X denominator. */
public final class NagaRotations {
    private NagaRotations() {}
    public static Vector3d zyx(Quaterniondc q, Vector3d previous) {
        double x=q.x(),y=q.y(),z=q.z(),w=q.w();
        double m20=2*(x*z-w*y);
        double ry=Math.asin(Mth.clamp(-m20,-1,1));
        double rx,rz;
        if(Math.abs(m20)<0.999999999) {
            rx=Math.atan2(2*(y*z+w*x),1-2*(x*x+y*y));
            rz=Math.atan2(2*(x*y+w*z),1-2*(y*y+z*z));
        } else {
            rx=previous==null?0:previous.x;
            rz=Math.atan2(-2*(x*y-w*z),1-2*(x*x+z*z))+Math.copySign(rx,ry);
        }
        Vector3d first=new Vector3d(rx,ry,rz);
        if(previous==null)return first;
        Vector3d second=new Vector3d(rx+Math.PI,Math.PI-ry,rz+Math.PI);
        near(first,previous);near(second,previous);
        return first.distanceSquared(previous)<=second.distanceSquared(previous)?first:second;
    }
    private static void near(Vector3d value,Vector3d previous) {
        value.x=previous.x+wrap(value.x-previous.x);
        value.y=previous.y+wrap(value.y-previous.y);
        value.z=previous.z+wrap(value.z-previous.z);
    }
    private static double wrap(double v) {
        return Math.atan2(Math.sin(v),Math.cos(v));
    }
}
