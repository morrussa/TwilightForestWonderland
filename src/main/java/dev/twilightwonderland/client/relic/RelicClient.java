package dev.twilightwonderland.client.relic;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.client.companion.ClientCompanionState;
import dev.twilightwonderland.companion.SevenCursesWatch;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import net.minecraftforge.registries.ForgeRegistries;

@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.MOD)
public final class RelicClient {
    private static final ResourceLocation PULL = ResourceLocation.fromNamespaceAndPath("minecraft", "pull");
    private static final ResourceLocation PULLING =
            ResourceLocation.fromNamespaceAndPath("minecraft", "pulling");

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            Item bow = item("altered_triple_bow");
            if (bow != null) {
                ItemProperties.register(bow, PULL, (stack, level, entity, seed) -> {
                    if (entity == null || entity.getUseItem() != stack) return 0.0F;
                    return (stack.getUseDuration() - entity.getUseItemRemainingTicks()) / 20.0F;
                });
                ItemProperties.register(bow, PULLING,
                        (stack, level, entity, seed) -> entity != null && entity.isUsingItem()
                                && entity.getUseItem() == stack ? 1.0F : 0.0F);
            }

            Item glass = item("altered_glass_sword");
            if (glass != null) {
                ItemProperties.register(glass, ResourceLocation.fromNamespaceAndPath(
                                TwilightWonderland.MOD_ID, "braced"),
                        RelicClient::glassBraced);
            }

            Item drain = item("altered_lifedrain_scepter");
            if (drain != null) {
                ItemProperties.register(drain, ResourceLocation.fromNamespaceAndPath(
                                TwilightWonderland.MOD_ID, "feeding"),
                        (stack, level, entity, seed) -> entity != null && entity.isUsingItem()
                                && entity.getUseItem() == stack ? 1.0F : 0.0F);
            }
        });
    }

    private static float glassBraced(ItemStack stack, ClientLevel level,
                                     net.minecraft.world.entity.LivingEntity entity, int seed) {
        if (entity != null && entity == Minecraft.getInstance().player) {
            return ClientCompanionState.isOneHpWatchActive() && ClientCompanionState.watchBasePool() >= 6 ? 1 : 0;
        }
        return entity instanceof Player player && player.getAbsorptionAmount() >= 6.0F
                && SevenCursesWatch.isOneHpActive(player) ? 1.0F : 0.0F;
    }

    private static Item item(String path) {
        Item item = ForgeRegistries.ITEMS.getValue(
                ResourceLocation.fromNamespaceAndPath(TwilightWonderland.MOD_ID, path));
        return item == Items.AIR ? null : item;
    }

    private RelicClient() {}
}
