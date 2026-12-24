package dev.twilightwonderland.worldgen;

import com.mojang.authlib.GameProfile;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.WonderlandLevels;
import dev.twilightwonderland.decor.TeaChairBlock;
import dev.twilightwonderland.decor.TeaSeat;
import dev.twilightwonderland.decor.TeaSetting;
import dev.twilightwonderland.decor.WonderlandDecorContent;
import dev.twilightwonderland.sen.PlayerSen;
import dev.twilightwonderland.town.Capfolk;
import dev.twilightwonderland.town.TownAddress;
import dev.twilightwonderland.town.TownResidents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(TwilightWonderland.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MushroomTowerGameTests {
    @GameTest(template = "empty", timeoutTicks = 3500)
    public static void sixOClockHasRealHomesAndAnEmptySeat(GameTestHelper helper) {
        var level = helper.getLevel().getServer().getLevel(WonderlandLevels.KEY);
        var generator = WonderlandChunkGenerator.in(level);
        var tower = level.registryAccess().registryOrThrow(Registries.STRUCTURE)
                .getHolderOrThrow(ResourceKey.create(Registries.STRUCTURE, MushroomTower.ID));
        var located = generator.findNearestMapStructure(level, HolderSet.direct(tower), BlockPos.ZERO, 40, false);
        helper.assertTrue(located != null, "No mushroom tower near the Wonderland origin");
        var cp = new ChunkPos(located.getFirst());
        var start = level.getChunkSource().getChunk(cp.x, cp.z, ChunkStatus.STRUCTURE_STARTS, true)
                .getStartForStructure(tower.value());
        helper.assertTrue(start != null && start.isValid(), "Locate must refer to a real start");
        var ctx = StructurePieceSerializationContext.fromLevel(level);
        var tag = start.createTag(ctx, cp);
        var copy = StructureStart.loadStaticStart(ctx, tag, level.getSeed());
        helper.assertTrue(copy != null && copy.isValid() && copy.getBoundingBox().equals(start.getBoundingBox()),
                "Town bounds must survive a save/load");
        BlockPos base = cp.getMiddleBlockPosition(start.getBoundingBox().minY() + 12);
        for (int i = 0; i < 5; i++) for (int j = 0; j < 5; j++) {
            if (i % 4 == 0 && j % 4 == 0) continue;
            var id = MushroomTower.ID.withSuffix("/town_" + i + "_" + j);
            var piece = level.getStructureManager().get(id).orElseThrow();
            var origin = base.offset(16 * i - 40, 0, 16 * j - 40);
            level.getChunkAt(origin);
            var settings = new net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings();
            // Compare an actual roofing block on every side of the chunk seams with the authored template.
            for (var block : piece.filterBlocks(origin, settings, Blocks.RED_CONCRETE)) {
                helper.assertTrue(level.getBlockState(block.pos()).is(Blocks.RED_CONCRETE), "Broken roof at " + block.pos());
            }
        }
        helper.assertTrue(level.getBlockEntity(base.offset(6, 49, 7)) instanceof SignBlockEntity sign && sign.isWaxed(),
                "Missing tea arch plaque");
        helper.assertTrue(level.getBlockState(base.offset(0, 68, 17)).is(Blocks.OCHRE_FROGLIGHT), "Missing dial");
        helper.assertTrue(level.getBlockState(base.offset(0, 47, 20)).is(Blocks.CAKE), "Missing cake");
        var guestChair = level.getBlockState(base.offset(-2, 46, 23));
        helper.assertTrue(guestChair.is(WonderlandDecorContent.TEA_CHAIR.get())
                && guestChair.getValue(TeaChairBlock.GUEST), "The eighth chair is reserved");
        helper.assertTrue(level.isEmptyBlock(base.offset(0, 47, 23)), "Guest view across the table is blocked");
        for (var job : TownAddress.values()) {
            var seat = level.getBlockState(base.offset(job.chair()));
            helper.assertTrue(seat.is(WonderlandDecorContent.TEA_CHAIR.get())
                    && !seat.getValue(TeaChairBlock.GUEST), "Missing seat: " + job);
        }
        helper.assertTrue(level.getBlockState(base.offset(0, 119, 0)).is(Blocks.LIGHTNING_ROD), "Missing rooftop");
        var ticket = TicketType.<ChunkPos>create("town_test", java.util.Comparator.comparingLong(ChunkPos::toLong), 3500);
        level.getChunkSource().addRegionTicket(ticket, cp, 4, cp);
        var area = AABB.of(start.getBoundingBox());
        var arrival = new ChunkPos(base.south(17));
        var commuters = new java.util.ArrayList<Capfolk>();
        var guests = new java.util.ArrayList<Capfolk>();
        level.setWeatherParameters(4000, 0, false, false);
        helper.startSequence().thenWaitUntil(() -> {
            for (var shop : TownAddress.values()) {
                var at = new ChunkPos(base.offset(shop.shop()));
                helper.assertTrue(level.areEntitiesLoaded(at.toLong()), "Waiting for " + shop);
            }
        }).thenExecute(() -> {
            TownResidents.visit(level, arrival);
            TownResidents.visit(level, cp);
            var locals = level.getEntitiesOfClass(Capfolk.class, area);
            helper.assertTrue(locals.size() == 7, "Expected exactly seven residents, got " + locals.size());
            for (var job : TownAddress.values()) {
                var npc = locals.stream().filter(c -> c.address() == job).findFirst().orElseThrow();
                helper.assertTrue(npc.blockPosition().equals(base.offset(job.shop())), "Wrong home " + job);
                helper.assertTrue(npc.getOffers().size() == 4, "Missing trade " + job);
                for (var offer : npc.getOffers()) {
                    var stack = offer.getResult();
                    helper.assertTrue(!stack.isEmpty() && stack.getCount() <= stack.getMaxStackSize(), "Bad stack: " + job);
                }
                if (job == TownAddress.BAKER) checkMarket(helper, level, npc);
                npc.getOffers().get(2).increaseUses();
                var saved = npc.saveWithoutId(new net.minecraft.nbt.CompoundTag());
                var loaded = TownResidents.CAPFOLK.get().create(level);
                loaded.load(saved);
                helper.assertTrue(loaded.address() == job && loaded.getOffers().get(2).getUses() == 1,
                        "Role and stock must survive save/load: " + job);
                // Ask the real ground navigator about every leg, both up and down the stairs.
                for (var stop : new BlockPos[]{job.destination(TownAddress.Activity.TEA), job.shop(),
                        job.destination(TownAddress.Activity.VISIT), job.shop()}) {
                    for (int leg = 0; leg < 12 && !loaded.blockPosition().equals(base.offset(stop)); leg++) {
                        var next = TownAddress.waypoint(base, loaded.position(), stop);
                        loaded.setOnGround(true);
                        var path = loaded.getNavigation().createPath(next, 0);
                        helper.assertTrue(path != null && path.canReach(), job + " cannot walk from "
                                + loaded.blockPosition().subtract(base) + " to " + next.subtract(base));
                        loaded.moveTo(Vec3.atBottomCenterOf(next));
                    }
                    helper.assertTrue(loaded.blockPosition().equals(base.offset(stop)), "Route loop: " + job + " " + stop);
                }
            }
            var enrolled = start.createTag(ctx, cp);
            var after = StructureStart.loadStaticStart(ctx, enrolled, level.getSeed());
            var center = level.getChunk(cp.x, cp.z);
            center.setStartForStructure(tower.value(), after);
            for (var resident : locals) {
                var job = resident.address();
                if (job.activity(level.getGameTime() + 800, false) == TownAddress.Activity.TEA) guests.add(resident);
                if (job.activity(level.getGameTime(), false) != TownAddress.Activity.WORK
                        || job.activity(level.getGameTime() + 700, false) != TownAddress.Activity.WORK) continue;
                var from = base.offset(job.destination(TownAddress.Activity.TEA));
                resident.moveTo(Vec3.atBottomCenterOf(from));
                commuters.add(resident);
                var stock = resident.saveWithoutId(new net.minecraft.nbt.CompoundTag());
                stock.putLong("RestockAt", level.getGameTime() + 2);
                resident.readAdditionalSaveData(stock);
            }
            helper.assertTrue(!commuters.isEmpty(), "Missing work shift");
            helper.assertTrue(!guests.isEmpty(), "Missing tea shift");
            locals.stream().filter(npc -> !commuters.contains(npc) && !guests.contains(npc))
                    .findFirst().orElseThrow().discard();
            TownResidents.visit(level, cp);
            helper.assertTrue(level.getEntitiesOfClass(Capfolk.class, area).size() == 6, "A lost resident respawned");
        }).thenWaitUntil(() -> {
            level.resetEmptyTime();
            for (var npc : commuters) {
                helper.assertTrue(base.offset(npc.address().shop()).closerToCenterThan(npc.position(), 1.8),
                        npc.address() + " stuck at " + npc.blockPosition().subtract(base));
                helper.assertTrue(npc.getOffers().get(2).getUses() == 0, "No restock at counter");
            }
            for (var npc : guests) {
                helper.assertTrue(npc.getVehicle() instanceof TeaSeat seat
                                && seat.blockPosition().equals(base.offset(npc.address().chair())) && npc.atTea(),
                        npc.address() + " did not sit at their place from " + npc.blockPosition().subtract(base));
            }
        }).thenExecute(() -> {
            helper.assertTrue(level.getEntitiesOfClass(TeaSeat.class, area).size() == guests.size(), "Unexpected occupied chair");
        }).thenWaitUntil(() -> {
            level.resetEmptyTime();
            for (var npc : guests) {
                var chair = base.offset(npc.address().chair());
                helper.assertTrue(npc.address().activity(level.getGameTime(), false) == TownAddress.Activity.WORK
                        && level.getEntitiesOfClass(TeaSeat.class, new AABB(chair)).isEmpty(), "Waiting for " + npc.address() + " to leave");
                helper.assertTrue(!npc.isPassenger() && npc.working() && base.offset(npc.address().shop())
                                .closerToCenterThan(npc.position(), 1.8),
                        npc.address() + " did not return to work from " + npc.blockPosition().subtract(base));
            }
        }).thenExecute(() -> {
            level.getChunkSource().removeRegionTicket(ticket, cp, 4, cp);
        }).thenSucceed();
    }

    @GameTest(template = "empty", batch = "tea_service")
    public static void teaServiceKeepsItsContentsAndReleasesRiders(GameTestHelper helper) {
        var level = helper.getLevel();
        var player = new Guest(level);
        var other = new Guest(level);
        var chair = helper.absolutePos(new BlockPos(2, 2, 2));
        var pot = chair.north().above();
        var cup = pot.east();
        var stand = pot.west();
        for (var at : java.util.List.of(pot, cup, stand)) {
            level.setBlockAndUpdate(at.below(), WonderlandDecorContent.TEA_TABLE.get().defaultBlockState());
        }
        level.setBlockAndUpdate(chair, WonderlandDecorContent.TEA_CHAIR.get().defaultBlockState());
        level.setBlockAndUpdate(pot, WonderlandDecorContent.TEAPOT.get().defaultBlockState());
        level.setBlockAndUpdate(cup, WonderlandDecorContent.CHIPPED_CUP.get().defaultBlockState());
        level.setBlockAndUpdate(stand, WonderlandDecorContent.CAKE_STAND.get().defaultBlockState());
        var kettle = (TeaSetting) level.getBlockEntity(pot);
        var porcelain = (TeaSetting) level.getBlockEntity(cup);
        var tray = (TeaSetting) level.getBlockEntity(stand);
        player.moveTo(Vec3.atBottomCenterOf(chair.south()));
        other.moveTo(player.position());
        var named = new ItemStack(WonderlandDecorContent.CHIPPED_CUP.get()).setHoverName(Component.literal("Sunday"));
        level.getBlockState(cup).getBlock().setPlacedBy(level, cup, level.getBlockState(cup), player, named);
        player.setItemInHand(InteractionHand.MAIN_HAND, PotionUtils.setPotion(new ItemStack(Items.POTION), Potions.WATER));
        use(player, pot);
        helper.assertTrue(kettle.servings() == 4 && player.getMainHandItem().is(Items.GLASS_BOTTLE), "Water bottle refill");
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        use(player, pot);
        use(player, pot);
        helper.assertTrue(kettle.servings() == 3 && porcelain.servings() == 1, "A full cup must not waste tea");
        use(player, cup);
        helper.assertTrue(porcelain.servings() == 0 && !porcelain.getUpdateTag().isEmpty(), "Empty cup must sync");
        use(player, cup);
        helper.assertTrue(level.isEmptyBlock(cup) && player.getInventory().contains(named), "Lost named cup");
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.COOKIE, 4));
        for (int i = 0; i < 4; i++) use(player, stand);
        helper.assertTrue(player.getMainHandItem().getCount() == 1 && tray.tier(2).is(Items.COOKIE), "Overfilled tray");
        var copy = new TeaSetting(stand, level.getBlockState(stand));
        copy.load(tray.saveWithoutMetadata());
        helper.assertTrue(copy.tier(2).is(Items.COOKIE), "Lost snack on reload");
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        use(player, stand);
        helper.assertTrue(tray.tier(2).isEmpty() && tray.tier(1).is(Items.COOKIE)
                && player.getInventory().countItem(Items.COOKIE) == 1, "Take a single top tier");
        level.removeBlock(stand, false);
        int dropped = level.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new AABB(stand).inflate(1))
                .stream().filter(e -> e.getItem().is(Items.COOKIE)).mapToInt(e -> e.getItem().getCount()).sum();
        helper.assertTrue(dropped == 2, "Expected only two remaining cookies, got " + dropped);
        use(player, chair);
        helper.assertTrue(player.getVehicle() instanceof TeaSeat && !TeaSeat.sit(other, chair), "Shared chair");
        level.removeBlock(chair, false);
        helper.assertTrue(!player.isPassenger() && level.getEntitiesOfClass(TeaSeat.class, new AABB(chair)).isEmpty(),
                "Broken chair left a rider");
        helper.succeed();
    }

    private static void use(ServerPlayer player, BlockPos at) {
        var level = player.serverLevel();
        level.getBlockState(at).use(level, player, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(at), Direction.UP, at, false));
    }

    private static void checkMarket(GameTestHelper helper, ServerLevel level, Capfolk baker) {
        var first = new Guest(level);
        var second = new Guest(level);
        first.moveTo(baker.position());
        second.moveTo(baker.position());
        first.setShiftKeyDown(true);
        baker.mobInteract(first, InteractionHand.MAIN_HAND);
        helper.assertTrue(!baker.isTrading() && first.line.endsWith(".baker.hello"), "Missing greeting");
        PlayerSen.set(first, 0);
        baker.mobInteract(first, InteractionHand.MAIN_HAND);
        helper.assertTrue(first.line.endsWith(".baker.low") && second.line.isEmpty(), "SEN lines must be private");
        first.setShiftKeyDown(false);
        baker.mobInteract(first, InteractionHand.MAIN_HAND);
        baker.mobInteract(second, InteractionHand.MAIN_HAND);
        helper.assertTrue(first.containerMenu instanceof MerchantMenu && baker.getTradingPlayer() == first
                && second.containerMenu == second.inventoryMenu, "Another visitor took over a trade");
        var menu = (MerchantMenu) first.containerMenu;
        menu.setSelectionHint(1);
        menu.getSlot(0).set(new ItemStack(Items.EMERALD));
        menu.quickMoveStack(first, 2);
        helper.assertTrue(first.getInventory().countItem(Items.BREAD) == 5 && menu.getSlot(0).getItem().isEmpty()
                && baker.getOffers().get(1).getUses() == 1, "Exchange did not debit one emerald for five loaves");
        first.closeContainer();
        helper.assertTrue(!baker.isTrading(), "Baker did not resume work");
    }

    private static final class Guest extends ServerPlayer {
        String line = "";
        Guest(ServerLevel level) {
            super(level.getServer(), level, new GameProfile(java.util.UUID.randomUUID(), "Guest"));
            connection = new ServerGamePacketListenerImpl(server, new Connection(PacketFlow.SERVERBOUND), this) {
                @Override public void send(Packet<?> packet, PacketSendListener listener) {}
            };
        }
        @Override public void displayClientMessage(Component message, boolean overlay) {
            if (message.getContents() instanceof TranslatableContents text) line = text.getKey();
        }
    }
}
