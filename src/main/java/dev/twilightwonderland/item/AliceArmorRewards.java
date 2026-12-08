package dev.twilightwonderland.item;

import dev.twilightwonderland.TwilightWonderland;
import net.minecraft.ChatFormatting;
import net.minecraft.advancements.Advancement;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.entity.player.AdvancementEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import twilightforest.world.registration.TFGenerationSettings;

import java.util.Set;

/** Uses the player's Twilight Forest milestones, including its shared boss participation criteria. */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID)
public final class AliceArmorRewards {
    private static final String RIBBON_GRANTED = "aliceRibbonGranted"; // Also read saves from the prototype.
    private static final String REWARD_MASK = "aliceArmorRewards";
    private static final int SHOES = 1;
    private static final int SKIRT = 2;
    private static final int DRESS = 4;

    private static final ResourceLocation NAGA = milestone("progress_naga");
    private static final ResourceLocation LICH = milestone("progress_lich");
    private static final ResourceLocation LABYRINTH = milestone("progress_labyrinth");
    private static final ResourceLocation KNIGHTS = milestone("progress_knights");
    private static final ResourceLocation YETI = milestone("progress_yeti");
    private static final Set<ResourceLocation> MILESTONES = Set.of(NAGA, LICH, LABYRINTH, KNIGHTS, YETI);

    @SubscribeEvent
    public static void onAdvancement(AdvancementEvent.AdvancementEarnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && MILESTONES.contains(event.getAdvancement().getId())) {
            reconcile(player);
        }
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) reconcile(player);
    }

    @SubscribeEvent
    public static void onChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) reconcile(player);
    }

    private static void reconcile(ServerPlayer player) {
        if (player instanceof FakePlayer || player.isSpectator() || !player.isAlive()) return;
        CompoundTag data = player.getPersistentData().getCompound(TwilightWonderland.MOD_ID);
        boolean entered = player.level().dimension().equals(TFGenerationSettings.DIMENSION_KEY);
        if (!data.getBoolean(RIBBON_GRANTED)) {
            if (!entered) return;
            data.putBoolean(RIBBON_GRANTED, true);
            player.getPersistentData().put(TwilightWonderland.MOD_ID, data);
            deliver(player, new ItemStack(WonderlandItems.ALICE_RIBBON.get()), true);
        }

        int claimed = data.getInt(REWARD_MASK);
        if ((claimed & SHOES) == 0 && completed(player, NAGA)) {
            claimed |= SHOES;
            claim(player, data, claimed, new ItemStack(WonderlandItems.ALICE_SHOES.get()));
        }
        if ((claimed & SKIRT) == 0 && completed(player, LICH)) {
            claimed |= SKIRT;
            claim(player, data, claimed, new ItemStack(WonderlandItems.ALICE_SKIRT.get()));
        }
        if ((claimed & DRESS) == 0 && completed(player, LICH)
                && (completed(player, LABYRINTH) || completed(player, KNIGHTS) || completed(player, YETI))) {
            claim(player, data, claimed | DRESS, new ItemStack(WonderlandItems.ALICE_DRESS.get()));
        }
    }

    private static void claim(ServerPlayer player, CompoundTag data, int mask, ItemStack reward) {
        data.putInt(REWARD_MASK, mask);
        player.getPersistentData().put(TwilightWonderland.MOD_ID, data);
        deliver(player, reward, false);
    }

    private static void deliver(ServerPlayer player, ItemStack reward, boolean ribbon) {
        // Keep pieces already held from the earlier boss-drop implementation.
        Inventory inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            if (inventory.getItem(slot).is(reward.getItem())) return;
        }
        Component itemName = reward.getHoverName();
        if (inventory.getFreeSlot() < 0 || !inventory.add(reward)) {
            ItemEntity drop = player.drop(reward, false);
            if (drop != null) {
                drop.setTarget(player.getUUID());
                drop.setNoPickUpDelay();
            }
        }
        player.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.55F, 1.35F);
        player.sendSystemMessage((ribbon ? Component.translatable("message.twilight_wonderland.alice_ribbon_found")
                : Component.translatable("message.twilight_wonderland.alice_armor_reward", itemName))
                .withStyle(ChatFormatting.AQUA));
    }

    private static boolean completed(ServerPlayer player, ResourceLocation id) {
        Advancement advancement = player.server.getAdvancements().getAdvancement(id);
        return advancement != null && player.getAdvancements().getOrStartProgress(advancement).isDone();
    }

    private static ResourceLocation milestone(String path) {
        return new ResourceLocation("twilightforest", path);
    }

    private AliceArmorRewards() {}
}
