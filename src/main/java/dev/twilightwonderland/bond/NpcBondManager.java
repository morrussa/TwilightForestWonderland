package dev.twilightwonderland.bond;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.companion.CompanionRecord;
import dev.twilightwonderland.companion.CompanionVessel;
import dev.twilightwonderland.grapple.GrappleBonuses;
import dev.twilightwonderland.grapple.GrappleNetwork;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Persistent per-player NPC bond store under {@code player.getPersistentData().getCompound("twilight_wonderland").getCompound("npcBonds")}.
 * Automatically persists across player death/respawn, bridges {@link WonderlandNpc#WHITE_RABBIT} directly
 * to {@link CompanionVessel}, and feeds Mad Hatter / Brooch bonuses into {@link GrappleBonuses}.
 */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID)
public final class NpcBondManager {
    private static final String BONDS_KEY = "npcBonds";

    public static void init() {
        GrappleBonuses.setHatterLv1PerkProvider(player -> level(player, WonderlandNpc.MAD_HATTER) >= 1);
        GrappleBonuses.setSeatTagBroochProvider(SeatTagBroochItem::isActiveFor);
    }

    public static NpcBondRecord get(Player player, WonderlandNpc npc) {
        if (player == null || npc == null) return new NpcBondRecord();
        if (npc == WonderlandNpc.WHITE_RABBIT && player instanceof ServerPlayer sp) {
            CompanionRecord cr = CompanionVessel.record(sp);
            NpcBondRecord mirror = new NpcBondRecord();
            mirror.setBond(cr.bond());
            mirror.markMet();
            return mirror;
        }
        CompoundTag root = player.getPersistentData().getCompound(TwilightWonderland.MOD_ID);
        CompoundTag bonds = root.getCompound(BONDS_KEY);
        return NpcBondRecord.load(bonds.getCompound(npc.id()));
    }

    public static void save(Player player, WonderlandNpc npc, NpcBondRecord record) {
        if (player == null || npc == null || record == null) return;
        if (npc == WonderlandNpc.WHITE_RABBIT && player instanceof ServerPlayer sp) {
            CompanionRecord cr = CompanionVessel.record(sp);
            cr.setBond(record.bond());
            CompanionVessel.commitChanges(sp);
            return;
        }
        CompoundTag root = player.getPersistentData().getCompound(TwilightWonderland.MOD_ID);
        CompoundTag bonds = root.getCompound(BONDS_KEY);
        boolean syncHatter = npc == WonderlandNpc.MAD_HATTER && player instanceof ServerPlayer
                && NpcBondRecord.load(bonds.getCompound(npc.id())).bond() != record.bond();
        bonds.put(npc.id(), record.save());
        root.put(BONDS_KEY, bonds);
        player.getPersistentData().put(TwilightWonderland.MOD_ID, root);
        if (syncHatter) syncHatterBond(player);
    }

    public static int bond(Player player, WonderlandNpc npc) {
        return get(player, npc).bond();
    }

    public static int level(Player player, WonderlandNpc npc) {
        return get(player, npc).level();
    }

    public static int addBond(Player player, WonderlandNpc npc, int delta) {
        NpcBondRecord rec = get(player, npc);
        rec.markMet();
        int next = rec.addBond(delta);
        save(player, npc, rec);
        return next;
    }

    public static int setBond(Player player, WonderlandNpc npc, int value) {
        NpcBondRecord rec = get(player, npc);
        if (value > 0) rec.markMet();
        int next = rec.setBond(value);
        save(player, npc, rec);
        return next;
    }

    public static void reset(Player player, WonderlandNpc npc) {
        NpcBondRecord rec = get(player, npc);
        rec.reset();
        save(player, npc, rec);
    }

    private static void syncHatterBond(Player player) {
        if (player instanceof ServerPlayer sp && !(sp instanceof FakePlayer) && sp.connection != null) {
            GrappleNetwork.syncHatterBond(sp, bond(sp, WonderlandNpc.MAD_HATTER));
        }
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        syncHatterBond(event.getEntity());
    }

    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        syncHatterBond(event.getEntity());
    }

    @SubscribeEvent
    public static void onDimensionChange(PlayerEvent.PlayerChangedDimensionEvent event) {
        syncHatterBond(event.getEntity());
    }

    /** Ensure NPC bonds survive player death and End portal clones cleanly. */
    @SubscribeEvent
    public static void onPlayerClone(PlayerEvent.Clone event) {
        CompoundTag oldRoot = event.getOriginal().getPersistentData().getCompound(TwilightWonderland.MOD_ID);
        if (!oldRoot.contains(BONDS_KEY)) return;
        CompoundTag newRoot = event.getEntity().getPersistentData().getCompound(TwilightWonderland.MOD_ID);
        newRoot.put(BONDS_KEY, oldRoot.getCompound(BONDS_KEY).copy());
        event.getEntity().getPersistentData().put(TwilightWonderland.MOD_ID, newRoot);
    }

    private NpcBondManager() {}
}
