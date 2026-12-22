package dev.twilightwonderland.player;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.combat.revolver.FirearmItem;
import dev.twilightwonderland.companion.AbsorptionPools;
import dev.twilightwonderland.companion.CompanionVessel;
import dev.twilightwonderland.companion.SevenCursesWatch;
import dev.twilightwonderland.hallucination.HallucinationSystem;
import dev.twilightwonderland.item.AliceArmorEffects;
import dev.twilightwonderland.item.ArmorSetEffects;
import dev.twilightwonderland.scale.PlayerScaleSystem;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Orders our player-state updates and owns the shared persistent-data lifecycle. */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID)
public final class PlayerStateLifecycle {
    @SubscribeEvent
    public static void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END
                || !(event.player instanceof ServerPlayer player) || player instanceof FakePlayer) return;

        // Resolve attributes and timers before maintaining health or publishing their effects.
        PlayerScaleSystem.tick(player);
        CompanionVessel.tick(player);
        SevenCursesWatch.tick(player);
        ArmorSetEffects.tick(player);
        dev.twilightwonderland.lake.LakeMechanics.tick(player);
        dev.twilightwonderland.lake.PastRabbitEncounters.tick(player);
        dev.twilightwonderland.dealer.Dealer.tickDebt(player);
        HallucinationSystem.tick(player);
    }

    /** Called before Entity copies ForgeData into a save; never sends packets or changes equipment. */
    public static void beforeSave(ServerPlayer player) {
        CompanionVessel.writeSnapshot(player);
        PlayerScaleSystem.writeSnapshot(player);
        AliceArmorEffects.writeSnapshot(player);
    }

    public static void beforeLoad(ServerPlayer player) {
        CompanionVessel.forgetRecord(player);
        PlayerScaleSystem.forgetRecord(player);
        AliceArmorEffects.forgetState(player);
    }

    public static boolean isRestoring(ServerPlayer player) {
        return player instanceof PlayerStateAccess access && access.twilightWonderland$restoringPlayerState();
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void clonePlayer(PlayerEvent.Clone event) {
        if (event.getOriginal() instanceof ServerPlayer original) beforeSave(original);
        CompoundTag data = event.getOriginal().getPersistentData().getCompound(TwilightWonderland.MOD_ID).copy();
        if (event.isWasDeath()) AbsorptionPools.clearOnDeath(data);
        event.getEntity().getPersistentData().put(TwilightWonderland.MOD_ID, data);

        // A respawned player has the same UUID, but owns a new record and container listeners.
        if (event.getOriginal() instanceof ServerPlayer original) {
            beforeLoad(original);
        }
        // Constructors and other clone listeners may already have queried the destination.
        if (event.getEntity() instanceof ServerPlayer replacement) {
            beforeLoad(replacement);
            // ServerPlayer.restoreFrom copies red HP but not absorption on return from the End.
            if (!event.isWasDeath() && replacement.getAbsorptionAmount() == 0) {
                replacement.setAbsorptionAmount(event.getOriginal().getAbsorptionAmount());
            }
        }
    }

    @SubscribeEvent
    public static void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        FirearmItem.clearPlayerState(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        FirearmItem.clearAllState();
    }

    private PlayerStateLifecycle() {}
}
