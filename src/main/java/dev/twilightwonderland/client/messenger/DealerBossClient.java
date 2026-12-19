package dev.twilightwonderland.client.messenger;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.client.item.DealerScene;
import dev.twilightwonderland.dealer.DealerBoss;
import dev.twilightwonderland.dealer.DealerBossNetwork;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.MovementInputUpdateEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Client-side state receiver for {@link DealerBoss} and input lock during the {@code Scene.AWAKEN} cinematic. */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT)
public final class DealerBossClient {
    public static void receive(DealerBossNetwork.State packet) {
        var level = Minecraft.getInstance().level;
        if (level != null
                && level.getEntity(packet.entityId()) instanceof DealerBoss boss
                && boss.getUUID().equals(packet.uuid())) {
            boss.combat().receiveClientState(packet);
        }
    }

    @SubscribeEvent
    public static void onMovementInput(MovementInputUpdateEvent event) {
        if (!DealerScene.isAwakening()) return;
        var input = event.getInput();
        input.forwardImpulse = 0.0F;
        input.leftImpulse = 0.0F;
        input.up = false;
        input.down = false;
        input.left = false;
        input.right = false;
        input.jumping = false;
        input.shiftKeyDown = false;
    }

    @SubscribeEvent
    public static void onInteractionKey(InputEvent.InteractionKeyMappingTriggered event) {
        if (DealerScene.isAwakening()) {
            event.setCanceled(true);
            event.setSwingHand(false);
        }
    }

    private DealerBossClient() {}
}
