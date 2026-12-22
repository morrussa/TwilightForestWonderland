package dev.twilightwonderland;

import com.mojang.authlib.GameProfile;
import dev.twilightwonderland.companion.CompanionVessel;
import dev.twilightwonderland.companion.SevenCursesWatch;
import dev.twilightwonderland.item.WonderlandItems;
import dev.twilightwonderland.messenger.*;
import dev.twilightwonderland.sen.PlayerSen;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@GameTestHolder(TwilightWonderland.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MessengerGameTests {
    private static TestPlayer player(GameTestHelper helper, int sen) {
        TestPlayer player = new TestPlayer(helper.getLevel());
        player.setPos(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 3, 1))));
        PlayerSen.set(player, sen);
        return player;
    }

    private static RabbitMessenger rabbit(TestPlayer player) {
        RabbitMessenger rabbit = MessengerEntities.RABBIT.get().create(player.serverLevel());
        rabbit.setPos(player.position().add(0, 0, 2));
        rabbit.bind(player);
        return rabbit;
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void senFormsOnlyAttackTheRecipient(GameTestHelper helper) {
        TestPlayer owner = player(helper, 100);
        TestPlayer other = player(helper, 0);
        RabbitMessenger rabbit = rabbit(owner);
        helper.assertTrue(!rabbit.maiden() && !rabbit.beginConversation(owner), "High SEN must see an uncooperative beast");
        helper.assertTrue(!rabbit.doHurtTarget(other), "A private messenger must never attack a bystander");
        helper.assertTrue(!rabbit.hurt(helper.getLevel().damageSources().playerAttack(other), 3), "Bystanders cannot harm another encounter");
        PlayerSen.set(owner, 0);
        helper.assertTrue(!rabbit.doHurtTarget(owner), "A SEN change must gate damage before the next AI tick");
        rabbit.advanceEncounter(owner);
        helper.assertTrue(rabbit.maiden() && rabbit.getTarget() == null, "Low SEN must immediately clear the target");
        helper.assertTrue(rabbit.beginConversation(owner), "Low SEN can begin dialogue");
        helper.assertTrue(!rabbit.beginConversation(other), "A bystander cannot take over dialogue");
        helper.assertTrue(!rabbit.broadcastToPlayer(other), "Private entities must not be tracked by bystanders");
        rabbit.discard();
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void dialogueGivesBookAndCharmOnce(GameTestHelper helper) {
        TestPlayer owner = player(helper, 0);
        RabbitMessenger rabbit = rabbit(owner);
        helper.assertTrue(rabbit.beginConversation(owner), "Dialogue should start");
        for (int i = 0; i < 350; i++) rabbit.advanceEncounter(owner);
        helper.assertTrue(rabbit.isRemoved(), "Finished messenger must leave");
        helper.assertTrue(owner.getInventory().countItem(Items.WRITTEN_BOOK) == 1, "One book must be delivered");
        helper.assertTrue(owner.getInventory().countItem(WonderlandItems.RABBIT_CHARM.get()) == 1, "Peaceful completion gives one charm");
        helper.assertTrue(MessengerEncounters.delivered(owner), "Completion must survive through the player's persistent data");
        helper.assertTrue(owner.packets.stream().anyMatch(p -> p instanceof ClientboundLevelParticlesPacket), "White smoke must be sent");
        rabbit.advanceEncounter(owner);
        rabbit.die(helper.getLevel().damageSources().playerAttack(owner));
        helper.assertTrue(owner.getInventory().countItem(Items.WRITTEN_BOOK) == 1, "Reentry cannot duplicate rewards");
        PlayerSen.set(owner, 100);
        var memory = owner.getPersistentData().getCompound(TwilightWonderland.MOD_ID).getCompound("rabbitMemory");
        helper.assertTrue("gift".equals(memory.getString("Meeting")) && !memory.contains("Weapon"),
                "A completed peaceful audience stays peaceful even at high SEN");
        ItemStack gift = owner.getInventory().items.stream().filter(stack -> stack.is(WonderlandItems.RABBIT_CHARM.get()))
                .findFirst().orElseThrow();
        helper.assertTrue(!CompanionVessel.record(owner).whiteRabbitSlain() && SevenCursesWatch.tryForceEquip(owner, gift),
                "Peaceful delivery still permits the contract");
        CompanionVessel.forgetRecord(owner);
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void killingEitherFormDropsOneBookAndNoCharm(GameTestHelper helper) {
        for (int sen : new int[]{0, 100}) {
            TestPlayer owner = player(helper, sen);
            RabbitMessenger rabbit = rabbit(owner);
            rabbit.setPos(rabbit.position().add(sen == 0 ? 0 : 5, 0, 0));
            var blade = new ItemStack(Items.IRON_SWORD);
            blade.setHoverName(net.minecraft.network.chat.Component.literal("March Hare"));
            owner.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, blade);
            var source = helper.getLevel().damageSources().playerAttack(owner);
            rabbit.hurt(source, 100);
            owner.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            rabbit.die(source);
            var memory = owner.getPersistentData().getCompound(TwilightWonderland.MOD_ID).getCompound("rabbitMemory");
            var weapon = memory.getCompound("Weapon");
            helper.assertTrue("slain".equals(memory.getString("Meeting"))
                            && "minecraft:iron_sword".equals(weapon.getString("Id"))
                            && "March Hare".equals(weapon.getString("Name")),
                    "Both forms remember the killing weapon, not the next held item");
            List<ItemEntity> drops = helper.getLevel().getEntitiesOfClass(ItemEntity.class, rabbit.getBoundingBox().inflate(1));
            helper.assertTrue(drops.stream().filter(e -> e.getItem().is(Items.WRITTEN_BOOK)).count() == 1,
                    "Each killed form must leave exactly one book");
            helper.assertTrue(drops.stream().noneMatch(e -> e.getItem().is(WonderlandItems.RABBIT_CHARM.get())),
                    "Killing does not complete the peaceful keepsake transformation");
            helper.assertTrue(MessengerEncounters.delivered(owner), "Death payout must be claimed once");
            helper.assertTrue(CompanionVessel.record(owner).whiteRabbitSlain()
                            && !owner.getPersistentData().getCompound(TwilightWonderland.MOD_ID).contains("rabbitParasiteLatchAt"),
                    "Both SEN forms end the route without scheduling a delayed binding");
            helper.assertTrue(!SevenCursesWatch.tryForceEquip(owner, WonderlandItems.RABBIT_CHARM.get().getDefaultInstance()),
                    "A spare charm cannot undo the kill");
            CompanionVessel.forgetRecord(owner);
            drops.forEach(ItemEntity::discard);
            rabbit.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void onlyTheRecipientsKillEndsTheRoute(GameTestHelper helper) {
        TestPlayer owner = player(helper, 100);
        RabbitMessenger rabbit = rabbit(owner);
        rabbit.hurt(helper.getLevel().damageSources().generic(), 100);
        helper.assertTrue(!MessengerEncounters.delivered(owner) && !CompanionVessel.record(owner).whiteRabbitSlain(),
                "Environmental death must leave the personal encounter open");
        rabbit.discard();
        CompanionVessel.forgetRecord(owner);
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void interruptionAndReloadCannotPayOut(GameTestHelper helper) {
        TestPlayer owner = player(helper, 0);
        RabbitMessenger rabbit = rabbit(owner);
        rabbit.beginConversation(owner);
        for (int i = 0; i < 150; i++) rabbit.advanceEncounter(owner);
        PlayerSen.set(owner, 100);
        rabbit.advanceEncounter(owner);
        helper.assertTrue(!rabbit.talking() && !rabbit.maiden(), "Rising SEN must interrupt the peaceful encounter");
        CompoundTag saved = new CompoundTag();
        rabbit.addAdditionalSaveData(saved);
        RabbitMessenger restored = MessengerEntities.RABBIT.get().create(helper.getLevel());
        restored.setPos(rabbit.position());
        restored.readAdditionalSaveData(saved);
        helper.assertTrue(!restored.shouldBeSaved(), "Transient entities must not accumulate in saves");
        for (int i = 0; i < 40; i++) restored.advanceEncounter(owner);
        helper.assertTrue(restored.isRemoved() && !MessengerEncounters.delivered(owner), "Restored transient state expires without a reward");
        for (int i = 0; i < 40; i++) rabbit.advanceEncounter(null);
        helper.assertTrue(rabbit.isRemoved() && owner.getInventory().countItem(Items.WRITTEN_BOOK) == 0, "Lost recipients cannot collect a delayed payout");
        helper.assertTrue(!owner.getPersistentData().getCompound(TwilightWonderland.MOD_ID)
                .getCompound("rabbitMemory").contains("Meeting"), "Interrupted dialogue cannot decide a relationship");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void fullInventoryFallsBackToOwnedDrops(GameTestHelper helper) {
        TestPlayer owner = player(helper, 0);
        for (int i = 0; i < 36; i++) owner.getInventory().setItem(i, new ItemStack(Items.COBBLESTONE, 64));
        RabbitMessenger rabbit = rabbit(owner);
        rabbit.beginConversation(owner);
        for (int i = 0; i < 310; i++) rabbit.advanceEncounter(owner);
        var drops = helper.getLevel().getEntitiesOfClass(ItemEntity.class, rabbit.getBoundingBox().inflate(2));
        helper.assertTrue(drops.stream().filter(e -> e.getItem().is(Items.WRITTEN_BOOK)).count() == 1, "Full inventory keeps the book recoverable");
        helper.assertTrue(drops.stream().filter(e -> e.getItem().is(WonderlandItems.RABBIT_CHARM.get())).count() == 1, "Full inventory keeps the charm recoverable");
        helper.assertTrue(drops.stream().allMatch(e -> {
            CompoundTag tag = new CompoundTag();
            e.addAdditionalSaveData(tag);
            return tag.hasUUID("Owner") && owner.getUUID().equals(tag.getUUID("Owner"));
        }), "Fallback items must belong to the recipient");
        drops.forEach(ItemEntity::discard);
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void letterPagesAndCharmRegistration(GameTestHelper helper) {
        ItemStack book = MessengerBook.create();
        helper.assertTrue(book.is(Items.WRITTEN_BOOK) && book.getTag().getBoolean(MessengerBook.MARKER), "Letter must be a real readable written book");
        helper.assertTrue(book.getTag().getList("pages", 8).size() == 4 && book.getTag().getBoolean("resolved"),
                "Four translated riddle pages must stay client-resolvable");
        helper.assertTrue(WonderlandItems.RABBIT_CHARM.get().getDefaultInstance().is(
                        net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ITEM,
                                new net.minecraft.resources.ResourceLocation("curios", "charm"))),
                "The supplied keepsake must be tagged for the optional charm slot");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void loadedTerrainSpawnIsUniqueAndLogoutCleansItUp(GameTestHelper helper) {
        ServerLevel forest = helper.getLevel().getServer().getLevel(WonderlandLevels.KEY);
        BlockPos origin = new BlockPos(32, 200, 32);
        for (BlockPos pos : BlockPos.betweenClosed(origin.offset(-12, -1, -12), origin.offset(12, 3, 12)))
            forest.setBlock(pos, pos.getY() == 199 ? Blocks.STONE.defaultBlockState() : Blocks.AIR.defaultBlockState(), 3);
        TestPlayer owner = new TestPlayer(forest);
        owner.setPos(Vec3.atBottomCenterOf(origin));
        PlayerSen.set(owner, 0);
        int loaded = forest.getChunkSource().getLoadedChunksCount();
        RabbitMessenger rabbit = MessengerEncounters.spawn(owner, false);
        helper.assertTrue(rabbit != null && rabbit.maiden(), "An actual loaded clearing must accept a low-SEN messenger");
        helper.assertTrue(forest.getChunkSource().getLoadedChunksCount() == loaded, "Preparing the messenger must not load more terrain");
        helper.assertTrue(MessengerEncounters.spawn(owner, false) == null, "Only one active messenger can belong to a player");
        MessengerEncounters.logout(new net.minecraftforge.event.entity.player.PlayerEvent.PlayerLoggedOutEvent(owner));
        helper.assertTrue(rabbit.isRemoved() && !MessengerEncounters.delivered(owner), "Logout must remove the encounter without claiming a reward");
        for (BlockPos pos : BlockPos.betweenClosed(origin.offset(-12, -1, -12), origin.offset(12, 3, 12)))
            forest.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
        helper.succeed();
    }

    private static final class TestPlayer extends FakePlayer {
        private final List<Packet<?>> packets = new ArrayList<>();
        private TestPlayer(ServerLevel level) {
            super(level, new GameProfile(UUID.randomUUID(), "RabbitFixture"));
            connection = new ServerGamePacketListenerImpl(level.getServer(), new Connection(PacketFlow.SERVERBOUND), this) {
                @Override public void send(Packet<?> packet) { packets.add(packet); }
            };
        }
    }
}
