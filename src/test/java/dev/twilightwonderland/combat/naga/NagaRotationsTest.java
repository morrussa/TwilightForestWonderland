package dev.twilightwonderland.combat.naga;

import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class NagaRotationsTest {
    @Test void zyxReconstructsOrientationAcrossEveryQuadrantAndBothPoles() {
        for(int yaw=-180;yaw<=180;yaw+=15)
            for(double pitch:new double[]{-180,-135,-90,-89.999,-45,0,45,89.999,90,135,180})
                for(int roll=-180;roll<=180;roll+=20) {
                    Quaterniond q=new Quaterniond().rotationY(Math.toRadians(yaw)).rotateX(Math.toRadians(pitch)).rotateZ(Math.toRadians(roll));
                    Vector3d e=NagaRotations.zyx(q,null);
                    Quaterniond rebuilt=new Quaterniond().rotationZ(e.z).rotateY(e.y).rotateX(e.x);
                    assertEquals(1,Math.abs(q.dot(rebuilt)),1e-7,yaw+" "+pitch+" "+roll);
                }
    }
    @Test void equivalentEulerBranchStaysContinuousAtNinetyDegrees() {
        Vector3d previous=null;
        for(int i=0;i<=400;i++) {
            Quaterniond q=new Quaterniond().rotationZ(.35).rotateY(Math.toRadians(80+i*.05)).rotateX(.7);
            Vector3d e=NagaRotations.zyx(q,previous);
            assertEquals(1,Math.abs(q.dot(new Quaterniond().rotationZ(e.z).rotateY(e.y).rotateX(e.x))),1e-7);
            if(previous!=null)assertTrue(e.distance(previous)<.01);
            previous=e;
        }
    }
}
