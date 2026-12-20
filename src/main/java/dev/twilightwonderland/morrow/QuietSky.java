package dev.twilightwonderland.morrow;

import dev.twilightwonderland.TwilightWonderland;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraftforge.event.entity.living.MobSpawnEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID)
public final class QuietSky {
    @SubscribeEvent
    public static void spawn(MobSpawnEvent.PositionCheck event) {
        if (!Morrow.in(event.getEntity().level())) return;
        MobSpawnType type = event.getSpawnType();
        if (type == MobSpawnType.NATURAL || type == MobSpawnType.CHUNK_GENERATION
                || type == MobSpawnType.PATROL || type == MobSpawnType.EVENT)
            event.setResult(Event.Result.DENY);
    }

    @SubscribeEvent
    public static void change(PlayerEvent.PlayerChangedDimensionEvent event) {
        if ((event.getFrom().equals(Morrow.KEY) || event.getTo().equals(Morrow.KEY))
                && event.getEntity() instanceof net.minecraft.server.level.ServerPlayer p)
            dev.twilightwonderland.hallucination.HallucinationSystem.sync(p, true);
    }
}
