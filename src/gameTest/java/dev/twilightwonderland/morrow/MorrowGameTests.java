package dev.twilightwonderland.morrow;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.decor.WonderlandDecorContent;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import twilightforest.init.TFBlocks;

@GameTestHolder(TwilightWonderland.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MorrowGameTests {
    @GameTest(template = "empty", batch = "morrow_sign", timeoutTicks = 400)
    public static void handoverIsPersonalAndPermanent(GameTestHelper helper) {
        var world = helper.getLevel().getServer().getLevel(Morrow.KEY);
        // Load the resident's entity section before signing, as a real nearby player would.
        world.setChunkForced(0, 7, true);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(world.isPositionEntityTicking(Handover.DESK.north(2)),
                        "Waiting for the office to tick"))
                .thenExecute(() -> {
                    try { checkHandover(helper, world); }
                    finally { world.setChunkForced(0, 7, false); }
                }).thenSucceed();
    }

    private static void checkHandover(GameTestHelper helper, net.minecraft.server.level.ServerLevel world) {
        var p = new net.minecraft.server.level.ServerPlayer(world.getServer(), world,
                new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "KeeperTest"));
        p.connection = new net.minecraft.server.network.ServerGamePacketListenerImpl(world.getServer(),
                new net.minecraft.network.Connection(net.minecraft.network.protocol.PacketFlow.SERVERBOUND), p) {
            @Override public void send(net.minecraft.network.protocol.Packet<?> packet) {}
            @Override public void disconnect(net.minecraft.network.chat.Component reason) {}
        };
        try {
            p.setPos(0.5, 160, 130.5);
            helper.assertTrue(world.getBlockEntity(Handover.DESK) instanceof net.minecraft.world.level.block.entity.LecternBlockEntity lectern
                    && !lectern.getBook().isEmpty(), "Handover ledger was not saved");
            var watch = dev.twilightwonderland.item.WonderlandItems.RABBIT_CHARM.get();
            var slots = top.theillusivec4.curios.api.CuriosApi.getCuriosInventory(p).resolve().orElseThrow()
                    .getStacksHandler("charm").orElseThrow().getStacks();
            slots.setStackInSlot(0, watch.getDefaultInstance());
            var record = dev.twilightwonderland.companion.CompanionVessel.record(p);
            record.setProgressMask(1);
            record.setOneHpInitialized(true);
            record.setWatchTempHpPool(15);
            p.setHealth(1);
            p.setAbsorptionAmount(17);
            record.satchel().setItem(0, net.minecraft.world.item.Items.APPLE.getDefaultInstance());
            helper.assertTrue(!Handover.sign(p) && slots.getStackInSlot(0).is(watch), "Occupied pack must veto handover");
            record.satchel().clearContent();
            helper.assertTrue(Handover.sign(p), "Signing failed");
            helper.assertTrue(p.getMaxHealth() >= 20 && p.getHealth() == 16 && p.getAbsorptionAmount() == 2, "Lost external hearts");
            helper.assertTrue(!dev.twilightwonderland.companion.SevenCursesWatch.tryForceEquip(p, watch.getDefaultInstance()),
                    "Watch returned after handover");
            var residents = world.getEntitiesOfClass(dev.twilightwonderland.companion.WonderlandCompanion.class,
                    new net.minecraft.world.phys.AABB(Handover.DESK).inflate(6), Handover::resident);
            helper.assertTrue(!residents.isEmpty() && residents.get(0).shouldBeSaved(), "No persistent resident");
            var saved = new net.minecraft.nbt.CompoundTag();
            helper.assertTrue(residents.get(0).save(saved), "Resident rejected serialization");
            var copy = dev.twilightwonderland.companion.CompanionEntities.ALICE_COMPANION.get().create(world);
            copy.load(saved);
            helper.assertTrue(Handover.resident(copy) && copy.shouldBeSaved(), "Resident lost after reload");
            residents.forEach(net.minecraft.world.entity.Entity::discard);
        } finally {
            dev.twilightwonderland.companion.CompanionVessel.forgetRecord(p);
            p.discard();
        }
    }

    @GameTest(template = "empty", batch = "morrow", timeoutTicks = 400)
    public static void cityLoadsOutOfOrder(GameTestHelper helper) {
        var world = helper.getLevel().getServer().getLevel(Morrow.KEY);
        helper.assertTrue(world != null && world.dimensionType().hasFixedTime(), "Morrow missing or not fixed daylight");
        helper.assertTrue(world.getBlockState(new BlockPos(0, 160, 128)).is(Blocks.LECTERN), "Missing registry");
        helper.assertTrue(world.getBlockState(new BlockPos(-140, 161, 23)).is(WonderlandDecorContent.WONDERLAND_SWING.get()), "Missing swing");
        helper.assertTrue(world.getBlockState(new BlockPos(128, 161, 11)).is(Blocks.WHITE_CARPET), "Missing court cushion");
        helper.assertTrue(world.getBlockState(new BlockPos(-10, 161, -6)).is(Blocks.POTTED_BLUE_ORCHID), "Missing key pot");
        helper.assertTrue(world.getBlockState(MorrowTravel.RETURN).is(TFBlocks.HUGE_STALK.get()), "Missing return stem");
        helper.assertTrue(world.getBlockState(MorrowTravel.SPAWN).isAir(), "Arrival obstructed");
        helper.assertTrue(world.getBlockState(new BlockPos(0, 159, -64)).is(MorrowBlocks.IVORY_BRICKS.get()), "Disconnected bridge");
        for (var item : net.minecraftforge.registries.ForgeRegistries.BLOCKS.getKeys()) {
            if (item.getNamespace().equals(TwilightWonderland.MOD_ID) && item.getPath().startsWith("morrow_"))
                helper.assertTrue(net.minecraftforge.registries.ForgeRegistries.ITEMS.containsKey(item), "Missing block item: " + item);
        }
        world.getChunk(0, -8);
        world.getChunk(-1287, 1234);
        helper.succeed();
    }
}
