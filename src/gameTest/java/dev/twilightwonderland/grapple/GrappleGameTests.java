package dev.twilightwonderland.grapple;

import com.mojang.authlib.GameProfile;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.bond.NpcBondManager;
import dev.twilightwonderland.bond.WonderlandNpc;
import dev.twilightwonderland.hatter.MadHatterDialogue;
import dev.twilightwonderland.hatter.MadHatterEntities;
import dev.twilightwonderland.item.WonderlandItems;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ClientboundCustomPayloadPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@GameTestHolder(TwilightWonderland.MOD_ID)
@PrefixGameTestTemplate(false)
public final class GrappleGameTests {
    private static ServerPlayer player(GameTestHelper helper, List<Integer> bonds) {
        var level = helper.getLevel();
        var player = new ServerPlayer(level.getServer(), level, new GameProfile(UUID.randomUUID(), "GrappleTest"));
        // PacketDistributor.PLAYER sends straight to Connection, bypassing ServerGamePacketListenerImpl.send.
        var connection = new Connection(PacketFlow.SERVERBOUND) {
            @Override public void send(Packet<?> packet) {
                if (!(packet instanceof ClientboundCustomPayloadPacket payload)
                        || !payload.getIdentifier().toString().equals(TwilightWonderland.MOD_ID + ":grapple")) return;
                var data = payload.getData();
                try {
                    if (data.readUnsignedByte() == 4) {
                        bonds.add(GrappleNetwork.HatterBondPacket.decode(data).bond());
                        helper.assertFalse(data.isReadable(), "Unexpected bond payload data");
                    }
                } finally {
                    data.release();
                }
            }
        };
        player.connection = new ServerGamePacketListenerImpl(level.getServer(), connection, player);
        BlockPos start = helper.absolutePos(new BlockPos(2, 1, 1));
        player.moveTo(start.getX() + 0.5, start.getY(), start.getZ() + 0.5, 0, 0);
        return player;
    }

    @GameTest(template = "empty", batch = "grapple")
    public static void modeTagsDoNotPermitDuplicateDialogueRewards(GameTestHelper helper) {
        var player = player(helper, new ArrayList<>());
        var hatter = helper.spawn(MadHatterEntities.MAD_HATTER.get(), 2, 1, 3);
        var hook = WonderlandItems.HATTER_GRAPPLE_HOOK.get();
        var inventory = player.getInventory();
        Runnable ask = () -> MadHatterDialogue.handleAction(player, hatter.getId(), MadHatterDialogue.Action.ASK_GRAPPLE);
        ask.run();
        helper.assertTrue(inventory.countItem(hook) == 1, "First claim must grant one hook");
        ItemStack original = inventory.removeItemNoUpdate(0);
        HatterGrappleHookItem.toggleMode(original);
        inventory.setItem(23, original);
        ask.run();
        helper.assertTrue(inventory.countItem(hook) == 1, "Tagged backpack hook must count");
        HatterGrappleHookItem.toggleMode(original);
        player.setItemInHand(InteractionHand.OFF_HAND, inventory.removeItemNoUpdate(23));
        ask.run();
        helper.assertTrue(inventory.countItem(hook) == 1, "Tagged offhand hook must count");
        player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
        ask.run();
        helper.assertTrue(inventory.countItem(hook) == 1, "Missing hook should be replaceable");
        helper.assertTrue(NpcBondManager.bond(player, WonderlandNpc.MAD_HATTER) == 5, "Only the first claim grants bond");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "grapple")
    public static void idleRangeTracksOwnerBondOnBothSidesOfThreshold(GameTestHelper helper) {
        var updates = new ArrayList<Integer>();
        var player = player(helper, updates);
        NpcBondManager.onLogin(new PlayerEvent.PlayerLoggedInEvent(player));
        NpcBondManager.setBond(player, WonderlandNpc.MAD_HATTER, 88);
        helper.assertTrue(GrappleBonuses.swingRange(player) == 28 && GrappleBonuses.seatPlantRange(player) == 22,
                "At level three a 26-block target must be in range");
        NpcBondManager.onRespawn(new PlayerEvent.PlayerRespawnEvent(player, false));
        NpcBondManager.onDimensionChange(new PlayerEvent.PlayerChangedDimensionEvent(player, Level.OVERWORLD, Level.NETHER));
        NpcBondManager.setBond(player, WonderlandNpc.MAD_HATTER, 88);
        NpcBondManager.reset(player, WonderlandNpc.MAD_HATTER);
        helper.assertTrue(updates.equals(List.of(0, 88, 88, 88, 0)), "Wrong owner packets: " + updates);
        helper.assertTrue(GrappleBonuses.swingRange(player) == 24 && GrappleBonuses.seatPlantRange(player) == 18,
                "Reset must remove both range bonuses");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "grapple")
    public static void releasePreservesSwingMomentumAndLastAnchor(GameTestHelper helper) {
        var player = player(helper, new ArrayList<>());
        helper.setBlock(2, 2, 6, Blocks.STONE);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(WonderlandItems.HATTER_GRAPPLE_HOOK.get()));
        try {
            GrappleManager.handleFireOrInteract(player, InteractionHand.MAIN_HAND, false, false);
            var state = GrappleManager.stateFor(player.getUUID());
            helper.assertTrue(state.phase == GrappleManager.Phase.SWINGING, "Expected a real latch");
            Vec3 hit = state.anchorPos;
            Vec3 velocity = new Vec3(0.74, 0.24, 0.93);
            player.setDeltaMovement(velocity);
            GrappleManager.handleReleaseSwing(player);
            helper.assertTrue(state.phase == GrappleManager.Phase.IDLE && state.anchorPos.equals(hit), "Lost return anchor");
            helper.assertTrue(velocity.equals(player.getDeltaMovement()), "Release erased momentum");
            helper.succeed();
        } finally {
            GrappleManager.onLogout(new PlayerEvent.PlayerLoggedOutEvent(player));
        }
    }
}
