package dev.twilightwonderland.relic;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.companion.SevenCursesWatch;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID)
public final class PhantomStep {
    private static final String WINDOW = "twilight_wonderland:phantom_step";

    private static boolean equipped(ServerPlayer p) {
        return p.getItemBySlot(EquipmentSlot.HEAD).is(RabbitRelics.HELM.get())
                && p.getItemBySlot(EquipmentSlot.CHEST).is(RabbitRelics.MAIL.get());
    }

    public static void broken(ServerPlayer p, float remaining) {
        if (remaining > 0 || p.getAbsorptionAmount() <= 0 || !equipped(p)
                || p.getCooldowns().isOnCooldown(RabbitRelics.MAIL.get()) || !SevenCursesWatch.isOneHpActive(p)) return;
        p.getPersistentData().putLong(WINDOW, p.level().getGameTime() + 60);
        p.displayClientMessage(Component.translatable("relic.twilight_wonderland.phantom_helmet"), true);
    }

    @SubscribeEvent
    public static void step(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p)
                || !p.isShiftKeyDown() || p.getPersistentData().getLong(WINDOW) <= p.level().getGameTime()
                || !p.isAlive() || p.isPassenger() || !equipped(p) || !SevenCursesWatch.isOneHpActive(p)) return;
        var level = p.serverLevel();
        Vec3 facing = Vec3.directionFromRotation(0, p.getYRot());
        boolean wall = false;
        for (int i = 1; i <= 10; i++) {
            var delta = facing.scale(i * 0.5);
            var box = p.getBoundingBox().move(delta);
            var pos = BlockPos.containing(p.position().add(delta));
            if (!level.hasChunkAt(pos) || !level.getWorldBorder().isWithinBounds(box)) return;
            if (!level.noCollision(p, box)) {
                if (level.getBlockState(pos).getDestroySpeed(level, pos) < 0
                        || level.getBlockState(pos.above()).getDestroySpeed(level, pos.above()) < 0) return;
                wall = true;
            } else if (wall && !level.containsAnyLiquid(box) && !level.noCollision(p, box.move(0, -0.2, 0))) {
                if (p.randomTeleport(p.getX() + delta.x, p.getY(), p.getZ() + delta.z, true)) {
                    p.getPersistentData().remove(WINDOW);
                    p.getCooldowns().addCooldown(RabbitRelics.MAIL.get(), 300);
                }
                return;
            }
        }
    }
}
