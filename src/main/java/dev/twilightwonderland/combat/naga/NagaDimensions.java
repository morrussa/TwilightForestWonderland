package dev.twilightwonderland.combat.naga;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.combat.collision.OrientedBox;
import dev.twilightwonderland.config.NagaStartupConfig;
import net.minecraftforge.event.entity.EntityEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import twilightforest.entity.boss.Naga;

/** Model units are always sixteen per block. No runtime model-wide scaling. */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID)
public final class NagaDimensions {
    public static final double SEARCH_RADIUS = 48;
    private NagaDimensions() {}
    public static double taper(int part) { return part <= 8 ? 1 : 1 - (part - 8) * .12; }
    public static double height(int part) { return 1.2 * taper(part) + .04; }
    public static OrientedBox box(NagaCombat.PartPose pose, int part, boolean attack) {
        var rotation = new Quaterniond().rotationY(Math.toRadians(-pose.yaw())).rotateX(Math.toRadians(pose.pitch()));
        var center = new Vector3d(pose.center().x, pose.center().y, pose.center().z);
        Vector3d half = part == 0 ? new Vector3d(1.4, 1.15, 1.8)
                : new Vector3d(1.25 * taper(part), 1.2 * taper(part), 1.55);
        if (attack) half.mul(.92);
        return new OrientedBox(center, half, rotation);
    }
    @SubscribeEvent public static void resize(EntityEvent.Size event) {
        if (NagaStartupConfig.enabled() && event.getEntity() instanceof Naga) {
            event.setNewSize(net.minecraft.world.entity.EntityDimensions.scalable(3, 2.4F));
            event.setNewEyeHeight(1.8F);
        }
    }
}
