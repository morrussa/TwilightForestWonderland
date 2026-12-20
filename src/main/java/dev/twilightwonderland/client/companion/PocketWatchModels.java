package dev.twilightwonderland.client.companion;

import dev.twilightwonderland.TwilightWonderland;
import net.minecraft.client.resources.model.ModelManager;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ModelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;

@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class PocketWatchModels {
    static final ResourceLocation BODY = id("body");
    static final ResourceLocation LID = id("lid");
    static final ResourceLocation NEEDLE = id("needle");
    static final ResourceLocation PAST_BODY = past("body");
    static final ResourceLocation PAST_CHAIN = past("chain");
    static final ResourceLocation PAST_NEEDLE = past("needle");
    private static final Map<PocketWatchMotion.Signal, ResourceLocation> JEWELS = new EnumMap<>(PocketWatchMotion.Signal.class);

    static {
        for (var signal : PocketWatchMotion.Signal.values()) {
            JEWELS.put(signal, id("jewel_" + signal.name().toLowerCase(Locale.ROOT)));
        }
    }

    private static ResourceLocation id(String name) {
        return new ResourceLocation(TwilightWonderland.MOD_ID, "item/pocket_watch/" + name);
    }

    private static ResourceLocation past(String name) {
        return new ResourceLocation(TwilightWonderland.MOD_ID, "item/past_watch/" + name);
    }

    static boolean pastAvailable(ModelManager models) {
        var missing = models.getMissingModel();
        return models.getModel(PAST_BODY) != missing && models.getModel(PAST_CHAIN) != missing
                && models.getModel(PAST_NEEDLE) != missing;
    }

    static ResourceLocation jewel(PocketWatchMotion.Signal signal) {
        return JEWELS.get(signal);
    }

    static boolean available(ModelManager models, PocketWatchMotion.Signal signal) {
        var missing = models.getMissingModel();
        return models.getModel(BODY) != missing && models.getModel(LID) != missing
                && models.getModel(NEEDLE) != missing && models.getModel(jewel(signal)) != missing;
    }

    @SubscribeEvent
    public static void register(ModelEvent.RegisterAdditional event) {
        event.register(BODY);
        event.register(LID);
        event.register(NEEDLE);
        event.register(PAST_BODY);
        event.register(PAST_CHAIN);
        event.register(PAST_NEEDLE);
        JEWELS.values().forEach(event::register);
    }

    private PocketWatchModels() {}
}
