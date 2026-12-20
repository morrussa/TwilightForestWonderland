package dev.twilightwonderland.dealer;

import com.mojang.authlib.GameProfile;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.WonderlandLevels;
import dev.twilightwonderland.dealer.Roulette.Action;
import dev.twilightwonderland.dealer.Roulette.Scene;
import dev.twilightwonderland.item.WonderlandItems;
import dev.twilightwonderland.messenger.MessengerEntities;
import dev.twilightwonderland.sen.PlayerSen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CandleBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.ForgeHooks;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

@GameTestHolder(TwilightWonderland.MOD_ID)
@PrefixGameTestTemplate(false)
public final class DealerGameTests {
    private static ServerPlayer guest(ServerLevel level, BlockPos table) {
        var p = new ServerPlayer(level.getServer(), level, new GameProfile(UUID.randomUUID(), "Guest"));
        p.connection = new ServerGamePacketListenerImpl(level.getServer(), new Connection(PacketFlow.SERVERBOUND), p) {
            @Override public void send(Packet<?> packet, PacketSendListener listener) {}
        };
        p.moveTo(Vec3.atBottomCenterOf(table.north(2)));
        p.setYRot(0);
        return p;
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void contract(GameTestHelper helper) {
        ServerLevel level = helper.getLevel().getServer().getLevel(WonderlandLevels.KEY);
        BlockPos table = new BlockPos(37, 204, 37);
        level.getChunkAt(table);
        ServerPlayer owner = guest(level, table), outsider = guest(level, table);
        level.addNewPlayer(owner);
        try {
            for (BlockPos p : BlockPos.betweenClosed(table.offset(-1,-1,-1), table.offset(1,2,1)))
                level.setBlock(p, (p.getY() < table.getY() ? Blocks.STONE : Blocks.AIR).defaultBlockState(), 3);
            level.setBlock(table, Blocks.CARTOGRAPHY_TABLE.defaultBlockState(), 3);
            ItemStack stack = new ItemStack(WonderlandItems.INVITATION.get(), 12);
            owner.setItemInHand(InteractionHand.MAIN_HAND, stack);
            var context = new UseOnContext(owner, InteractionHand.MAIN_HAND,
                    new BlockHitResult(Vec3.atCenterOf(table), Direction.UP, table, false));
            var item = (InvitationItem)stack.getItem();
            item.onItemUseFirst(stack, context);
            helper.assertTrue(stack.getCount() == 12, "Incomplete ritual consumed the invitation");
            for (int attempt = 0; attempt < 7; attempt++) {
                // AWAKEN extinguishes the previous ritual's candles.
                for (int i = 0; i < 6; i++)
                    level.setBlock(InvitationItem.candle(table, Direction.SOUTH, i),
                            Blocks.CANDLE.defaultBlockState().setValue(CandleBlock.LIT, true), 3);
                boolean raised = attempt == 5;
                if (raised) owner.giveExperienceLevels(2);
                int startingLevel = owner.experienceLevel;
                int startingXP = owner.totalExperience;
                int guns = owner.getInventory().countItem(WonderlandItems.REVOLVER.get());
                PlayerSen.set(owner, 100);
                int before = stack.getCount();
                var first = item.onItemUseFirst(stack, context);
                var repeat = item.onItemUseFirst(stack, context);
                helper.assertTrue(before - stack.getCount() == 1, "Attempt " + attempt + ", results " + first
                        + "/" + repeat + ", stack " + before + " -> " + stack.getCount()
                        + ", facing " + owner.getDirection() + ", creative " + owner.isCreative());
                var dealer = level.getEntitiesOfClass(Dealer.class, new AABB(table).inflate(2)).get(0);
                // Always targeting the house loses 0:2 with seed 3, wins 2:0 with 1 and 2:1 with 0.
                dealer.shuffle.setSeed(attempt == 3 ? 3 : raised ? 0 : 1);
                advance(dealer);
                int token = dealer.snapshot(owner).revision();
                dealer.choose(outsider, token, Action.DEAL);
                helper.assertTrue(dealer.scene() == Scene.TERMS, "A bystander signed the contract");
                if (attempt == 6) {
                    dealer.choose(owner, token, Action.LEAVE);
                    advance(dealer);
                    helper.assertTrue(dealer.isRemoved() && debt(owner) == 0, "Declining created a debt");
                    break;
                }
                dealer.choose(owner, token, raised ? Action.RAISE : Action.DEAL);
                helper.assertTrue(owner.experienceLevel == startingLevel - (raised ? 2 : 0), "Incorrect stake");
                helper.assertTrue(dealer.scene() == Scene.LOAD && !dealer.snapshot(owner).score().getString().isBlank(),
                        "No public count at load");
                advance(dealer);
                dealer.choose(owner, token, Action.OTHER);
                helper.assertTrue(dealer.scene() == Scene.TURN, "Stale input accepted");
                if (attempt == 0) {
                    var turn = dealer.snapshot(owner);
                    helper.assertTrue(!turn.known() && !turn.live(), "Unrevealed chamber leaked");
                    helper.assertTrue(Dealer.seated(owner) && !Dealer.seated(outsider), "Incorrect seated player");
                    dealer.choose(owner, turn.revision(), Action.PEEK);
                    dealer.choose(owner, turn.revision(), Action.PEEK);
                    helper.assertTrue(dealer.scene() == Scene.INSPECT, "Missing inspection");
                    dealer.choose(owner, dealer.snapshot(owner).revision(), Action.OTHER);
                    helper.assertTrue(dealer.scene() == Scene.INSPECT, "Shot during inspection");
                    advance(dealer);
                    helper.assertTrue(PlayerSen.get(owner) == 90 && !dealer.snapshot(owner).allows(Action.PEEK),
                            "Peek was charged twice or left enabled");
                    var watch = WonderlandItems.RABBIT_POCKET_WATCH.get();
                    owner.addItem(new ItemStack(watch));
                    dealer.choose(owner, dealer.snapshot(owner).revision(), Action.PRAY);
                    advance(dealer);
                    var afterPrayer = dealer.snapshot(owner);
                    helper.assertTrue(PlayerSen.get(owner) == 98 && !afterPrayer.allows(Action.PRAY)
                            && afterPrayer.allows(Action.REWIND), "Prayer or watch eligibility incorrect");
                    dealer.choose(owner, afterPrayer.revision(), Action.REWIND);
                    helper.assertTrue(dealer.scene() == Scene.REVERSE, "Missing rewind");
                    advance(dealer);
                    var afterWatch = dealer.snapshot(owner);
                    helper.assertTrue(owner.getCooldowns().isOnCooldown(watch) && !afterWatch.allows(Action.REWIND)
                            && !afterWatch.allows(Action.PEEK), "Rewind must reveal and consume cooldown");
                    dealer.choose(owner, afterWatch.revision(), Action.SWITCH);
                    helper.assertTrue(dealer.scene() == Scene.EXCHANGE, "Missing exchange");
                    advance(dealer);
                    var afterSwitch = dealer.snapshot(owner);
                    helper.assertTrue(afterWatch.known() && afterSwitch.known() && afterWatch.live() != afterSwitch.live(),
                            "Revealed round lost on return to the table");
                    helper.assertTrue(!afterSwitch.allows(Action.SWITCH) && !afterSwitch.speech().equals(afterWatch.speech()),
                            "First switch must reverse the revealed round exactly once");
                    dealer.choose(owner, dealer.snapshot(owner).revision(), Action.LEAVE);
                    helper.assertTrue(debt(owner) == 180, "Leaving must create a timed debt");
                } else if (attempt == 1) {
                    dealer.hurt(owner.damageSources().playerAttack(owner), 1);
                    helper.assertTrue(dealer.scene() == Scene.AWAKEN && debt(owner) < 0,
                            "Attack must provoke the Dealer awakening cinematic and mark broken debt");
                    advance(dealer);
                    var bosses = level.getEntitiesOfClass(DealerBoss.class, new AABB(table).inflate(4));
                    helper.assertTrue(dealer.isRemoved() && !bosses.isEmpty(),
                            "Finishing AWAKEN must discard the seated Dealer and spawn DealerBoss");
                    helper.assertTrue(!owner.isInvulnerable() && ForgeHooks.onPlayerAttack(owner, level.damageSources().generic(), 1),
                            "The boss fight must not inherit cinematic protection");
                    bosses.forEach(Entity::discard);
                } else if (attempt == 2) {
                    dealer.discard();
                    owner.tickCount = 20;
                    Dealer.tickDebt(owner);
                    helper.assertTrue(debt(owner) > 0, "Unloaded chair must not erase debt");
                } else {
                    helper.assertTrue(debt(owner) == 0, "A new invitation must clear debt");
                    for (int i = 0; i < 100 && dealer.scene() == Scene.TURN; i++) {
                        var turn = dealer.snapshot(owner);
                        dealer.choose(owner, turn.revision(), Action.OTHER);
                        dealer.choose(owner, turn.revision(), Action.OTHER);
                        advance(dealer);
                    }
                    boolean won = attempt != 3;
                    helper.assertTrue(dealer.scene() == (won ? Scene.WIN : Scene.LOSS), "Wrong terminal page");
                    dealer.choose(owner, dealer.snapshot(owner).revision(), Action.DEAL);
                    helper.assertTrue(owner.getInventory().countItem(WonderlandItems.REVOLVER.get()) == guns + (won ? 1 : 0)
                            && owner.totalExperience == startingXP + (raised ? 240 : won ? 100 : 0)
                            && PlayerSen.get(owner) == (won ? 100 : 85), "Settlement mismatch");
                    var award = owner.server.getAdvancements().getAdvancement(net.minecraft.resources.ResourceLocation
                            .fromNamespaceAndPath(TwilightWonderland.MOD_ID, "lost_and_found"));
                    helper.assertTrue(award != null && owner.getAdvancements().getOrStartProgress(award).isDone() == won,
                            "Incorrect advancement");
                    dealer.choose(owner, dealer.snapshot(owner).revision(), Action.LEAVE);
                }
                advance(dealer);
                helper.assertTrue(dealer.isRemoved(), "Chair did not leave");
            }
            helper.succeed();
        } finally {
            level.removePlayerImmediately(owner, Entity.RemovalReason.DISCARDED);
        }
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void awakenProtectionDoesNotSurviveLogout(GameTestHelper helper) {
        var level = helper.getLevel();
        var server = level.getServer();
        BlockPos table = helper.absolutePos(new BlockPos(4, 3, 4));
        var owner = guest(level, table);
        var outsider = guest(level, table);
        var dealer = new Dealer(MessengerEntities.DEALER.get(), level);
        level.addNewPlayer(owner);
        try {
            dealer.seat(owner, table, Direction.SOUTH);
            helper.assertTrue(level.addFreshEntity(dealer), "Dealer must spawn");
            dealer.arrive(owner);
            dealer.hurt(owner.damageSources().playerAttack(owner), 1);
            var damage = level.damageSources().generic();
            helper.assertTrue(dealer.scene() == Scene.AWAKEN && !ForgeHooks.onPlayerAttack(owner, damage, 1),
                    "AWAKEN must block ordinary damage to its guest");
            helper.assertTrue(ForgeHooks.onPlayerAttack(outsider, damage, 1)
                    && ForgeHooks.onPlayerAttack(owner, level.damageSources().genericKill(), 1),
                    "Cinematic protection must respect ownership and bypass damage");
            helper.assertFalse(owner.saveWithoutId(new net.minecraft.nbt.CompoundTag()).getBoolean("Invulnerable"),
                    "An autosave during AWAKEN must not persist protection");
            server.getPlayerList().remove(owner);
            dealer.tick();
            var restored = new ServerPlayer(server, level, owner.getGameProfile());
            var saved = server.getPlayerList().load(restored);
            helper.assertTrue(dealer.isRemoved() && saved != null && !saved.getBoolean("Invulnerable")
                    && !restored.isInvulnerableTo(damage) && ForgeHooks.onPlayerAttack(restored, damage, 1),
                    "Rejoining mid-awakening must not leave the player invulnerable");
            helper.succeed();
        } finally {
            if (!owner.isRemoved()) level.removePlayerImmediately(owner, Entity.RemovalReason.DISCARDED);
            if (!dealer.isRemoved()) dealer.discard();
        }
    }

    private static int debt(ServerPlayer p) {
        return p.getPersistentData().getCompound(TwilightWonderland.MOD_ID).getInt("DealerDebt");
    }

    private static void advance(Dealer dealer) {
        for (int i = 0; i < 500 && !dealer.isRemoved() && dealer.scene().ticks > 0; i++) dealer.tick();
    }
}
