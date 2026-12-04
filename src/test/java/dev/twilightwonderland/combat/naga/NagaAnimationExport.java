package dev.twilightwonderland.combat.naga;

import com.google.gson.Gson;
import org.joml.Vector3d;
import java.nio.file.*;
import java.util.*;

/** Offline authoring bridge; runs the actual runtime sampler/constraints, never ships in the mod. */
public final class NagaAnimationExport {
    public static void main(String[] args) throws Exception {
        Map<String,Object> animations=new LinkedHashMap<>();
        for(var action:new NagaAction[]{NagaAction.BURROW_VERTICAL,NagaAction.BURROW_DIAGONAL,NagaAction.BURROW_TURN}) {
            List<Map<String,Object>> frames=new ArrayList<>();
            List<NagaCombat.PartPose> previous=List.of();
            Vector3d[] previousAngles=new Vector3d[13];
            for(int tick=0;tick<=action.duration;tick++) {
                var pose=NagaPoseSolver.solve(NagaBurrowMotions.sample(action,tick,12),
                        tick==NagaBurrow.LOCK||tick==NagaBurrow.EMERGE?List.of():previous);
                previous=pose;
                List<Object> parts=new ArrayList<>();
                for(int i=0;i<pose.size();i++) {
                    var part=pose.get(i);
                    var rotation=NagaPoseSolver.orientation(part);
                    Vector3d euler=NagaRotations.zyx(rotation,previousAngles[i]);
                    previousAngles[i]=new Vector3d(euler);
                    euler.mul(180/Math.PI);
                    parts.add(Map.of("position",new double[]{part.center().x,part.center().y,part.center().z},
                            "rotation",new double[]{euler.x,euler.y,euler.z},
                            "quaternion",new double[]{rotation.x,rotation.y,rotation.z,rotation.w}));
                }
                frames.add(Map.of("tick",tick,"parts",parts));
            }
            animations.put(action.clip,Map.of("duration",action.duration,"frames",frames));
        }
        Path output=Path.of("build/naga-model/constrained-burrow.json");
        Files.createDirectories(output.getParent());
        Files.writeString(output,new Gson().toJson(Map.of("linkLength",NagaPoseSolver.LINK_LENGTH,
                "maxBendDegrees",Math.toDegrees(NagaPoseSolver.MAX_BEND),"lock",NagaBurrow.LOCK,
                "launch",NagaBurrow.LAUNCH,"land",NagaBurrow.LAND,"peak",NagaBurrow.PEAK,
                "settle",NagaBurrow.SETTLE,"animations",animations)));
        System.out.println("Exported runtime-constrained skeleton to "+output);
    }
}
