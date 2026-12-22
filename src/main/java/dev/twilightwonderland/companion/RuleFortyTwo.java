package dev.twilightwonderland.companion;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.item.WonderlandItems;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import top.theillusivec4.curios.api.CuriosApi;

/** A single loan per separation. Never displace another curio, reset its slots or fight a veto. */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID)
public final class RuleFortyTwo {
    private static final String KEY = "twilight_wonderland:rule42";
    private static final String RELEASED = "twilight_wonderland:signed_off";
    static final float LOAN = 424242;

    public static boolean signedOff(Player p) {
        return p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).getBoolean(RELEASED);
    }

    public static void signOff(ServerPlayer p) {
        var data = p.getPersistentData();
        var persisted = data.getCompound(Player.PERSISTED_NBT_TAG);
        persisted.putBoolean(RELEASED, true);
        data.put(Player.PERSISTED_NBT_TAG, persisted);
        endContract(p);
    }

    /** A dead messenger also cancels the loan, but does not earn the Morrow handover ending. */
    static void endContract(ServerPlayer p) {
        var data = p.getPersistentData();
        settle(p, data.getCompound(KEY));
        data.remove(KEY);
    }

    public static boolean absent(ServerPlayer p) {
        return p.getPersistentData().contains(KEY) && !SevenCursesWatch.isEquipped(p);
    }

    static boolean remember(ServerPlayer p) {
        var data = p.getPersistentData().getCompound(KEY);
        if (!data.contains("returned") || p.level().getGameTime() - data.getLong("returned") < 24000
                || RabbitMemory.silentDimension(p.level().dimension().location()) || p.getRandom().nextInt(42) != 0) return false;
        data.remove("returned");
        return true;
    }

    public static float ordinary(ServerPlayer p) {
        return Math.max(0, p.getAbsorptionAmount() - p.getPersistentData().getCompound(KEY).getFloat("loan"));
    }

    /** Removing a particular source (e.g. an expiring potion) is not a hit against the loan. */
    static void setOrdinary(ServerPlayer p, float amount) {
        var data = p.getPersistentData().getCompound(KEY);
        float total = Math.max(0, amount) + data.getFloat("loan");
        if (data.contains("loan")) data.putFloat("last", total);
        p.setAbsorptionAmount(total);
    }

    static void observeTotal(ServerPlayer p) {
        var data = p.getPersistentData().getCompound(KEY);
        if (data.contains("loan")) reconcile(data, p.getAbsorptionAmount());
    }

    private static void settle(ServerPlayer p, CompoundTag data) {
        if (data.contains("loan")) {
            reconcile(data, p.getAbsorptionAmount());
            float remaining = ordinary(p);
            data.remove("loan");
            data.remove("last");
            p.setAbsorptionAmount(remaining);
            RuleDisplay.send(p, 0);
        }
        data.remove("ticks");
    }

    private static void reconcile(CompoundTag data, float total) {
        float loss = Math.max(0, data.getFloat("last") - total);
        data.putFloat("loan", Math.max(0, data.getFloat("loan") - loss));
        data.putFloat("last", total);
    }

    private static void say(ServerPlayer p, String key) {
        if (!RabbitMemory.silentDimension(p.level().dimension().location()))
            p.displayClientMessage(Component.translatable("rule.twilight_wonderland." + key), false);
    }

    @SubscribeEvent
    public static void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p)
                || p instanceof FakePlayer || !p.isAlive() || signedOff(p)) return;
        var root = p.getPersistentData();
        var data = root.getCompound(KEY);
        if (CompanionVessel.record(p).whiteRabbitSlain()) {
            settle(p, data);
            root.remove(KEY);
            return;
        }
        if (p.isCreative() || p.isSpectator()) {
            settle(p, data);
            root.remove(KEY);
            return;
        }
        if (SevenCursesWatch.isEquipped(p)) {
            if (data.getInt("ticks") > 0) {
                settle(p, data);
                say(p, "back");
                data.putLong("returned", p.level().getGameTime());
            }
            if (!root.contains(KEY)) root.put(KEY, data);
            return;
        }
        if (!root.contains(KEY)) return;
        int t = data.getInt("ticks") + 1;
        data.putInt("ticks", t);
        if (t == 10) {
            RuleDisplay.send(p, t);
            p.setAbsorptionAmount(p.getAbsorptionAmount() + LOAN);
            data.putFloat("loan", LOAN);
            data.putFloat("last", p.getAbsorptionAmount());
            say(p, "first");
        }
        if (t == 40) {
            p.playNotifySound(SoundEvents.WOODEN_DOOR_CLOSE, p.getSoundSource(), 1, 1.5F);
            say(p, "second");
        }
        if (t == 80) RuleDisplay.send(p, t);
        if (t == 120) say(p, "third");
        if (t >= 180 && t % 20 == 0 && retry(p)) {
            settle(p, data);
            data.putLong("returned", p.level().getGameTime());
            say(p, "back");
            CompanionVessel.onContractEquipmentChanged(p);
        }
    }

    private static boolean retry(ServerPlayer p) {
        var handler = CuriosApi.getCuriosInventory(p).resolve()
                .flatMap(inv -> inv.getStacksHandler(SevenCursesWatch.SLOT_CHARM));
        if (handler.isEmpty()) return false;
        var slots = handler.get().getStacks();
        var charm = WonderlandItems.RABBIT_CHARM.get();
        int index = -1;
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
            if (p.getInventory().getItem(i).is(charm)) { index = i; break; }
        }
        ItemStack item = index < 0 ? new ItemStack(charm) : p.getInventory().getItem(index).copyWithCount(1);
        CompanionVessel.syncCharmStack(item, CompanionVessel.record(p));
        for (int i = 0; i < slots.getSlots(); i++) {
            if (slots.getStackInSlot(i).isEmpty() && slots.insertItem(i, item, true).isEmpty()
                    && slots.insertItem(i, item, false).isEmpty()) {
                if (index >= 0) p.getInventory().removeItem(index, 1);
                return SevenCursesWatch.isEquipped(p);
            }
        }
        return false;
    }

    @SubscribeEvent
    public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer p && p.getPersistentData().getCompound(KEY).contains("loan"))
            RuleDisplay.send(p, p.getPersistentData().getCompound(KEY).getInt("ticks"));
    }

    @SubscribeEvent
    public static void respawn(PlayerEvent.PlayerRespawnEvent event) {
        if (!event.isEndConquered() && event.getEntity() instanceof ServerPlayer p) RuleDisplay.send(p, 0);
    }

    @SubscribeEvent
    public static void clone(PlayerEvent.Clone event) {
        var old = event.getOriginal().getPersistentData();
        if (!old.contains(KEY)) return;
        var data = old.getCompound(KEY).copy();
        if (event.isWasDeath()) {
            data.remove("loan");
            data.remove("last");
        }
        event.getEntity().getPersistentData().put(KEY, data);
    }
}
