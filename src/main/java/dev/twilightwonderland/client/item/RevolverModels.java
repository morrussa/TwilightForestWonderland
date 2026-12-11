package dev.twilightwonderland.client.item;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.combat.revolver.Cartridge;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ModelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.EnumMap;

@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class RevolverModels {
    public static final ResourceLocation BODY = id("body");
    public static final ResourceLocation TIED_BODY = id("tied_body");
    public static final ResourceLocation CYLINDER = id("cylinder");
    public static final ResourceLocation EJECTOR_ROD = id("ejector_rod");
    public static final ResourceLocation OPEN_YOKE = id("open_yoke");
    public static final ResourceLocation HAMMER = id("hammer");
    public static final ResourceLocation TRIGGER = id("trigger");
    public static final ResourceLocation ROUND = id("round");
    private static final EnumMap<Cartridge, ResourceLocation> ROUNDS = new EnumMap<>(Cartridge.class);
    private static final EnumMap<Cartridge, ItemStack> ICONS = new EnumMap<>(Cartridge.class);

    static {
        for (Cartridge type : Cartridge.values()) {
            ROUNDS.put(type, type == Cartridge.STANDARD ? ROUND : id("round_" + type.id()));
        }
    }

    static ResourceLocation round(Cartridge type) {
        return ROUNDS.get(type);
    }

    static ItemStack icon(Cartridge type) {
        return ICONS.computeIfAbsent(type, cartridge -> new ItemStack(cartridge.item()));
    }

    private static ResourceLocation id(String name) {
        return ResourceLocation.fromNamespaceAndPath(TwilightWonderland.MOD_ID, "item/revolver_parts/" + name);
    }

    @SubscribeEvent
    public static void register(ModelEvent.RegisterAdditional event) {
        for (ResourceLocation id : new ResourceLocation[]{BODY, TIED_BODY, CYLINDER, EJECTOR_ROD, OPEN_YOKE, HAMMER, TRIGGER}) {
            event.register(id);
        }
        ROUNDS.values().forEach(event::register);
    }
}
