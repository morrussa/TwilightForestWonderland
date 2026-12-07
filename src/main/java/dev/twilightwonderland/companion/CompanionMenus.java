package dev.twilightwonderland.companion;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.config.WonderlandConfig;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraftforge.common.extensions.IForgeMenuType;
import net.minecraftforge.network.NetworkHooks;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class CompanionMenus {
    public static final DeferredRegister<MenuType<?>> MENUS =
            DeferredRegister.create(ForgeRegistries.MENU_TYPES, TwilightWonderland.MOD_ID);

    public static final RegistryObject<MenuType<CompanionMenu>> COMPANION_MENU =
            MENUS.register("companion_menu", () -> IForgeMenuType.create(CompanionMenu::fromNetwork));

    public static void openCompanionScreen(
            ServerPlayer player,
            WonderlandCompanion companion,
            int requestedTab,
            int curiosPage) {
        if (companion == null || !companion.isAlive() || !companion.belongsTo(player)) return;
        boolean backpackEnabled = WonderlandConfig.COMPANION_BACKPACK_ENABLED.get();
        boolean curiosEnabled = WonderlandConfig.COMPANION_CURIOS_ENABLED.get();
        boolean equipmentEnabled = WonderlandConfig.COMPANION_EQUIPMENT_ENABLED.get();

        int tab = sanitizeTab(requestedTab, backpackEnabled, curiosEnabled);
        int flags = (backpackEnabled ? 1 : 0) | (curiosEnabled ? 2 : 0) | (equipmentEnabled ? 4 : 0);
        int safePage = Math.max(0, curiosPage);

        CompanionRecord rec = CompanionVessel.record(player);
        companion.syncRecordFlags(rec);
        int watchThreshold = WonderlandConfig.COMPANION_TELEPORT_WATCH_BOND.get();
        boolean watchUnlocked = rec.hasUnlockedPocketWatch(watchThreshold);

        NetworkHooks.openScreen(player, new MenuProvider() {
            @Override
            public Component getDisplayName() {
                return Component.translatable("container.twilight_wonderland.companion_menu");
            }

            @Override
            public AbstractContainerMenu createMenu(int containerId, Inventory inv, Player p) {
                return new CompanionMenu(containerId, inv, companion, tab, safePage, flags, watchThreshold, watchUnlocked);
            }
        }, buf -> {
            buf.writeVarInt(companion.getId());
            buf.writeByte(tab);
            buf.writeVarInt(safePage);
            buf.writeByte(flags);
            buf.writeVarInt(watchThreshold);
            buf.writeBoolean(watchUnlocked);
        });
    }

    public static int sanitizeTab(int requested, boolean backpackEnabled, boolean curiosEnabled) {
        if (requested == CompanionMenu.TAB_BACKPACK && backpackEnabled) return CompanionMenu.TAB_BACKPACK;
        if (requested == CompanionMenu.TAB_CURIOS && curiosEnabled) return CompanionMenu.TAB_CURIOS;
        if (requested == CompanionMenu.TAB_TACTICS) return CompanionMenu.TAB_TACTICS;
        if (backpackEnabled) return CompanionMenu.TAB_BACKPACK;
        if (curiosEnabled) return CompanionMenu.TAB_CURIOS;
        return CompanionMenu.TAB_TACTICS;
    }

    private CompanionMenus() {}
}
