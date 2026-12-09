package dev.twilightwonderland.combat.revolver.menu;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.combat.revolver.GunAttachmentSlot;
import dev.twilightwonderland.combat.revolver.GunAttachments;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.extensions.IForgeMenuType;
import net.minecraftforge.network.NetworkHooks;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

import java.util.List;

public final class GunAttachmentMenus {
    public static final DeferredRegister<MenuType<?>> MENUS =
            DeferredRegister.create(ForgeRegistries.MENU_TYPES, TwilightWonderland.MOD_ID);
    public static final RegistryObject<MenuType<GunAttachmentMenu>> GUN_ATTACHMENTS =
            MENUS.register("gun_attachments", () -> IForgeMenuType.create(GunAttachmentMenu::fromNetwork));

    static void open(ServerPlayer player, int requestedHotbarSlot) {
        Inventory inventory = player.getInventory();
        if (!player.isAlive() || player.isSpectator() || player.containerMenu != player.inventoryMenu
                || !Inventory.isHotbarSlot(requestedHotbarSlot) || inventory.selected != requestedHotbarSlot) return;

        ItemStack gun = inventory.getItem(requestedHotbarSlot);
        if (gun.getCount() != 1 || player.getMainHandItem() != gun) return;
        List<GunAttachmentSlot> mounts = List.copyOf(GunAttachments.slots(gun));
        if (mounts.isEmpty()) return;

        NetworkHooks.openScreen(player, new MenuProvider() {
            @Override
            public Component getDisplayName() {
                return Component.translatable("container.twilight_wonderland.gun_attachments");
            }

            @Override
            public AbstractContainerMenu createMenu(int id, Inventory inv, Player owner) {
                GunAttachmentMenu menu = new GunAttachmentMenu(id, inv, requestedHotbarSlot, gun, mounts);
                return menu.stillValid(owner) ? menu : null;
            }
        }, buf -> {
            buf.writeVarInt(requestedHotbarSlot);
            buf.writeCollection(mounts, FriendlyByteBuf::writeEnum);
        });
    }

    private GunAttachmentMenus() {}
}
