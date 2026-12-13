package dev.twilightwonderland.combat.naga;

import dev.twilightwonderland.TwilightWonderland;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Recheck the visible part before accepting a vanilla melee hit against Wonderland Naga / remnants. */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID)
public final class NagaInteractions {
    @SubscribeEvent
    public static void attack(AttackEntityEvent event) {
        Entity part = event.getTarget();
        Player player = event.getEntity();
        if (!NagaRaycast.handles(part)) return;
        Vec3 from = player.getEyePosition(), to = from.add(player.getViewVector(1).scale(player.getEntityReach() + 0.5));
        var hit = NagaRaycast.clip(part, from, to);
        if (hit.isEmpty() || player.level().clip(new ClipContext(from, hit.get(), ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, player)).getType() != HitResult.Type.MISS) {
            event.setCanceled(true);
        }
    }

    private NagaInteractions() {}
}
