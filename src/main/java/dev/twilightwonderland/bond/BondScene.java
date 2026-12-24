package dev.twilightwonderland.bond;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/** Transient, server-owned pairing. Never save AI flags, move either participant to a set, or change gravity. */
public record BondScene(ServerPlayer viewer, float yaw, long endTick) {
    public interface Actor {
        boolean inBondScene();
        float sceneYaw();
        boolean performingFor(ServerPlayer player);
    }

    public static boolean busy(ServerPlayer player) {
        return !player.level().getEntities(player, player.getBoundingBox().inflate(5),
                e -> e instanceof Actor actor && actor.performingFor(player)).isEmpty();
    }

    public static BondScene begin(Mob actor, ServerPlayer viewer, int ticks) {
        float yaw = facing(actor.position(), viewer.position(), viewer.getYRot());
        actor.getNavigation().stop();
        actor.setDeltaMovement(Vec3.ZERO);
        face(actor, yaw);
        steady(viewer);
        return new BondScene(viewer, yaw, actor.level().getGameTime() + ticks);
    }

    public static float facing(Vec3 actor, Vec3 viewer, float viewerYaw) {
        Vec3 delta = viewer.subtract(actor);
        return Mth.wrapDegrees(delta.horizontalDistanceSqr() < 1.0E-5
                ? viewerYaw + 180 : (float) Math.toDegrees(Math.atan2(-delta.x, delta.z)));
    }

    public boolean valid(Mob actor) {
        return actor.isAlive() && viewer.isAlive() && !viewer.isRemoved() && !viewer.isSpectator()
                && !viewer.isPassenger() && !viewer.isSleeping() && viewer.level() == actor.level()
                && actor.distanceToSqr(viewer) <= 25 && viewer.connection != null
                && viewer.connection.connection.isConnected();
    }

    public boolean tick(Mob actor) {
        if (actor.level().getGameTime() >= endTick || !valid(actor)) return false;
        actor.setDeltaMovement(Vec3.ZERO);
        face(actor, yaw);
        steady(viewer);
        return true;
    }

    public static void steady(Player viewer) {
        viewer.setSprinting(false);
        // Cancel lateral drift and buoyancy, not falling, damage, or a teleport out of the scene.
        double y = viewer.isInWater() ? 0 : Math.min(0, viewer.getDeltaMovement().y);
        viewer.setDeltaMovement(0, y, 0);
    }

    public static void face(Mob actor, float yaw) {
        actor.setYRot(yaw);
        actor.yRotO = actor.yBodyRot = actor.yBodyRotO = actor.yHeadRot = actor.yHeadRotO = yaw;
        actor.setXRot(0);
        actor.xRotO = 0;
    }
}
