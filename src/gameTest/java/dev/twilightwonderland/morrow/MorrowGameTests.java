package dev.twilightwonderland.morrow;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.decor.WonderlandDecorContent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.resources.ResourceKey;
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

    @GameTest(template = "empty", batch = "morrow_frontier", timeoutTicks = 1200)
    public static void roadsAndNaturalOffice(GameTestHelper helper) {
        var world = helper.getLevel().getServer().getLevel(Morrow.KEY);
        var generator = world.getChunkSource().getGenerator();
        var random = world.getChunkSource().randomState();
        helper.assertTrue(generator.getBiomeSource().possibleBiomes().size() == 5, "Missing Morrow regions");
        helper.assertTrue(world.getBlockState(new BlockPos(0, 159, -240)).is(TFBlocks.BLUE_CASTLE_RUNE_BRICK.get()),
                "Blue bridge feature missing");
        helper.assertTrue(world.getBlockState(new BlockPos(-240, 159, 0)).is(TFBlocks.YELLOW_CASTLE_RUNE_BRICK.get()),
                "Yellow bridge feature missing");
        helper.assertTrue(world.getBlockState(new BlockPos(-64, 159, 1)).is(Blocks.SMOOTH_QUARTZ), "Worn path lost");
        helper.assertTrue(world.getBlockState(new BlockPos(0, 186, -321)).is(MorrowBlocks.BRASS.get()), "No signal bell");
        for (var at : new BlockPos[]{new BlockPos(344, 160, 0), new BlockPos(0, 160, 344), new BlockPos(-271, 156, 1)}) {
            var ground = MorrowFrontier.ground(MorrowGenerator.seed(random), at.getX(), at.getZ());
            int top = generator.getBaseHeight(at.getX(), at.getZ(), Heightmap.Types.WORLD_SURFACE_WG, world, random);
            var base = generator.getBaseColumn(at.getX(), at.getZ(), world, random);
            helper.assertTrue(top == ground.column().top() && base.getBlock(top).isAir() && !base.getBlock(top - 1).isAir(),
                    "Height/column disagreement at " + at);
            var sampled = world.getNoiseBiome(at.getX() >> 2, 40, at.getZ() >> 2);
            helper.assertTrue(sampled.is(Morrow.ID.withSuffix(switch (ground.region()) {
                case CHALK -> "_chalk_quarter";
                case ASHWOOD -> "_ashwood";
                case VIADUCT -> "_viaducts";
                default -> "_unexpected";
            })), "Unexpected biome at " + at);
        }
        var key = ResourceKey.create(Registries.STRUCTURE, LostTimeOffice.ID);
        var holder = world.registryAccess().registryOrThrow(Registries.STRUCTURE).getHolderOrThrow(key);
        var result = generator.findNearestMapStructure(world, HolderSet.direct(holder), MorrowTravel.SPAWN, 12, false);
        helper.assertTrue(result != null, "Natural office not found");
        var pos = new ChunkPos(result.getFirst());
        var start = world.getChunk(pos.x, pos.z).getStartForStructure(holder.value());
        helper.assertTrue(start != null && start.isValid(), "Office not saved");
        var ctx = StructurePieceSerializationContext.fromLevel(world);
        var loaded = StructureStart.loadStaticStart(ctx, start.createTag(ctx, pos), world.getSeed());
        helper.assertTrue(loaded != null && loaded.isValid(), "Office piece did not survive reload");
        var centre = new BlockPos(pos.getMiddleBlockX(), 160, pos.getMiddleBlockZ());
        helper.assertTrue(world.getBlockState(centre.offset(0, 1, -2)).is(Blocks.LANTERN), "Empty office");
        helper.assertTrue(world.getBlockState(centre.offset(15, 3, -2)).is(Blocks.TRIPWIRE_HOOK), "Missing hook");
        helper.assertTrue(world.getBlockState(centre.offset(0, 13, 1)).is(MorrowBlocks.GLASS.get()), "Missing skylight");
        helper.assertTrue(world.getBlockState(centre.offset(0, 20, 0)).isAir(), "Office still has a tower");
        for (int side : new int[]{-1, 1}) {
            helper.assertTrue(world.getBlockState(centre.offset(0, 9, side * 7)).is(MorrowBlocks.LAMP.get()),
                    "Missing punctuation on a time board");
            helper.assertTrue(world.getBlockState(centre.offset(0, 1, side * 7)).isAir(), "Entrance obstructed");
            helper.assertTrue(world.getBlockState(centre.offset(side * 8, 1, 0)).isAir(), "Annex inaccessible");
        }
        helper.assertTrue(world.getBlockState(centre.offset(-9, 11, 7)).is(MorrowBlocks.INKSTONE.get())
                && world.getBlockState(centre.offset(9, 11, -7)).is(Blocks.OCHRE_FROGLIGHT),
                "The two sides of midnight should differ");
        int crests = 0;
        for (int x = -7; x <= 7; x += 2) for (int y : new int[]{9, 11}) {
            helper.assertTrue(world.getBlockState(centre.offset(x, y, -6)).is(Blocks.CHISELED_BOOKSHELF),
                    "Missing pigeonhole in the waiting hall");
            if (world.getBlockState(centre.offset(x, y - 1, -6)).is(MorrowBlocks.BROKEN_CREST.get())) crests++;
        }
        helper.assertTrue(crests == 1, "Expected a single broken crest under the pigeonholes");
        helper.succeed();
    }
}
