package dev.twilightwonderland.combat.naga;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.combat.collision.OrientedBox;
import net.minecraftforge.event.entity.EntityEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import twilightforest.entity.boss.Naga;

/** The same doubled scale governs geometry, backbone motion, reach and attacks. */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID)
public final class NagaDimensions {
    public static final double SCALE = 2;
    public static final double SEARCH_RADIUS = 28 * SCALE;
    private NagaDimensions() {}

    public static float width(int oneBasedSegment) {
        return oneBasedSegment <= 8 ? 1F : 1F - (oneBasedSegment - 8) * 0.12F;
    }

    public static OrientedBox box(NagaCombat.PartPose pose, int part, boolean attack) {
        Quaterniond rotation = new Quaterniond().rotationY(Math.toRadians(-pose.yaw()))
                .rotateX(Math.toRadians(pose.pitch())).rotateZ(Math.toRadians(pose.roll()));
        Vector3d center = new Vector3d(pose.center().x, pose.center().y, pose.center().z);
        Vector3d half;
        if (part == 0) {
            center.add(rotation.transform(new Vector3d(0, 0, 0.32 * SCALE)));
            half = new Vector3d(0.88, 0.72, 1.12).mul(SCALE);
        } else {
            float width = width(part);
            half = new Vector3d(0.82 * width, 0.72 * width, 0.90).mul(SCALE);
        }
        if (attack) half.mul(0.92);
        return new OrientedBox(center, half, rotation);
    }

    @SubscribeEvent public static void resize(EntityEvent.Size event) {
        if (event.getEntity() instanceof Naga) {
            event.setNewSize(event.getNewSize().scale((float) SCALE));
            event.setNewEyeHeight(event.getNewSize().height * 0.75F);
        }
    }
}
