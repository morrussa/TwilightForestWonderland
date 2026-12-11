package dev.twilightwonderland.combat.revolver.menu;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.combat.revolver.Cartridge;
import dev.twilightwonderland.combat.revolver.FirearmItem;
import dev.twilightwonderland.combat.revolver.RevolverSounds;
import dev.twilightwonderland.combat.revolver.menu.GunAttachmentNetwork.Status;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerContainerEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID)
public final class RevolverControlServer {
    // Main server thread only. Keep the replay watermark across respawns on the same connection.
    private static final Map<ServerGamePacketListenerImpl, RevolverMenuSession<HeldGun>> SESSIONS = new HashMap<>();
    private static final Cartridge[] CARTRIDGES = Cartridge.values();

    static void begin(ServerPlayer player, long request, int slot) {
        if (request <= 0 || !connected(player)) return;
        HeldGun gun = HeldGun.capture(player, slot);
        var session = SESSIONS.computeIfAbsent(player.connection, connection -> new RevolverMenuSession<>());
        if (session.begin(request, now(player), gun) && gun == null) reject(player, request);
    }

    static void choose(ServerPlayer player, long request, String choiceId) {
        var session = SESSIONS.get(player.connection);
        if (session == null || !session.isChoosing(request)) return;
        boolean self = GunAttachmentNetwork.SELF.equals(choiceId);
        Cartridge cartridge = self ? null : cartridge(choiceId);
        var choice = session.choose(request, now(player), self,
                gun -> self ? gun.canFire(player) : cartridge != null && gun.matches(player));
        if (choice == null) {
            reject(player, request);
        } else if (self) {
            choice.binding().level.playSound(null, player, RevolverSounds.COCK.get(), SoundSource.PLAYERS, 0.58F, 0.92F);
            GunAttachmentNetwork.sendStatus(player, request, Status.PREPARED, choice.token());
        } else if (FirearmItem.selectedCartridge(choice.binding().stack) != cartridge) {
            FirearmItem.selectCartridge(choice.binding().stack, cartridge);
            choice.binding().level.playSound(null, player, RevolverSounds.COCK.get(), SoundSource.PLAYERS, 0.44F, 1.14F);
            player.getInventory().setChanged();
            player.inventoryMenu.broadcastChanges();
        }
    }

    static void confirm(ServerPlayer player, long request, UUID authorization) {
        var session = SESSIONS.get(player.connection);
        if (session == null || !session.isAuthorized(request, authorization)) return;
        HeldGun gun = session.confirm(request, authorization, now(player), held -> held.canFire(player));
        boolean fired = gun != null && gun.firearm.fireAtSelf(gun.level, player, InteractionHand.MAIN_HAND);
        GunAttachmentNetwork.sendStatus(player, request, fired ? Status.FIRED : Status.REJECTED, null);
    }

    static void cancel(ServerPlayer player, long request) {
        if (request <= 0 || !connected(player)) return;
        SESSIONS.computeIfAbsent(player.connection, connection -> new RevolverMenuSession<>()).cancel(request);
    }

    static void revoke(ServerPlayer player) {
        var session = SESSIONS.get(player.connection);
        if (session != null) reject(player, session.revoke());
    }

    @SubscribeEvent
    public static void playerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player)) return;
        var session = SESSIONS.get(player.connection);
        if (session != null) reject(player, session.invalidate(now(player), gun -> gun.matches(player), gun -> gun.canFire(player)));
    }

    @SubscribeEvent
    public static void containerOpened(PlayerContainerEvent.Open event) {
        if (event.getEntity() instanceof ServerPlayer player) revoke(player);
    }

    @SubscribeEvent
    public static void changedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) revoke(player);
    }

    @SubscribeEvent
    public static void playerCloned(PlayerEvent.Clone event) {
        if (event.getOriginal() instanceof ServerPlayer player) revoke(player);
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) SESSIONS.remove(player.connection);
    }

    @SubscribeEvent
    public static void serverStopped(ServerStoppedEvent event) {
        SESSIONS.keySet().removeIf(connection -> connection.player.getServer() == event.getServer());
    }

    private static long now(ServerPlayer player) {
        return player.serverLevel().getGameTime();
    }

    private static Cartridge cartridge(String id) {
        for (Cartridge value : CARTRIDGES) {
            if (value.id().equals(id)) return value;
        }
        return null;
    }

    private static void reject(ServerPlayer player, long request) {
        if (request != 0) GunAttachmentNetwork.sendStatus(player, request, Status.REJECTED, null);
    }

    private static boolean connected(ServerPlayer player) {
        return !(player instanceof FakePlayer) && player.connection != null && player.connection.connection.isConnected();
    }

    private static boolean canChoose(ServerPlayer player) {
        return connected(player) && player.isAlive() && !player.isRemoved() && !player.isSpectator()
                && !player.isSleeping() && !player.isUsingItem() && player.containerMenu == player.inventoryMenu
                && player.inventoryMenu.getCarried().isEmpty();
    }

    private record HeldGun(ServerPlayer owner, ServerLevel level, int slot, ItemStack stack, FirearmItem firearm) {
        static HeldGun capture(ServerPlayer player, int slot) {
            if (!canChoose(player) || !Inventory.isHotbarSlot(slot) || player.getInventory().selected != slot) return null;
            ItemStack held = player.getMainHandItem();
            if (held.getCount() != 1 || !(held.getItem() instanceof FirearmItem firearm)
                    || !held.isItemEnabled(player.serverLevel().enabledFeatures())) return null;
            return new HeldGun(player, player.serverLevel(), slot, held, firearm);
        }

        boolean matches(ServerPlayer player) {
            // Do not accept an equal-looking replacement, another dimension with the same key, or another hand.
            return owner == player && player.serverLevel() == level && canChoose(player)
                    && player.getInventory().selected == slot && player.getMainHandItem() == stack
                    && stack.getCount() == 1 && stack.isItemEnabled(level.enabledFeatures());
        }

        boolean canFire(ServerPlayer player) {
            return matches(player) && !player.getCooldowns().isOnCooldown(firearm) && firearm.loaded(stack) > 0;
        }
    }

    private RevolverControlServer() {}
}
