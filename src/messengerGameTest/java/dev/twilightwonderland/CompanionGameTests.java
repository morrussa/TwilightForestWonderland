package dev.twilightwonderland;

import com.mojang.authlib.GameProfile;
import dev.twilightwonderland.companion.*;
import dev.twilightwonderland.companion.CompanionNetwork.WatchCommand;
import dev.twilightwonderland.config.WonderlandConfig;
import dev.twilightwonderland.isolation.ForkLevel;
import dev.twilightwonderland.isolation.IsolationArea;
import dev.twilightwonderland.isolation.IsolationService;
import dev.twilightwonderland.item.RabbitCharmItem;
import dev.twilightwonderland.item.RabbitPocketWatchItem;
import dev.twilightwonderland.item.WonderlandItems;
import dev.twilightwonderland.messenger.MessengerEncounters;
import dev.twilightwonderland.messenger.MessengerEntities;
import dev.twilightwonderland.narrative.WonderlandArchiveBooks;
import dev.twilightwonderland.scale.PlayerScaleState;
import dev.twilightwonderland.scale.PlayerScaleSystem;
import dev.twilightwonderland.sen.PlayerSen;
import dev.twilightwonderland.timestop.TimeStopSystem;
import net.minecraft.advancements.Advancement;
import net.minecraft.commands.arguments.EntityAnchorArgument.Anchor;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.ProjectileImpactEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.registries.ForgeRegistries;
import top.theillusivec4.curios.api.SlotContext;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.type.capability.ICurio;
import twilightforest.init.TFItems;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@GameTestHolder(TwilightWonderland.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CompanionGameTests {
    private static BlockPos preparePlatform(GameTestHelper helper) {
        BlockPos center = helper.absolutePos(new BlockPos(4, 3, 4));
        ServerLevel level = helper.getLevel();
        for (BlockPos p : BlockPos.betweenClosed(center.offset(-4, -1, -4), center.offset(4, 3, 4))) {
            level.setBlock(p, p.getY() == center.getY() - 1
                    ? Blocks.STONE.defaultBlockState()
                    : Blocks.AIR.defaultBlockState(), 3);
        }
        return center;
    }

    private static void clearPlatform(ServerLevel level, BlockPos center) {
        for (BlockPos p : BlockPos.betweenClosed(center.offset(-4, -1, -4), center.offset(4, 3, 4))) {
            level.setBlock(p, Blocks.AIR.defaultBlockState(), 3);
        }
    }

    private static CompanionTestPlayer createPlayer(ServerLevel level, BlockPos pos) {
        CompanionTestPlayer player = new CompanionTestPlayer(level);
        player.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 0.0F, 0.0F);
        return player;
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void shatteringOrReplacingTheHugTargetCancelsEmbodiment(GameTestHelper helper) {
        BlockPos center = preparePlatform(helper);
        var level = helper.getLevel();
        var owner = createPlayer(level, center);
        owner.setGameMode(GameType.SURVIVAL);
        try {
            helper.assertTrue(SevenCursesWatch.tryForceEquip(owner, new ItemStack(WonderlandItems.RABBIT_CHARM.get())),
                    "Hug requires the contract");
            var rec = CompanionVessel.record(owner);
            var destination = Vec3.atBottomCenterOf(center.east(2));
            var rabbit = CompanionVessel.manifest(owner, destination);
            helper.assertTrue(rabbit != null && CompanionVessel.startHugEmbrace(owner, rabbit), "Hug did not start");
            rabbit.hurt(level.damageSources().generic(), 10000);
            tickPlayerState(owner, 55);
            helper.assertTrue(rabbit.isRemoved() && rec.rewinding() && !rec.embodiedAsRabbit()
                            && !TimeStopSystem.toggle(owner) && owner.blockPosition().equals(center),
                    "A lethal hit must cancel the pending teleport, body change and time stop");

            rec.clearRewind();
            rabbit = CompanionVessel.manifest(owner, destination);
            helper.assertTrue(CompanionVessel.startHugEmbrace(owner, rabbit), "Second hug did not start");
            CompanionVessel.recall(owner, true);
            var replacement = CompanionVessel.manifest(owner, destination);
            tickPlayerState(owner, 55);
            helper.assertTrue(replacement != null && replacement.isAlive() && CompanionVessel.active(owner) == replacement
                    && !rec.embodiedAsRabbit(), "An old hug must not consume a replacement rabbit");

            helper.assertTrue(CompanionVessel.startHugEmbrace(owner, replacement), "Blocked hug did not start");
            level.setBlockAndUpdate(center.east(2).above(), Blocks.STONE.defaultBlockState());
            tickPlayerState(owner, 55);
            helper.assertTrue(!rec.embodiedAsRabbit() && replacement.hugTicks() == 0
                    && owner.blockPosition().equals(center), "A blocked landing must cancel the transition");
            level.removeBlock(center.east(2).above(), false);

            helper.assertTrue(CompanionVessel.startHugEmbrace(owner, replacement), "Fresh hug did not start");
            tickPlayerState(owner, 55);
            helper.assertTrue(rec.embodiedAsRabbit() && !rec.manifested() && replacement.isRemoved(),
                    "An uninterrupted hug must still complete");
            helper.assertTrue(TimeStopSystem.toggle(owner), "The new body should permit a cast");
            CompanionVessel.shatterWatchIntoFuture(owner, false);
            helper.assertTrue(rec.rewinding() && !rec.embodiedAsRabbit() && !TimeStopSystem.hasActiveSphere(owner.getUUID()),
                    "Shatter must also interrupt an already embodied caster");
            helper.succeed();
        } finally {
            TimeStopSystem.endForOwner(owner);
            MinecraftForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedOutEvent(owner));
            clearPlatform(level, center);
        }
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void charmManifestsSingleCompanionCyclesTasksAndPersistsSatchel(GameTestHelper helper) {
        BlockPos center = preparePlatform(helper);
        ServerLevel level = helper.getLevel();
        CompanionTestPlayer owner = createPlayer(level, center);
        ItemStack charm = new ItemStack(WonderlandItems.RABBIT_CHARM.get());
        owner.setItemInHand(InteractionHand.MAIN_HAND, charm);

        // 1. Toggle charm manifests exactly one companion
        helper.assertTrue(CompanionVessel.toggleWithCharm(owner, charm, null), "Charm should manifest companion");
        WonderlandCompanion first = CompanionVessel.active(owner);
        helper.assertTrue(first != null && first.isAlive(), "Active companion must be tracked");
        helper.assertTrue(CompanionVessel.manifest(owner, null) == first, "Duplicate manifest must return the single instance");

        // 2. Put valuables in her satchel and cycle tasks through STAY (seated)
        CompanionVessel.satchel(owner).setItem(2, new ItemStack(Items.DIAMOND, 5));
        CompanionVessel.commitChanges(owner);
        CompanionVessel.setTask(owner, CompanionTasks.STAY, charm);
        helper.assertTrue(first.seated(), "STAY task must switch companion to seated posture");

        // 3. Toggle charm recalls her into the watch without losing satchel items
        helper.assertTrue(CompanionVessel.toggleWithCharm(owner, charm, null), "Second charm use should recall companion");
        helper.assertTrue(CompanionVessel.active(owner) == null && first.isRemoved(), "Recalled companion must leave world");

        // 4. Re-manifest restores task and satchel intact
        WonderlandCompanion restored = CompanionVessel.manifest(owner, null);
        helper.assertTrue(restored != null && restored.seated(), "Restored companion must keep STAY task");
        helper.assertTrue(CompanionVessel.satchel(owner).getItem(2).getCount() == 5, "Satchel contents must survive recall");

        CompanionVessel.recall(owner, true);
        clearPlatform(level, center);
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void watchWheelChecksHandAndContractAndRecallsPendingManifest(GameTestHelper helper) {
        BlockPos center = preparePlatform(helper);
        ServerLevel level = helper.getLevel();
        CompanionTestPlayer owner = createPlayer(level, center);
        owner.setGameMode(GameType.SURVIVAL);
        owner.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(WonderlandItems.RABBIT_POCKET_WATCH.get()));
        ItemStack charm = new ItemStack(WonderlandItems.RABBIT_CHARM.get());
        owner.setItemInHand(InteractionHand.MAIN_HAND, charm);
        CompanionRecord rec = CompanionVessel.record(owner);

        helper.assertTrue(!CompanionVessel.handleWatchCommand(owner, WatchCommand.GUARD, InteractionHand.OFF_HAND)
                        && !CompanionVessel.handleWatchCommand(owner, WatchCommand.TOGGLE_MANIFEST, InteractionHand.OFF_HAND)
                        && !rec.manifested() && rec.taskId().equals(CompanionTasks.IDLE_ID),
                "Holding the watch and an unequipped charm is not enough to issue commands");
        helper.assertTrue(SevenCursesWatch.tryForceEquip(owner, charm), "The command wheel requires an equipped contract");
        helper.assertTrue(owner.getInventory().countItem(WonderlandItems.RABBIT_POCKET_WATCH.get()) == 1,
                "Binding with an existing watch does not duplicate it");
        helper.assertTrue(!CompanionVessel.handleWatchCommand(owner, WatchCommand.STAY, InteractionHand.MAIN_HAND)
                        && rec.taskId().equals(CompanionTasks.IDLE_ID), "The packet's named hand must actually hold the watch");

        owner.setGameMode(GameType.SPECTATOR);
        helper.assertTrue(!CompanionVessel.handleWatchCommand(owner, WatchCommand.GUARD, InteractionHand.OFF_HAND)
                        && rec.taskId().equals(CompanionTasks.IDLE_ID), "Spectators cannot issue orders");
        owner.setGameMode(GameType.SURVIVAL);
        owner.setHealth(0.0F);
        helper.assertTrue(!CompanionVessel.handleWatchCommand(owner, WatchCommand.GUARD, InteractionHand.OFF_HAND)
                        && rec.taskId().equals(CompanionTasks.IDLE_ID), "Dead players cannot issue orders");
        owner.setHealth(owner.getMaxHealth());

        helper.assertTrue(CompanionVessel.handleWatchCommand(owner, WatchCommand.FOLLOW, InteractionHand.OFF_HAND)
                        && rec.taskId().equals(CompanionTasks.IDLE_ID) && CompanionVessel.active(owner) == null,
                "Re-selecting the stored task is accepted even before the rabbit manifests");
        helper.assertTrue(CompanionVessel.handleWatchCommand(owner, WatchCommand.GUARD, InteractionHand.OFF_HAND)
                        && rec.taskId().equals(CompanionTasks.GUARD_ID), "Guard can be selected below the landing threshold");
        helper.assertTrue(CompanionVessel.handleWatchCommand(owner, WatchCommand.GUIDE, InteractionHand.OFF_HAND)
                        && rec.taskId().equals(CompanionTasks.GUIDE_ID), "Guide is selected directly even when recalled");
        helper.assertTrue(!CompanionVessel.handleWatchCommand(owner, WatchCommand.REGROUP, InteractionHand.OFF_HAND)
                        && orderFeedbackCount(owner, "absent") == 1, "Regroup requires a present rabbit");
        rec.setManifested(true);
        CompanionVessel.commitChanges(owner);
        helper.assertTrue(CompanionVessel.handleWatchCommand(owner, WatchCommand.TOGGLE_MANIFEST, InteractionHand.OFF_HAND)
                        && !rec.manifested() && CompanionVessel.active(owner) == null,
                "Toggle clears a pending persisted manifestation instead of spawning the rabbit");

        rec.triggerRewind(100);
        helper.assertTrue(!CompanionVessel.handleWatchCommand(owner, WatchCommand.TOGGLE_MANIFEST, InteractionHand.OFF_HAND)
                        && !rec.manifested() && CompanionVessel.active(owner) == null,
                "Toggle rejects a manifestation blocked by rewind");
        rec.clearRewind();
        helper.assertTrue(CompanionVessel.handleWatchCommand(owner, WatchCommand.TOGGLE_MANIFEST, InteractionHand.OFF_HAND),
                "Toggle accepts a successful manifestation");
        WonderlandCompanion rabbit = CompanionVessel.active(owner);
        helper.assertTrue(rec.manifested() && rabbit != null && rabbit.currentTask() == CompanionTasks.GUIDE,
                "Toggle manifests with the stored task without requiring landing unlock");
        helper.assertTrue(CompanionVessel.handleWatchCommand(owner, WatchCommand.STAY, InteractionHand.OFF_HAND)
                        && rabbit.seated(), "Stay seats a manifested rabbit");
        helper.assertTrue(CompanionVessel.handleWatchCommand(owner, WatchCommand.FOLLOW, InteractionHand.OFF_HAND)
                        && !rabbit.seated() && rabbit.currentTask() == CompanionTasks.IDLE,
                "Follow selects the existing idle task");
        rec.setManifested(false);
        helper.assertTrue(CompanionVessel.handleWatchCommand(owner, WatchCommand.TOGGLE_MANIFEST, InteractionHand.OFF_HAND)
                        && !rec.manifested() && CompanionVessel.active(owner) == null && rabbit.isRemoved(),
                "Toggle still recalls an existing rabbit if the persisted intent is out of step");

        MinecraftForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedOutEvent(owner));
        clearPlatform(level, center);
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void aimedOrdersOverrideAutomaticTargetAndRegroupClearsThePost(GameTestHelper helper) {
        BlockPos center = preparePlatform(helper);
        ServerLevel level = helper.getLevel();
        CompanionTestPlayer owner = createPlayer(level, center);
        helper.assertTrue(SevenCursesWatch.tryForceEquip(owner, new ItemStack(WonderlandItems.RABBIT_CHARM.get())),
                "The watch order requires an equipped contract");
        owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(WonderlandItems.RABBIT_POCKET_WATCH.get()));
        WonderlandCompanion rabbit = CompanionVessel.manifest(owner, Vec3.atBottomCenterOf(center.offset(-3, 0, 0)));
        helper.assertTrue(rabbit != null, "White Rabbit must manifest");
        CompanionVessel.setTask(owner, CompanionTasks.GUARD, null);
        Zombie attacker = EntityType.ZOMBIE.create(level);
        attacker.moveTo(center.getX() + 2.5, center.getY(), center.getZ() + 0.5, 0, 0);
        attacker.setTarget(owner);
        level.addFreshEntity(attacker);
        Zombie aimed = EntityType.ZOMBIE.create(level);
        aimed.moveTo(center.getX() + 0.5, center.getY(), center.getZ() + 3.5, 0, 0);
        level.addFreshEntity(aimed);

        CompanionTasks.GUARD.tick(rabbit, owner);
        helper.assertTrue(rabbit.getTarget() == attacker, "Guard must cover the immediate attacker");
        owner.lookAt(Anchor.EYES, aimed.getEyePosition());
        UUID preview = aimed.getUUID();
        BlockPos wall = center.offset(0, 1, 2);
        level.setBlockAndUpdate(wall, Blocks.STONE.defaultBlockState());
        helper.assertTrue(!CompanionVessel.handleWatchCommand(owner, WatchCommand.FOCUS, InteractionHand.MAIN_HAND, preview)
                        && rabbit.getTarget() == attacker && orderFeedbackCount(owner, "no_target") == 1,
                "Focus may not select enemies through a wall");
        level.setBlockAndUpdate(wall, Blocks.AIR.defaultBlockState());
        helper.assertTrue(CompanionVessel.handleWatchCommand(owner, WatchCommand.FOCUS, InteractionHand.MAIN_HAND, preview)
                        && rabbit.getTarget() == aimed, "Focus must override the automatic target");
        int focusStarted = rabbit.tickCount;

        // Start the next Guard tick late in the focus window without simulating pathing.
        rabbit.tickCount = focusStarted + 147;
        level.setBlockAndUpdate(wall, Blocks.STONE.defaultBlockState());
        helper.assertTrue(!CompanionVessel.handleWatchCommand(owner, WatchCommand.FOCUS, InteractionHand.MAIN_HAND, preview),
                "An obstructed focus retry must be rejected");
        level.setBlockAndUpdate(wall, Blocks.AIR.defaultBlockState());
        CompanionTasks.GUARD.tick(rabbit, owner);
        helper.assertTrue(rabbit.getTarget() == aimed && orderFeedbackCount(owner, "no_target") == 2,
                "An obstructed focus retry must leave the previous lock in place");

        rabbit.tickCount += 6;
        owner.lookAt(Anchor.EYES, attacker.getEyePosition());
        helper.assertTrue(!CompanionVessel.handleWatchCommand(owner, WatchCommand.FOCUS, InteractionHand.MAIN_HAND, preview),
                "A changed aim preview must be rejected");
        CompanionTasks.GUARD.tick(rabbit, owner);
        helper.assertTrue(rabbit.getTarget() == aimed && orderFeedbackCount(owner, "aim_changed") == 1,
                "A server hit on the attacker must not replace the previewed lock");

        rabbit.tickCount = focusStarted + 159;
        CompanionTasks.GUARD.tick(rabbit, owner);
        helper.assertTrue(rabbit.getTarget() == aimed, "The original lock should last through tick 159");
        rabbit.tickCount++;
        CompanionTasks.GUARD.tick(rabbit, owner);
        helper.assertTrue(rabbit.getTarget() == attacker, "Rejected retries must not extend focus beyond tick 160");

        Vec3 post = rabbit.position();
        rabbit.setTacticalAnchor(post, 400);
        owner.lookAt(Anchor.EYES, aimed.getEyePosition());
        rabbit.tickCount += 5; // Guard's next scan is due on the following tick.
        helper.assertTrue(CompanionVessel.handleWatchCommand(owner, WatchCommand.FOCUS, InteractionHand.MAIN_HAND, preview)
                        && rabbit.getTarget() == aimed, "Clear Focus needs a lock while guarding the post");
        helper.assertTrue(CompanionVessel.handleWatchCommand(owner, WatchCommand.CLEAR_FOCUS, InteractionHand.MAIN_HAND),
                "Clearing an existing focus lock must succeed");
        helper.assertTrue(!CompanionVessel.handleWatchCommand(owner, WatchCommand.CLEAR_FOCUS, InteractionHand.MAIN_HAND),
                "Clearing an empty focus lock must not report success");
        rabbit.tickCount++;
        CompanionTasks.GUARD.tick(rabbit, owner);
        helper.assertTrue(rabbit.getTarget() == attacker && guardsPost(owner, rabbit, post),
                "Clear Focus must resume automatic defense without changing the post or duty");

        rabbit.tickCount += 5; // Again leave a Guard scan due on the following tick.
        helper.assertTrue(CompanionVessel.handleWatchCommand(owner, WatchCommand.FOCUS, InteractionHand.MAIN_HAND, preview)
                        && rabbit.getTarget() == aimed, "The rabbit can lock the target again after clearing");
        aimed.setInvulnerable(true);
        rabbit.tickCount++;
        CompanionTasks.GUARD.tick(rabbit, owner);
        helper.assertTrue(rabbit.getTarget() == attacker && guardsPost(owner, rabbit, post),
                "Losing an invalid focus target must resume defense at the same post without regrouping");

        aimed.setInvulnerable(false);
        rabbit.tickCount++;
        CompanionTasks.GUARD.tick(rabbit, owner);
        helper.assertTrue(rabbit.getTarget() == attacker, "A lost lock must not resume when its target becomes valid again");
        helper.assertTrue(CompanionVessel.handleWatchCommand(owner, WatchCommand.FOCUS, InteractionHand.MAIN_HAND, preview)
                        && rabbit.getTarget() == aimed, "Regroup should have both a lock and a post to clear");
        helper.assertTrue(CompanionVessel.handleWatchCommand(owner, WatchCommand.REGROUP, InteractionHand.MAIN_HAND)
                        && rabbit.getTarget() == null && rabbit.activeAnchorPos() == null,
                "Regroup must cancel both focus and the watch anchor");
        rabbit.tickCount += 8;
        CompanionTasks.GUARD.tick(rabbit, owner);
        helper.assertTrue(rabbit.getTarget() == null && rabbit.currentTask() == CompanionTasks.GUARD,
                "Regroup must suspend pursuit without changing Guard mode");
        rabbit.tickCount += 60;
        CompanionTasks.GUARD.tick(rabbit, owner);
        helper.assertTrue(rabbit.getTarget() == attacker, "Guard may defend again once regrouping is complete");
        helper.assertTrue(orderFeedbackCount(owner, "expired") == 1 && orderFeedbackCount(owner, "cleared") == 1
                        && orderFeedbackCount(owner, "lost") == 1,
                "Each focus exit must send its reason once in the action bar without a client transport");

        CompanionVessel.setTask(owner, CompanionTasks.STAY, null);
        helper.assertTrue(!CompanionVessel.handleWatchCommand(owner, WatchCommand.FOCUS, InteractionHand.MAIN_HAND, preview)
                        && orderFeedbackCount(owner, "out_of_reach") == 1,
                "A seated melee rabbit must reject focus on the correctly aimed target");
        helper.assertTrue(CompanionVessel.handleWatchCommand(owner, WatchCommand.REGROUP, InteractionHand.MAIN_HAND)
                        && !rabbit.seated() && CompanionVessel.record(owner).taskId().equals(CompanionTasks.IDLE_ID),
                "Regroup must stand the rabbit up and persist the switch to Follow");
        CompanionVessel.recall(owner, true);
        attacker.discard();
        aimed.discard();
        clearPlatform(level, center);
        helper.succeed();
    }

    private static boolean guardsPost(CompanionTestPlayer owner, WonderlandCompanion rabbit, Vec3 post) {
        return post.equals(rabbit.activeAnchorPos()) && rabbit.currentTask() == CompanionTasks.GUARD
                && CompanionVessel.record(owner).taskId().equals(CompanionTasks.GUARD_ID);
    }

    private static long orderFeedbackCount(CompanionTestPlayer owner, String reason) {
        String prefix = "message.twilight_wonderland.companion_order.";
        return owner.packets.stream().filter(packet -> packet instanceof ClientboundSystemChatPacket chat
                && chat.overlay() && chat.content().getContents() instanceof TranslatableContents text
                && (text.getKey().equals(prefix + reason)
                        || (text.getKey().equals(prefix + "kept_focus") && text.getArgs().length > 0
                                && text.getArgs()[0] instanceof Component cause
                                && cause.getContents() instanceof TranslatableContents why
                                && why.getKey().equals(prefix + reason)))).count();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void followHelpsWithRecentHostilesAndBreaksPursuitWhenOwnerLeaves(GameTestHelper helper) {
        BlockPos center = preparePlatform(helper);
        ServerLevel level = helper.getLevel();
        CompanionTestPlayer owner = createPlayer(level, center);
        WonderlandCompanion rabbit = CompanionVessel.manifest(owner, Vec3.atBottomCenterOf(center.offset(-3, 0, 0)));
        helper.assertTrue(rabbit != null, "White Rabbit must manifest");
        Cow cow = EntityType.COW.create(level);
        cow.setPos(center.getX() + 1.5, center.getY(), center.getZ() + 0.5);
        level.addFreshEntity(cow);
        owner.tickCount++;
        owner.setLastHurtMob(cow);
        CompanionTasks.IDLE.tick(rabbit, owner);
        helper.assertTrue(rabbit.getTarget() == null, "Follow should not join an attack on livestock");

        Zombie zombie = EntityType.ZOMBIE.create(level);
        zombie.setPos(center.getX() + 2.5, center.getY(), center.getZ() + 0.5);
        level.addFreshEntity(zombie);
        owner.tickCount++;
        owner.setLastHurtMob(zombie);
        CompanionTasks.IDLE.tick(rabbit, owner);
        helper.assertTrue(rabbit.getTarget() == zombie, "Follow should join the owner's fresh hostile engagement");

        owner.tickCount += 60;
        CompanionTasks.IDLE.tick(rabbit, owner);
        helper.assertTrue(rabbit.getTarget() == null, "Follow should drop a stale target");
        owner.setLastHurtMob(zombie);
        CompanionTasks.IDLE.tick(rabbit, owner);
        helper.assertTrue(rabbit.getTarget() == zombie, "A new hit should immediately re-engage");

        owner.moveTo(center.getX() + 12.5, center.getY(), center.getZ() + 0.5, 0, 0);
        CompanionTasks.IDLE.tick(rabbit, owner);
        helper.assertTrue(rabbit.getTarget() == null, "Following the owner should take priority over pursuit");
        CompanionVessel.recall(owner, true);
        zombie.discard();
        cow.discard();
        clearPlatform(level, center);
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void rangedOverwatchWaitsForAlliesAndProtectsThemAfterRecall(GameTestHelper helper) {
        BlockPos center = preparePlatform(helper);
        ServerLevel level = helper.getLevel();
        CompanionTestPlayer owner = createPlayer(level, center);
        WonderlandCompanion rabbit = CompanionVessel.manifest(owner, Vec3.atBottomCenterOf(center.offset(-3, 0, 0)));
        helper.assertTrue(rabbit != null, "White Rabbit must manifest");
        CompanionVessel.setTask(owner, CompanionTasks.STAY, null);
        CompanionVessel.setCombatStyle(owner, CompanionCombatStyle.RANGED);
        Zombie zombie = EntityType.ZOMBIE.create(level);
        zombie.setPos(center.getX() + 3.5, center.getY(), center.getZ() + 0.5);
        zombie.setTarget(owner);
        level.addFreshEntity(zombie);

        CompanionTasks.STAY.tick(rabbit, owner);
        helper.assertTrue(rabbit.getTarget() == zombie && rabbit.rangedCooldown() == 0,
                "Overwatch must hold its shot when the owner crosses the lane");
        owner.setPos(center.getX() + 0.5, center.getY(), center.getZ() + 2.5);
        Wolf pet = EntityType.WOLF.create(level);
        pet.setOwnerUUID(owner.getUUID());
        pet.setTame(true);
        pet.setPos(center.getX() - 0.5, center.getY() + 0.55, center.getZ() + 0.5);
        level.addFreshEntity(pet);
        CompanionTasks.STAY.tick(rabbit, owner);
        helper.assertTrue(rabbit.rangedCooldown() == 0, "Overwatch must also hold for a pet in the lane");
        pet.setPos(center.getX() + 0.5, center.getY(), center.getZ() - 2.5);
        CompanionTasks.STAY.tick(rabbit, owner);
        List<AbstractArrow> shots = level.getEntitiesOfClass(AbstractArrow.class, rabbit.getBoundingBox().inflate(4),
                arrow -> arrow.getOwner() == rabbit);
        helper.assertTrue(shots.size() == 1 && rabbit.rangedCooldown() > 0,
                "Overwatch should fire when the lane clears");
        AbstractArrow shot = shots.get(0);
        CompanionVessel.recall(owner, true);
        ProjectileImpactEvent friendly = new ProjectileImpactEvent(shot, new EntityHitResult(pet));
        MinecraftForge.EVENT_BUS.post(friendly);
        helper.assertTrue(friendly.getImpactResult() == ProjectileImpactEvent.ImpactResult.SKIP_ENTITY,
                "In-flight projectiles should still protect pets after the rabbit is recalled");
        ProjectileImpactEvent hostile = new ProjectileImpactEvent(shot, new EntityHitResult(zombie));
        MinecraftForge.EVENT_BUS.post(hostile);
        helper.assertTrue(hostile.getImpactResult() == ProjectileImpactEvent.ImpactResult.DEFAULT,
                "In-flight projectiles should still hit hostile targets");
        shot.discard();
        pet.discard();
        zombie.discard();
        clearPlatform(level, center);
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void rangedRabbitMovesOffTheOwnersLineAndHitsTheThreat(GameTestHelper helper) {
        BlockPos center = preparePlatform(helper);
        ServerLevel level = helper.getLevel();
        CompanionTestPlayer owner = createPlayer(level, center);
        Vec3 start = Vec3.atBottomCenterOf(center.offset(-3, 0, 0));
        WonderlandCompanion rabbit = CompanionVessel.manifest(owner, start);
        helper.assertTrue(rabbit != null, "White Rabbit must manifest");
        CompanionVessel.setCombatStyle(owner, CompanionCombatStyle.RANGED);
        rabbit.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.BOW));
        CompanionVessel.satchel(owner).setItem(0, new ItemStack(Items.ARROW, 8));
        Zombie zombie = EntityType.ZOMBIE.create(level);
        zombie.setNoAi(true);
        zombie.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        zombie.setPos(center.getX() + 3.5, center.getY(), center.getZ() + 0.5);
        zombie.setTarget(owner);
        level.addFreshEntity(zombie);
        float ownerHealth = owner.getHealth();

        helper.succeedWhen(() -> {
            helper.assertTrue(Math.abs(rabbit.getZ() - start.z) > 0.7, "White Rabbit should step off the blocked line");
            helper.assertTrue(zombie.getLastHurtByMob() == rabbit
                            && CompanionVessel.satchel(owner).countItem(Items.ARROW) < 8,
                    "White Rabbit should hit with the bow after changing position");
            helper.assertTrue(owner.getHealth() == ownerHealth, "The owner should be unharmed by the shot");
            CompanionVessel.recall(owner, true);
            zombie.discard();
            clearPlatform(level, center);
        });
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void lethalDamageTriggersZeroHourRewindPreservingSatchel(GameTestHelper helper) {
        BlockPos center = preparePlatform(helper);
        ServerLevel level = helper.getLevel();
        CompanionTestPlayer owner = createPlayer(level, center);
        CompanionVessel.satchel(owner).setItem(0, new ItemStack(Items.GOLDEN_APPLE, 2));

        WonderlandCompanion companion = CompanionVessel.manifest(owner, null);
        helper.assertTrue(companion != null, "Companion must manifest");

        // Friendly fire from owner must be ignored
        helper.assertTrue(!companion.hurt(level.damageSources().playerAttack(owner), 100.0F),
                "Owner attacks must never harm their own companion");
        helper.assertTrue(companion.isAlive(), "Companion remains alive after owner swing");

        // Lethal monster damage rewinds her into the pocket watch instead of killing/dropping items
        Zombie attacker = EntityType.ZOMBIE.create(level);
        attacker.setPos(companion.position());
        companion.hurt(level.damageSources().mobAttack(attacker), 500.0F);
        attacker.discard();

        helper.assertTrue(companion.isRemoved() && CompanionVessel.active(owner) == null,
                "Lethal hit must fold companion back into the watch");
        CompanionRecord record = CompanionVessel.record(owner);
        helper.assertTrue(record.rewinding(), "Rewind cooldown must be active");
        helper.assertTrue(record.satchel().getItem(0).is(Items.GOLDEN_APPLE) && record.satchel().getItem(0).getCount() == 2,
                "Zero-Hour Rewind must preserve satchel items");
        helper.assertTrue(CompanionVessel.manifest(owner, null) == null,
                "Survival player must wait for rewind before re-manifesting");

        while (record.rewinding()) record.tickRewind();
        WonderlandCompanion recovered = CompanionVessel.manifest(owner, null);
        helper.assertTrue(recovered != null && recovered.isAlive(), "Companion can re-manifest once rewind completes");

        CompanionVessel.recall(owner, true);
        clearPlatform(level, center);
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void guardStrikesThreatsAndGuideSweepsItemsAndWarnsOnForkReset(GameTestHelper helper) throws Exception {
        // 1. Guard strike & Guide item sweep on active GameTest platform
        BlockPos center = preparePlatform(helper);
        ServerLevel activeLevel = helper.getLevel();
        CompanionTestPlayer owner = createPlayer(activeLevel, center);
        WonderlandCompanion companion = CompanionVessel.manifest(owner, Vec3.atBottomCenterOf(center.offset(1, 0, 0)));
        helper.assertTrue(companion != null, "Companion must manifest on platform");

        CompanionVessel.setTask(owner, CompanionTasks.GUARD, null);
        Zombie zombie = EntityType.ZOMBIE.create(activeLevel);
        zombie.moveTo(center.getX() + 1.5, center.getY(), center.getZ() + 0.5, 0, 0);
        zombie.setTarget(owner);
        activeLevel.addFreshEntity(zombie);
        float beforeHp = zombie.getHealth();
        companion.tickCount = 8;
        CompanionTasks.GUARD.tick(companion, owner);
        helper.assertTrue(zombie.getHealth() < beforeHp, "Guard companion must strike hostile threat");
        zombie.discard();

        CompanionVessel.setTask(owner, CompanionTasks.GUIDE, null);
        ItemEntity looseDrop = new ItemEntity(activeLevel, companion.getX() + 0.4, companion.getY(), companion.getZ() + 0.4,
                new ItemStack(Items.EMERALD, 3));
        looseDrop.setNoPickUpDelay();
        activeLevel.addFreshEntity(looseDrop);
        companion.tickCount = 10;
        CompanionTasks.GUIDE.tick(companion, owner);
        helper.assertTrue(CompanionVessel.satchel(owner).countItem(Items.EMERALD) == 3,
                "Guide task must sweep nearby items into the pocket-watch satchel");

        // 2. Transfer into Twilight Forest & verify Isolation resetPending warning + ForkLevel transition
        ServerLevel forest = IsolationService.get(activeLevel.getServer()).root;
        BlockPos origin = new BlockPos(32, 205, 32);
        for (BlockPos p : BlockPos.betweenClosed(origin.offset(-4, -1, -4), origin.offset(4, 3, 4))) {
            forest.setBlock(p, p.getY() == origin.getY() - 1
                    ? Blocks.STONE.defaultBlockState()
                    : Blocks.AIR.defaultBlockState(), 3);
        }
        owner.setServerLevel(forest);
        owner.moveTo(origin.getX() + 0.5, origin.getY(), origin.getZ() + 0.5, 0, 0);
        CompanionVessel.syncLevelTransition(owner);
        WonderlandCompanion inForest = CompanionVessel.active(owner);
        helper.assertTrue(companion.isRemoved() && inForest != null && inForest.level() == forest,
                "Companion must follow owner into Twilight Forest");

        var service = IsolationService.get(forest.getServer());
        IsolationArea area = IsolationArea.atChunk(owner.chunkPosition().x, owner.chunkPosition().z);
        var region = service.directory.region(area);
        boolean oldPending = region.resetPending;
        region.resetPending = true;
        inForest.tickCount = 40;
        CompanionTasks.GUIDE.tick(inForest, owner);
        region.resetPending = oldPending;
        helper.assertTrue(inForest.talkTicks() >= 60
                        && owner.messages.stream().noneMatch(CompanionGameTests::isRabbitChat),
                "Guide task must warn owner via the custom speech path, never rabbit chat");

        // 3. ForkLevel transition follows owner cleanly without stranding previous entity
        UUID forkBranchId = UUID.randomUUID();
        ForkLevel fork = service.open(new IsolationArea(25, 25), forkBranchId, 0);
        BlockPos forkSpot = new BlockPos(25 * 512 + 8, 205, 25 * 512 + 8);
        for (BlockPos p : BlockPos.betweenClosed(forkSpot.offset(-3, -1, -3), forkSpot.offset(3, 3, 3))) {
            fork.setBlock(p, p.getY() == forkSpot.getY() - 1
                    ? Blocks.STONE.defaultBlockState()
                    : Blocks.AIR.defaultBlockState(), 3);
        }
        owner.setServerLevel(fork);
        owner.moveTo(forkSpot.getX() + 0.5, forkSpot.getY(), forkSpot.getZ() + 0.5, 0, 0);
        CompanionVessel.syncLevelTransition(owner);

        WonderlandCompanion inFork = CompanionVessel.active(owner);
        helper.assertTrue(inForest.isRemoved(), "Old companion entity in root forest must be removed");
        helper.assertTrue(inFork != null && inFork.level() == fork,
                "Following companion must seamlessly manifest into the active ForkLevel");

        CompanionVessel.recall(owner, true);
        for (BlockPos p : BlockPos.betweenClosed(forkSpot.offset(-3, -1, -3), forkSpot.offset(3, 3, 3))) {
            fork.setBlock(p, Blocks.AIR.defaultBlockState(), 3);
        }
        for (BlockPos p : BlockPos.betweenClosed(origin.offset(-4, -1, -4), origin.offset(4, 3, 4))) {
            forest.setBlock(p, Blocks.AIR.defaultBlockState(), 3);
        }
        clearPlatform(activeLevel, center);
        // Chunk preparation can queue vanilla POI updates on the server thread. Let them run before closing their IO worker.
        helper.runAfterDelay(2, () -> {
            try {
                service.closeFork(fork);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            helper.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void curiosSevenCursesProgressionReversalAndFutureRabbitLeakSeal(GameTestHelper helper) {
        BlockPos center = preparePlatform(helper);
        ServerLevel level = helper.getLevel();
        CompanionTestPlayer owner = createPlayer(level, center);
        owner.setGameMode(GameType.SURVIVAL);
        PlayerSen.set(owner, 80);

        // 1. Force-equip into Curios charm slot & verify survival unequip lock + ALWAYS_KEEP
        ItemStack charmStack = new ItemStack(WonderlandItems.RABBIT_CHARM.get());
        helper.assertTrue(SevenCursesWatch.tryForceEquip(owner, charmStack),
                "Rabbit charm must weld into Curios charm slot");
        helper.assertTrue(charmStack.isEmpty() && SevenCursesWatch.isEquipped(owner),
                "Source stack shrinks and Curios reports charm equipped");

        RabbitCharmItem item = (RabbitCharmItem) WonderlandItems.RABBIT_CHARM.get();
        SlotContext survivalCtx = new SlotContext(SevenCursesWatch.SLOT_CHARM, owner, 0, false, true);
        ItemStack equipped = SevenCursesWatch.findEquipped(owner).orElseThrow().stack();
        helper.assertTrue(!item.canUnequip(survivalCtx, equipped),
                "Cursed watch cannot be unequipped in Survival mode");
        helper.assertTrue(item.getDropRule(survivalCtx, level.damageSources().generic(), 0, false, equipped)
                == ICurio.DropRule.ALWAYS_KEEP, "Cursed watch must always be kept across death");

        owner.setGameMode(GameType.CREATIVE);
        helper.assertTrue(item.canUnequip(survivalCtx, equipped), "Creative mode allows unequipping");
        owner.setGameMode(GameType.SURVIVAL);

        // 2. Unlock Stage VI's revive; Stage III supplies the current passive armor modifier.
        var initialMods = item.getAttributeModifiers(survivalCtx, UUID.randomUUID(), equipped);
        helper.assertTrue(initialMods.isEmpty(), "Unreversed watch imposes zero stat debuffs");

        Advancement highlandsAdv = level.getServer().getAdvancements()
                .getAdvancement(new ResourceLocation(TwilightWonderland.MOD_ID, "progress_troll"));
        helper.assertTrue(highlandsAdv != null, "Wonderland progress_troll advancement must exist");
        var trollProgress = owner.getAdvancements().getOrStartProgress(highlandsAdv);
        for (String criterion : highlandsAdv.getCriteria().keySet()) {
            trollProgress.grantProgress(criterion);
        }
        int unlocked = SevenCursesWatch.refreshProgressMask(owner);
        helper.assertTrue((unlocked & SevenCursesWatch.Stage.HIGHLANDS.bit()) != 0,
                "Earning progress_troll must unlock Stage VI defense reversal bit");

        ItemStack syncedEquipped = SevenCursesWatch.findEquipped(owner).orElseThrow().stack();
        var reversedMods = item.getAttributeModifiers(survivalCtx, UUID.randomUUID(), syncedEquipped);
        helper.assertTrue(reversedMods.isEmpty(), "Stage VI revive does not add passive armor attributes");
        CompanionVessel.record(owner).setProgressMask(SevenCursesWatch.Stage.HIGHLANDS.bit()
                | SevenCursesWatch.Stage.LABYRINTH.bit());
        CompanionVessel.commitChanges(owner);
        reversedMods = item.getAttributeModifiers(survivalCtx, UUID.randomUUID(),
                SevenCursesWatch.findEquipped(owner).orElseThrow().stack());
        helper.assertTrue(reversedMods.get(Attributes.ARMOR).stream().anyMatch(mod -> mod.getAmount() == 1.0),
                "Stage III doubles armor before meltdown");

        // 3. Companion fatal damage mutates watch into 10-minute meltdown & suspends all watch attributes
        WonderlandCompanion companion = CompanionVessel.manifest(owner, null);
        helper.assertTrue(companion != null, "Companion manifests before fatal hit");
        Zombie killer = EntityType.ZOMBIE.create(level);
        killer.setPos(companion.position());
        companion.hurt(level.damageSources().mobAttack(killer), 500.0F);
        killer.discard();

        ItemStack mutatedWatch = SevenCursesWatch.findEquipped(owner).orElseThrow().stack();
        helper.assertTrue(RabbitCharmItem.isFutureState(mutatedWatch),
                "Equipped watch must mutate into Eldritch Future Rabbit state");
        helper.assertTrue(item.getAttributeModifiers(survivalCtx, UUID.randomUUID(), mutatedWatch).isEmpty(),
                "Shattered watch must suspend its attribute bonuses during meltdown");
        int rewindTicks = WonderlandConfig.COMPANION_REWIND_COOLDOWN.get();
        helper.assertTrue(CompanionVessel.record(owner).rewindTicks() == rewindTicks,
                "Future Rabbit mutation uses the configured duration");

        int senBefore = PlayerSen.get(owner);
        helper.assertTrue(CompanionVessel.tryApplyFutureLeakPulse(owner), "Future Leak must pulse during meltdown");
        helper.assertTrue(PlayerSen.get(owner) == senBefore - 3 && owner.hasEffect(MobEffects.DARKNESS),
                "Future Leak pulse drains SEN and applies brief Darkness");

        // 4. Sedative syringe cuts remaining meltdown by 40% once & grants temporary sedation without permanently sealing
        CompanionVessel.SedationResult sedResult = CompanionVessel.applySedativeSuppression(owner);
        CompanionRecord rec = CompanionVessel.record(owner);
        helper.assertTrue(sedResult == CompanionVessel.SedationResult.SHORTENED_AND_SEDATED,
                "First syringe injection shortens meltdown and applies sedation");
        helper.assertTrue(rec.rewindTicks() == (int) Math.ceil(rewindTicks * 0.60) && rec.sedated(),
                "Remaining meltdown drops to 60% and sedation timer activates");
        helper.assertTrue(CompanionVessel.tryApplyFutureLeakPulse(owner),
                "Sedation slows and softens pollution but never permanently disables Future Leak");

        rec.clearRewind();
        CompanionVessel.commitChanges(owner);
        helper.assertTrue(!RabbitCharmItem.isFutureState(SevenCursesWatch.findEquipped(owner).orElseThrow().stack()),
                "Watch reverts to normal '停在零时的白兔' after timer completes");

        CompanionVessel.recall(owner, true);
        clearPlatform(level, center);
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void archiveFoliosTeaFeedingAndCalibrationDeepenWatchSync(GameTestHelper helper) {
        BlockPos center = preparePlatform(helper);
        ServerLevel level = helper.getLevel();
        CompanionTestPlayer owner = createPlayer(level, center);
        PlayerSen.set(owner, 12);

        WonderlandCompanion companion = CompanionVessel.manifest(owner, null);
        helper.assertTrue(companion != null, "Companion manifests for Calibration test");
        CompanionRecord rec = CompanionVessel.record(owner);
        helper.assertTrue(rec.covenantLevel() == 0, "Initial calibration level starts at 0");

        // 1. Present a Fairytale Folio: archives without consuming the book and raises calibration
        ItemStack folioStack = WonderlandArchiveBooks.create(WonderlandArchiveBooks.Folio.LOOKING_GLASS);
        owner.setItemInHand(InteractionHand.MAIN_HAND, folioStack);
        companion.interact(owner, InteractionHand.MAIN_HAND);
        helper.assertTrue(rec.hasFolio(WonderlandArchiveBooks.Folio.LOOKING_GLASS),
                "Showing Looking-Glass folio records it in archive");
        helper.assertTrue(folioStack.getCount() == 1, "Presenting a folio must not consume the player's book");
        helper.assertTrue(rec.bond() == 10, "New folio grants +10 calibration");

        // 2. Full-HP tea feeding grants calibration once and prevents accidental spam-consumption
        ItemStack sweets = new ItemStack(WonderlandItems.EAT_ME.get(), 3);
        owner.setItemInHand(InteractionHand.MAIN_HAND, sweets);
        companion.interact(owner, InteractionHand.MAIN_HAND);
        helper.assertTrue(sweets.getCount() == 2 && rec.covenantLevel() >= 1,
                "Feeding Eat Me at full HP consumes 1 item and crosses Calibration Lv.1");
        companion.interact(owner, InteractionHand.MAIN_HAND);
        helper.assertTrue(sweets.getCount() == 2,
                "Immediate second click during savoring cooldown must not waste player's food");
        helper.assertTrue(!containsSystemText(owner, "message.twilight_wonderland.archive_recorded")
                        && !containsSystemText(owner, "message.twilight_wonderland.companion_healed")
                        && !containsSystemText(owner, "message.twilight_wonderland.calibration_rank_up"),
                "Archive/HP/calibration tickers must be silent instead of spamming chat or action bar");

        // 3. Advance to Calibration Lv.3 and trigger low-SEN dial stare (does not force SEN up, activates boost)
        rec.setBond(CompanionRecord.CALIBRATION_LV3);
        CompanionVessel.commitChanges(owner);
        owner.messages.clear();
        helper.assertTrue(CompanionSync.performCalibration(owner),
                "Calibration Lv.3 action must execute");
        helper.assertTrue(PlayerSen.get(owner) == 12 && rec.syncBoostTicks() > 0,
                "Lv.3 low-SEN stare respects low SEN and grants outer-god combat surge");
        helper.assertTrue(owner.messages.stream().noneMatch(CompanionGameTests::isRabbitChat)
                        && !containsSystemText(owner, "message.twilight_wonderland.calibration_rank_up"),
                "A visible rabbit uses speech bubbles and never duplicates calibration tickers in chat");

        CompanionVessel.recall(owner, true);
        owner.messages.clear();
        helper.assertTrue(CompanionSync.askWonderlandLore(owner)
                        && owner.messages.stream().noneMatch(CompanionGameTests::isRabbitChat),
                "Lore asked through the watch must use the custom dialogue box, never rabbit chat");
        clearPlatform(level, center);
        helper.succeed();
    }

    private static boolean isRabbitChat(Component message) {
        return message.getContents() instanceof TranslatableContents text
                && text.getKey().equals("entity.twilight_wonderland.alice_companion");
    }

    private static boolean containsSystemText(CompanionTestPlayer player, String key) {
        if (player.messages.stream().anyMatch(message -> hasTranslatableKey(message, key))) return true;
        for (Packet<?> packet : player.packets) {
            if (packet instanceof ClientboundSystemChatPacket chat && hasTranslatableKey(chat.content(), key)) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasTranslatableKey(Component message, String key) {
        if (!(message.getContents() instanceof TranslatableContents text)) return false;
        if (text.getKey().equals(key)) return true;
        for (Object arg : text.getArgs()) {
            if (arg instanceof Component nested && hasTranslatableKey(nested, key)) return true;
        }
        return false;
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void stageSixReviveArmorAndMushroomScaleCouplingWorkCleanly(GameTestHelper helper) {
        BlockPos center = preparePlatform(helper);
        ServerLevel level = helper.getLevel();
        CompanionTestPlayer owner = createPlayer(level, center);
        owner.setGameMode(GameType.SURVIVAL);

        // 1. Equip watch with Stage VI reversed, WITHOUT manifesting the rabbit companion
        ItemStack watch = new ItemStack(WonderlandItems.RABBIT_CHARM.get());
        helper.assertTrue(SevenCursesWatch.tryForceEquip(owner, watch), "Watch equips cleanly");
        CompanionRecord rec = CompanionVessel.record(owner);
        rec.setProgressMask(SevenCursesWatch.Stage.HIGHLANDS.bit());
        CompanionVessel.commitChanges(owner);
        helper.assertTrue(CompanionVessel.active(owner) == null, "Rabbit is NOT manifested");

        // Expire vanilla's spawn immunity, then exercise hurt -> totem check -> watch revival.
        for (int i = 0; i < 61; i++) owner.tick();
        owner.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.TOTEM_OF_UNDYING));
        owner.setHealth(1.0F);
        helper.assertTrue(owner.hurt(level.damageSources().generic(), 100.0F), "Lethal hit must be accepted");
        helper.assertTrue(owner.getHealth() >= 1.0F && rec.phaseInvulnerable(), "Phase Revive grants survival & invulnerability");
        helper.assertTrue(owner.getOffhandItem().is(Items.TOTEM_OF_UNDYING),
                "Watch intercepts lethal damage before consuming the totem");
        helper.assertTrue(rec.rewinding(), "Phase Revive shatters watch straight into meltdown pollution");
        helper.assertTrue(!SevenCursesWatch.tryTriggerPhaseRevive(owner, level.damageSources().generic()),
                "Shattered watch cannot revive again while in meltdown");
        rec.clearRewind();
        for (int i = rec.phaseInvulnTicks(); i > 0; i--) rec.tickAuxiliary();
        CompanionVessel.commitChanges(owner);

        // 2. Twin Mushroom Pendant: grow (+1 -> 1.5x scale, +50% max HP) and shrink (-1 -> 0.55x scale, -45% max HP)
        float baseMax = owner.getMaxHealth();
        PlayerScaleSystem.applyScaleAndAttributes(owner, 1);
        helper.assertTrue(Math.abs(PlayerScaleState.getScale(owner) - 1.50F) < 0.01F, "Tier +1 sets scale 1.50x");
        helper.assertTrue(owner.getMaxHealth() > baseMax * 1.45F, "Tier +1 raises max health by +50%");

        PlayerScaleSystem.applyScaleAndAttributes(owner, -1);
        helper.assertTrue(Math.abs(PlayerScaleState.getScale(owner) - 0.55F) < 0.01F, "Tier -1 sets scale 0.55x");
        helper.assertTrue(owner.getMaxHealth() < baseMax * 0.60F, "Tier -1 reduces max health by -45%");
        helper.assertTrue(owner.getHealth() <= owner.getMaxHealth() + 0.01F, "Shrinking clamps current HP to new max");

        PlayerScaleSystem.applyScaleAndAttributes(owner, 0);
        helper.assertTrue(Math.abs(PlayerScaleState.getScale(owner) - 1.00F) < 0.01F, "Reset restores 1.00x scale");

        clearPlatform(level, center);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void alteredWeaponsAreNotRabbitOffers(GameTestHelper helper) {
        var center = preparePlatform(helper);
        var level = helper.getLevel();
        var owner = createPlayer(level, center);
        owner.setGameMode(GameType.SURVIVAL);
        try {
            var grid = owner.inventoryMenu.getSlot(1).container;
            grid.setItem(0, new ItemStack(Items.REDSTONE));
            grid.setItem(3, new ItemStack(TFItems.GLASS_SWORD.get()));
            var result = owner.inventoryMenu.getSlot(0).getItem();
            helper.assertTrue(result.getCount() == 1 && new ResourceLocation(TwilightWonderland.MOD_ID, "altered_glass_sword")
                    .equals(ForgeRegistries.ITEMS.getKey(result.getItem())), "Glass sword must craft before meeting the rabbit");

            helper.assertTrue(SevenCursesWatch.tryForceEquip(owner, new ItemStack(WonderlandItems.RABBIT_CHARM.get())),
                    "Watch must equip");
            CompanionVessel.record(owner).setProgressMask(SevenCursesWatch.Stage.NAGA.bit());
            var rabbit = CompanionVessel.manifest(owner, Vec3.atBottomCenterOf(center.east(2)));
            helper.assertTrue(rabbit != null && SevenCursesWatch.isOneHpActive(owner), "Expected active Naga reversal");
            owner.setShiftKeyDown(true);
            for (var weapon : List.of(TFItems.GLASS_SWORD, TFItems.TRIPLE_BOW, TFItems.LIFEDRAIN_SCEPTER,
                    TFItems.FORTIFICATION_SCEPTER)) {
                owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(weapon.get()));
                var event = new PlayerInteractEvent.EntityInteract(owner, InteractionHand.MAIN_HAND, rabbit);
                MinecraftForge.EVENT_BUS.post(event);
                helper.assertTrue(!event.isCanceled() && owner.getMainHandItem().is(weapon.get()),
                        "Rabbit must leave weapon alone: " + weapon.getId());
            }
            for (var relic : List.of(TFItems.EXPERIMENT_115, TFItems.PHANTOM_HELMET, TFItems.PHANTOM_CHESTPLATE,
                    TFItems.CHARM_OF_LIFE_1, TFItems.CHARM_OF_LIFE_2)) {
                owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(relic.get()));
                MinecraftForge.EVENT_BUS.post(new PlayerInteractEvent.EntityInteract(owner, InteractionHand.MAIN_HAND, rabbit));
                var expected = new ResourceLocation(TwilightWonderland.MOD_ID, "altered_" + relic.getId().getPath());
                helper.assertTrue(expected.equals(ForgeRegistries.ITEMS.getKey(owner.getMainHandItem().getItem())),
                        "Missing rabbit conversion: " + relic.getId());
            }
            helper.succeed();
        } finally {
            MinecraftForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedOutEvent(owner));
            clearPlatform(level, center);
        }
    }

    @GameTest(template = "empty", timeoutTicks = 120)
    public static void companionCuriosMirrorStrategiesAndPocketWatchTeleportWork(GameTestHelper helper) {
        BlockPos center = preparePlatform(helper);
        ServerLevel level = helper.getLevel();
        CompanionTestPlayer owner = createPlayer(level, center);
        owner.setGameMode(GameType.SURVIVAL);

        var watch = WonderlandItems.RABBIT_POCKET_WATCH.get();
        var recipe = (CraftingRecipe) level.getRecipeManager().byKey(
                new ResourceLocation(TwilightWonderland.MOD_ID, "rabbit_pocket_watch")).orElseThrow();
        var craftingMenu = new CraftingMenu(1, owner.getInventory(), ContainerLevelAccess.create(level, center));
        owner.containerMenu = craftingMenu;
        var craftGrid = (CraftingContainer) craftingMenu.getSlot(1).container;
        craftGrid.setItem(1, new ItemStack(Items.GOLD_INGOT));
        craftGrid.setItem(3, new ItemStack(Items.AMETHYST_SHARD));
        craftGrid.setItem(4, new ItemStack(Items.CLOCK));
        craftGrid.setItem(5, new ItemStack(Items.AMETHYST_SHARD));
        craftGrid.setItem(7, new ItemStack(Items.GOLD_INGOT));

        ItemStack charm = new ItemStack(WonderlandItems.RABBIT_CHARM.get());
        owner.setItemInHand(InteractionHand.MAIN_HAND, charm);
        helper.assertTrue(!recipe.matches(craftGrid, level) && craftingMenu.getSlot(0).getItem().isEmpty(),
                "Holding an unequipped contract must not unlock crafting");
        helper.assertTrue(SevenCursesWatch.tryForceEquip(owner, charm), "Watch equips cleanly");
        helper.assertTrue(owner.getInventory().countItem(watch) == 1, "Signing grants exactly one command watch");
        helper.assertTrue(!CompanionVessel.hasUnlockedPocketWatch(owner), "Signing does not unlock precision landing");
        helper.assertTrue(recipe.matches(craftGrid, level) && craftingMenu.getSlot(0).getItem().is(watch),
                "An equipped contract unlocks replacement crafting and refreshes an already open grid");
        WonderlandCompanion companion = CompanionVessel.manifest(owner, Vec3.atBottomCenterOf(center.above()));
        helper.assertTrue(companion != null, "Companion manifests cleanly");

        // 2. Verify Curios slots on White Rabbit mirror Player's Curios slots identically
        var playerSlots = top.theillusivec4.curios.api.CuriosApi.getEntitySlots(owner);
        var rabbitSlots = top.theillusivec4.curios.api.CuriosApi.getEntitySlots(companion);
        helper.assertTrue(!playerSlots.isEmpty(), "Player must have registered Curios slots");
        helper.assertTrue(playerSlots.keySet().equals(rabbitSlots.keySet()),
                "White Rabbit Curios slots must match Player Curios slots identically");

        // 3. Equip armor + Curio + strategy + combat style, recall, and verify full persistence on re-manifest
        companion.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, new ItemStack(Items.DIAMOND_HELMET));
        companion.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, new ItemStack(Items.BOW));
        top.theillusivec4.curios.api.CuriosApi.getCuriosInventory(companion).ifPresent(inv ->
                inv.getStacksHandler("necklace").ifPresent(h ->
                        h.getStacks().setStackInSlot(0, new ItemStack(WonderlandItems.MUSHROOM_CHARM.get()))));
        CompanionVessel.setTargetStrategy(owner, CompanionTargetStrategy.FOCUS_BOSS);
        CompanionVessel.setCombatStyle(owner, CompanionCombatStyle.RANGED);
        CompanionVessel.recall(owner, true);

        WonderlandCompanion reloaded = CompanionVessel.manifest(owner, Vec3.atBottomCenterOf(center.above()));
        helper.assertTrue(reloaded != null, "Companion re-manifests cleanly");
        helper.assertTrue(reloaded.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD).is(Items.DIAMOND_HELMET),
                "Equipped helmet persists across recall");
        helper.assertTrue(reloaded.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND).is(Items.BOW),
                "Equipped weapon persists across recall");
        boolean curioPersisted = top.theillusivec4.curios.api.CuriosApi.getCuriosInventory(reloaded)
                .map(inv -> inv.isEquipped(WonderlandItems.MUSHROOM_CHARM.get()))
                .orElse(false);
        helper.assertTrue(curioPersisted, "Equipped Curio persists across recall");
        helper.assertTrue(reloaded.targetStrategy() == CompanionTargetStrategy.FOCUS_BOSS,
                "Target strategy persists across recall");
        helper.assertTrue(reloaded.combatStyle() == CompanionCombatStyle.RANGED,
                "Combat style persists across recall");

        // Verify calibration opens landing, but crossing it through mark reversal never grants a second watch.
        BlockPos feet = center.offset(2, 0, 1);
        Vec3 safeTarget = CompanionVessel.findSafeSpotNearTarget(level, Vec3.atBottomCenterOf(feet.above())).orElseThrow();
        helper.assertTrue(safeTarget.equals(Vec3.atBottomCenterOf(feet)), "Preview must snap to the available landing");
        owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(watch));
        Vec3 oldPosition = reloaded.position();
        helper.assertTrue(!CompanionVessel.teleportWithWatch(owner, safeTarget), "The starter watch cannot teleport before calibration");
        owner.setGameMode(GameType.CREATIVE);
        helper.assertTrue(!CompanionVessel.teleportWithWatch(owner, safeTarget) && reloaded.position().equals(oldPosition),
                "Creative and an already manifested rabbit do not bypass calibration");
        owner.setGameMode(GameType.SURVIVAL);
        owner.getInventory().clearContent();
        helper.assertTrue(recipe.matches(craftGrid, level), "An equipped contract allows replacing a lost command watch");

        CompanionRecord rec = CompanionVessel.record(owner);
        rec.setBond(WonderlandConfig.COMPANION_TELEPORT_WATCH_BOND.get() - 6);
        SevenCursesWatch.announceReversals(owner, SevenCursesWatch.Stage.LICH.bit());
        helper.assertTrue(CompanionVessel.hasUnlockedPocketWatch(owner), "The calibration threshold unlocks landing");
        helper.assertTrue(owner.getInventory().countItem(watch) == 0, "A mark reversal must not grant a watch");
        rec.setBond(0);
        CompanionVessel.commitChanges(owner);
        helper.assertTrue(CompanionVessel.hasUnlockedPocketWatch(owner), "The landing unlock survives a calibration decrease");
        helper.assertTrue(!CompanionVessel.teleportWithWatch(owner, safeTarget), "Teleport still requires a held watch");
        owner.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(watch));

        helper.assertTrue(!CompanionVessel.teleportWithWatch(owner, new Vec3(Double.NaN, safeTarget.y, safeTarget.z))
                        && !CompanionVessel.teleportWithWatch(owner, new Vec3(safeTarget.x, Double.POSITIVE_INFINITY, safeTarget.z)),
                "Non-finite destinations are rejected");
        helper.assertTrue(!CompanionVessel.teleportWithWatch(owner, safeTarget.add(40, 0, 0)), "An out-of-range landing fails");
        level.setBlockAndUpdate(feet.below(), Blocks.MAGMA_BLOCK.defaultBlockState());
        helper.assertTrue(!CompanionVessel.teleportWithWatch(owner, safeTarget) && reloaded.position().equals(oldPosition),
                "An unsafe landing must fail without moving the rabbit");
        level.setBlockAndUpdate(feet.below(), Blocks.STONE.defaultBlockState());
        helper.assertTrue(!owner.getCooldowns().isOnCooldown(watch), "Failed requests must not start the cooldown");
        helper.assertTrue(CompanionVessel.teleportWithWatch(owner, safeTarget),
                "Pocket Watch teleport must succeed on valid ground with an offhand watch");
        helper.assertTrue(reloaded.position().equals(safeTarget), "White Rabbit must land at the exact preview coordinate");
        helper.assertTrue(reloaded.activeAnchorPos() != null,
                "Pocket Watch teleport must anchor White Rabbit tactically at destination");
        Vec3 secondTarget = Vec3.atBottomCenterOf(center.offset(2, 0, -1));
        helper.assertTrue(!CompanionVessel.teleportWithWatch(owner, secondTarget) && reloaded.position().equals(safeTarget),
                "A second landing must wait for the cooldown");
        for (int i = 0; i < RabbitPocketWatchItem.COOLDOWN_TICKS; i++) owner.getCooldowns().tick();
        helper.assertTrue(CompanionVessel.teleportWithWatch(owner, secondTarget), "A valid landing works again after cooldown");

        owner.containerMenu = owner.inventoryMenu;
        CompanionVessel.recall(owner, true);
        MinecraftForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedOutEvent(owner));
        clearPlatform(level, center);
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void oldContractReceivesOneWatchOnLoginAndGrantSurvivesReload(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        CompanionTestPlayer oldOwner = createPlayer(level, helper.absolutePos(new BlockPos(4, 3, 4)));
        var curios = top.theillusivec4.curios.api.CuriosApi.getCuriosInventory(oldOwner).resolve().orElseThrow();
        if (curios.getCurios().isEmpty()) curios.reset();
        curios.getStacksHandler(SevenCursesWatch.SLOT_CHARM).orElseThrow().getStacks()
                .setStackInSlot(0, new ItemStack(WonderlandItems.RABBIT_CHARM.get()));
        var watch = WonderlandItems.RABBIT_POCKET_WATCH.get();
        helper.assertTrue(SevenCursesWatch.isEquipped(oldOwner) && oldOwner.getInventory().countItem(watch) == 0,
                "The old save starts with an actual contract and no watch");
        CompanionVessel.record(oldOwner);
        CompoundTag oldSave = oldOwner.saveWithoutId(new CompoundTag());
        CompoundTag oldRecord = oldSave.getCompound("ForgeData").getCompound(TwilightWonderland.MOD_ID)
                .getCompound(CompanionVessel.VESSEL_TAG);
        oldRecord.remove("CommandWatchGranted");
        oldRecord.remove("TeleportWatchUnlocked");
        oldRecord.putBoolean("TeleportWatchGranted", false);
        CompanionVessel.logout(new PlayerEvent.PlayerLoggedOutEvent(oldOwner));

        CompanionTestPlayer migrated = new CompanionTestPlayer(level, oldOwner.getGameProfile());
        migrated.load(oldSave);
        CompanionVessel.login(new PlayerEvent.PlayerLoggedInEvent(migrated));
        helper.assertTrue(migrated.getInventory().countItem(watch) == 1
                        && !CompanionVessel.hasUnlockedPocketWatch(migrated),
                "Login migrates an old contract once without unlocking landing");
        CompanionRecord rec = CompanionVessel.record(migrated);
        rec.setBond(WonderlandConfig.COMPANION_TELEPORT_WATCH_BOND.get());
        CompanionVessel.commitChanges(migrated);
        rec.setBond(0);
        migrated.getInventory().clearContent();
        CompanionVessel.logout(new PlayerEvent.PlayerLoggedOutEvent(migrated));

        CompanionTestPlayer rejoined = new CompanionTestPlayer(level, oldOwner.getGameProfile());
        rejoined.load(migrated.saveWithoutId(new CompoundTag()));
        CompanionVessel.login(new PlayerEvent.PlayerLoggedInEvent(rejoined));
        helper.assertTrue(SevenCursesWatch.isEquipped(rejoined) && rejoined.getInventory().countItem(watch) == 0,
                "Repeated login after losing the watch cannot issue another gift");
        helper.assertTrue(CompanionVessel.hasUnlockedPocketWatch(rejoined), "The durable landing unlock survived reload");
        top.theillusivec4.curios.api.CuriosApi.getCuriosInventory(rejoined).resolve().orElseThrow()
                .getStacksHandler(SevenCursesWatch.SLOT_CHARM).orElseThrow().getStacks().setStackInSlot(0, ItemStack.EMPTY);
        helper.assertTrue(!SevenCursesWatch.isEquipped(rejoined) && CompanionVessel.canCraftPocketWatch(rejoined),
                "The earned landing unlock independently preserves replacement crafting");
        CompanionVessel.logout(new PlayerEvent.PlayerLoggedOutEvent(rejoined));
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void killingTheMessengerOutlastsLogoutDeathAndBorrowedWatches(GameTestHelper helper) {
        var level = helper.getLevel().getServer().getLevel(WonderlandLevels.KEY);
        var owner = createPlayer(level, new BlockPos(80, 200, 80));
        owner.setGameMode(GameType.SURVIVAL);
        var charm = WonderlandItems.RABBIT_CHARM.get();
        var slots = CuriosApi.getCuriosInventory(owner).resolve().orElseThrow()
                .getStacksHandler("charm").orElseThrow().getStacks();
        slots.setStackInSlot(0, charm.getDefaultInstance());
        var tick = new TickEvent.PlayerTickEvent(TickEvent.Phase.END, owner);
        RuleFortyTwo.tick(tick);
        slots.setStackInSlot(0, ItemStack.EMPTY);
        for (int i = 0; i < 10; i++) RuleFortyTwo.tick(tick);
        helper.assertTrue(owner.getAbsorptionAmount() > 400000, "Expected an outstanding Rule 42 loan");

        var messenger = MessengerEntities.RABBIT.get().create(level);
        messenger.moveTo(owner.position().add(0, 0, 2));
        messenger.bind(owner);
        messenger.hurt(level.damageSources().playerAttack(owner), 100);
        messenger.discard();
        for (int i = 0; i < 220; i++) RuleFortyTwo.tick(tick);
        helper.assertTrue(slots.getStackInSlot(0).isEmpty() && owner.getAbsorptionAmount() == 0
                        && !RuleFortyTwo.signedOff(owner), "Death settles the loan without a replacement or handover");
        helper.assertTrue(!owner.getInventory().hasAnyMatching(s -> s.is(charm)), "No late inventory payout");

        CompoundTag save = owner.saveWithoutId(new CompoundTag());
        MinecraftForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedOutEvent(owner));
        var loaded = new CompanionTestPlayer(level, owner.getGameProfile());
        loaded.load(save);
        var respawn = new CompanionTestPlayer(level, owner.getGameProfile());
        MinecraftForge.EVENT_BUS.post(new PlayerEvent.Clone(respawn, loaded, true));
        var stack = charm.getDefaultInstance();
        var slot = new SlotContext("charm", respawn, 0, false, true);
        helper.assertTrue(MessengerEncounters.delivered(respawn) && CompanionVessel.record(respawn).whiteRabbitSlain()
                        && !MessengerEncounters.claimDelivery(respawn), "Save/load and respawn preserve the outcome");
        helper.assertTrue(!SevenCursesWatch.tryForceEquip(respawn, stack) && stack.getCount() == 1
                        && !((RabbitCharmItem) charm).canEquip(slot, stack), "Neither Curios nor auto-equip may bind a traded charm");
        respawn.setGameMode(GameType.CREATIVE);
        CompanionVessel.setRabbitBodyDirectly(respawn, true);
        CompanionVessel.shatterWatchIntoFuture(respawn, false);
        helper.assertTrue(!CompanionVessel.isEmbodiedAsRabbit(respawn) && !CompanionVessel.record(respawn).rewinding()
                        && !CompanionVessel.canCraftPocketWatch(respawn) && CompanionVessel.manifest(respawn, null) == null,
                "Creative, embodiment, rewind and the pocket watch cannot restore a dead messenger");
        respawn.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(WonderlandItems.MORROW_KEY.get()));
        helper.assertTrue(!dev.twilightwonderland.morrow.MorrowTravel.enterWithKey(respawn, InteractionHand.MAIN_HAND),
                "A previously owned Morrow key cannot reopen the severed route");
        MinecraftForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedOutEvent(respawn));
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void legacyPendingLatchIsConsumedWithoutRebinding(GameTestHelper helper) {
        var owner = createPlayer(helper.getLevel(), helper.absolutePos(new BlockPos(4, 3, 4)));
        var root = owner.getPersistentData().getCompound(TwilightWonderland.MOD_ID);
        root.putLong("rabbitParasiteLatchAt", 1L);
        owner.getPersistentData().put(TwilightWonderland.MOD_ID, root);
        MessengerEncounters.login(new PlayerEvent.PlayerLoggedInEvent(owner));
        helper.assertTrue(!root.contains("rabbitParasiteLatchAt") && MessengerEncounters.delivered(owner)
                        && CompanionVessel.record(owner).whiteRabbitSlain() && !SevenCursesWatch.isEquipped(owner),
                "An unfinished legacy kill cannot pay out on login");
        CompanionVessel.forgetRecord(owner);
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void absentCompanionTimersSurviveSaveLogoutAndClone(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        CompanionTestPlayer owner = createPlayer(level, helper.absolutePos(new BlockPos(4, 3, 4)));
        CompanionRecord rec = CompanionVessel.record(owner);
        rec.triggerRewind(12000);
        rec.applySedation(600, false);
        rec.startPhaseInvulnerability(2);
        rec.setSyncBoostTicks(90);
        CompanionVessel.commitChanges(owner);
        PlayerSen.set(owner, 37);
        PlayerScaleSystem.data(owner).cooldownTicks = 50;

        tickPlayerState(owner, 7);
        helper.assertTrue(rec.rewindTicks() == 11993 && rec.sedationTicks() == 593 && !rec.phaseInvulnerable(),
                "One pipeline advances each timer once per tick");
        helper.assertTrue(!owner.isInvisible(), "Phase expiration clears invisibility in the same tick");
        helper.assertTrue(CompanionVessel.active(owner) == null, "Timers are tested without a summoned entity");
        int packetsBeforeSave = owner.packets.size();
        CompoundTag saved = owner.saveWithoutId(new CompoundTag());
        helper.assertTrue(owner.packets.size() == packetsBeforeSave, "Serializing a player must not publish packets");
        CompoundTag savedRoot = saved.getCompound("ForgeData").getCompound(TwilightWonderland.MOD_ID);
        CompanionRecord savedRec = CompanionRecord.load(savedRoot.getCompound(CompanionVessel.VESSEL_TAG));
        helper.assertTrue(savedRec.rewindTicks() == 11993 && savedRec.sedationTicks() == 593
                && savedRec.syncBoostTicks() == 83 && !savedRec.phaseInvulnerable(),
                "Entity serialization includes the latest cache before ForgeData is copied");
        helper.assertTrue(savedRoot.getCompound(PlayerScaleSystem.SCALE_TAG).getInt("Cooldown") == 43,
                "Scale timers share the serialization boundary");

        tickPlayerState(owner, 3);
        MinecraftForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedOutEvent(owner));
        CompanionTestPlayer rejoined = new CompanionTestPlayer(level, owner.getGameProfile());
        rejoined.load(owner.saveWithoutId(new CompoundTag()));
        CompanionRecord resumed = CompanionVessel.record(rejoined);
        helper.assertTrue(resumed.rewindTicks() == 11990 && resumed.sedationTicks() == 590
                && !resumed.phaseInvulnerable(), "Logout preserves elapsed time and does not revive expired protection");

        tickPlayerState(rejoined, 4);
        CompanionTestPlayer clone = new CompanionTestPlayer(level, owner.getGameProfile());
        // Both objects can exist during Forge cloning; they must never share a mutable cache entry.
        helper.assertTrue(CompanionVessel.record(clone) != resumed, "Records belong to a player instance, not only its UUID");
        MinecraftForge.EVENT_BUS.post(new PlayerEvent.Clone(clone, rejoined, true));
        CompanionRecord cloned = CompanionVessel.record(clone);
        helper.assertTrue(cloned != resumed && cloned.rewindTicks() == 11986 && cloned.sedationTicks() == 586,
                "Clone flushes the old instance before copying its data");
        helper.assertTrue(PlayerSen.get(clone) == 37 && PlayerScaleSystem.data(clone).cooldownTicks == 36,
                "Shared state inheritance does not depend on a SEN subscriber");
        cloned.satchel().setItem(0, new ItemStack(Items.DIAMOND, 2));
        helper.assertTrue(CompanionRecord.load(clone.getPersistentData().getCompound(TwilightWonderland.MOD_ID)
                        .getCompound(CompanionVessel.VESSEL_TAG)).satchel().getItem(0).getCount() == 2,
                "Cloned container listeners persist to the new player");
        helper.assertTrue(resumed.satchel().getItem(0).isEmpty(), "Clone containers do not alias the old player");
        MinecraftForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedOutEvent(clone));
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void loadingProtectedHealthDoesNotActLikeDamage(GameTestHelper helper) {
        CompanionTestPlayer owner = createPlayer(helper.getLevel(), helper.absolutePos(new BlockPos(4, 3, 4)));
        owner.setHealth(4.0F);
        CompanionRecord rec = CompanionVessel.record(owner);
        rec.startPhaseInvulnerability(80);
        CompoundTag saved = owner.saveWithoutId(new CompoundTag());
        CompanionTestPlayer loaded = new CompanionTestPlayer(helper.getLevel(), owner.getGameProfile());
        loaded.load(saved);
        helper.assertTrue(loaded.getHealth() == 4.0F && CompanionVessel.record(loaded).phaseInvulnTicks() == 80,
                "Loading protected health replaces constructor defaults without blocking the saved value");
        loaded.setHealth(1.0F);
        helper.assertTrue(loaded.getHealth() == 4.0F, "Health protection resumes immediately after loading");
        MinecraftForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedOutEvent(owner));
        MinecraftForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedOutEvent(loaded));
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void saveCapturesLiveCompanionWithoutPublishing(GameTestHelper helper) {
        BlockPos center = preparePlatform(helper);
        ServerLevel level = helper.getLevel();
        CompanionTestPlayer owner = createPlayer(level, center);
        WonderlandCompanion companion = CompanionVessel.manifest(owner, null);
        helper.assertTrue(companion != null, "Companion manifests for saving");
        companion.setHealth(13.0F);
        companion.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, new ItemStack(Items.IRON_SWORD));
        int before = owner.packets.size();
        CompoundTag saved = owner.saveWithoutId(new CompoundTag());
        CompanionRecord snapshot = CompanionRecord.load(saved.getCompound("ForgeData")
                .getCompound(TwilightWonderland.MOD_ID).getCompound(CompanionVessel.VESSEL_TAG));
        helper.assertTrue(snapshot.health() == 13.0F, "Save captures live health without a periodic tick");
        helper.assertTrue(snapshot.equipment().getItem(CompanionRecord.equipmentSlotIndex(
                        net.minecraft.world.entity.EquipmentSlot.MAINHAND)).is(Items.IRON_SWORD),
                "Save captures newly equipped items");
        helper.assertTrue(owner.packets.size() == before, "Snapshot does not send unlock or mirror updates");
        CompanionVessel.recall(owner, true);
        MinecraftForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedOutEvent(owner));
        clearPlatform(level, center);
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void lastSpecialFoodHealsAsMuchAsAFullStack(GameTestHelper helper) {
        BlockPos center = preparePlatform(helper);
        ServerLevel level = helper.getLevel();
        CompanionTestPlayer owner = createPlayer(level, center);
        owner.setGameMode(GameType.SURVIVAL);
        WonderlandCompanion companion = CompanionVessel.manifest(owner, null);
        helper.assertTrue(companion != null, "Companion manifests for feeding");
        for (int count : new int[]{1, 2}) {
            companion.setHealth(10.0F);
            ItemStack food = new ItemStack(Items.GOLDEN_CARROT, count);
            CompanionSync.feedCareItem(owner, companion, food);
            helper.assertTrue(companion.getHealth() == 20.0F, "Special food heals 10 HP even when the stack becomes empty");
            helper.assertTrue(food.getCount() == count - 1, "Feeding consumes exactly one item");
        }
        CompanionVessel.recall(owner, true);
        MinecraftForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedOutEvent(owner));
        clearPlatform(level, center);
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void directPlayerDeathUsesForgeEventAndProtectionExpires(GameTestHelper helper) {
        CompanionTestPlayer owner = createPlayer(helper.getLevel(), helper.absolutePos(new BlockPos(4, 3, 4)));
        owner.setGameMode(GameType.SURVIVAL);
        helper.assertTrue(SevenCursesWatch.tryForceEquip(owner, new ItemStack(WonderlandItems.RABBIT_CHARM.get())),
                "Watch equips for direct-death test");
        CompanionRecord rec = CompanionVessel.record(owner);
        rec.setProgressMask(SevenCursesWatch.Stage.HIGHLANDS.bit());
        CompanionVessel.commitChanges(owner);
        owner.setHealth(0.0F);
        owner.die(owner.damageSources().generic());
        helper.assertTrue(owner.isAlive() && rec.phaseInvulnerable() && rec.rewinding(),
                "ServerPlayer.die is protected by its actual Forge death event");
        float protectedHealth = owner.getHealth();
        owner.setHealth(0.0F);
        helper.assertTrue(owner.getHealth() == protectedHealth, "Direct health writes cannot lower health during phase");
        owner.die(owner.damageSources().generic());
        helper.assertTrue(owner.isAlive(), "Repeated direct death cannot consume another revival");
        tickPlayerState(owner, rec.phaseInvulnTicks());
        helper.assertTrue(!rec.phaseInvulnerable() && !owner.isInvisible(), "Protection and its visual end together");
        owner.setHealth(0.0F);
        owner.die(owner.damageSources().generic());
        helper.assertTrue(!owner.isAlive(), "Death is allowed after phase protection ends");
        MinecraftForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedOutEvent(owner));
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void nonCombatInteractionsSitFollowFlowerPatAndDialogueActionsWork(GameTestHelper helper) {
        BlockPos center = preparePlatform(helper);
        ServerLevel level = helper.getLevel();
        CompanionTestPlayer owner = createPlayer(level, center);
        owner.setGameMode(GameType.SURVIVAL);
        helper.assertTrue(SevenCursesWatch.tryForceEquip(owner, new ItemStack(WonderlandItems.RABBIT_CHARM.get())),
                "Watch equips cleanly");

        WonderlandCompanion companion = CompanionVessel.manifest(owner, Vec3.atBottomCenterOf(center.offset(1, 0, 0)));
        helper.assertTrue(companion != null, "Companion manifests cleanly");

        // 1. Shift + Right-Click toggles Sit/Follow while remembering her prior active duty (GUARD)
        CompanionVessel.setTask(owner, CompanionTasks.GUARD, null);
        owner.setShiftKeyDown(true);
        owner.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        companion.interact(owner, InteractionHand.MAIN_HAND);
        helper.assertTrue(companion.isAlive() && companion.seated() && CompanionVessel.active(owner) == companion,
                "Shift+Right-Click must seat the companion instead of despawning her");
        companion.interact(owner, InteractionHand.MAIN_HAND);
        helper.assertTrue(!companion.seated() && companion.currentTask() == CompanionTasks.GUARD,
                "Second Shift+Right-Click must stand her back up into her remembered GUARD duty");
        owner.setShiftKeyDown(false);

        // 2. Right-clicking with a flower pats her directly without needing to punch her
        owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.POPPY));
        companion.interact(owner, InteractionHand.MAIN_HAND);
        helper.assertTrue(companion.patTicks() > 0, "Right-clicking with a flower must trigger pat reaction");

        // 3. One-click treat feeding via dialogue action finds snacks in inventory even when hands are empty
        owner.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        owner.getInventory().setItem(10, new ItemStack(Items.COOKIE, 2));
        int bondBefore = CompanionVessel.record(owner).bond();
        CompanionSync.handleDialogueRequest(owner, CompanionNetwork.DialogueAction.FEED_TREAT);
        helper.assertTrue(owner.getInventory().getItem(10).getCount() == 1
                        && CompanionVessel.record(owner).bond() > bondBefore
                        && companion.happyTicks() > 0,
                "Dialogue FEED_TREAT must pull a treat from inventory, heal/boost bond, and trigger happy animation");

        // 4. Dialogue topics keep her focused & speaking without crashing or duplicating chat
        CompanionSync.handleDialogueRequest(owner, CompanionNetwork.DialogueAction.SMALL_TALK);
        CompanionSync.handleDialogueRequest(owner, CompanionNetwork.DialogueAction.ASK_ALICE);
        CompanionSync.handleDialogueRequest(owner, CompanionNetwork.DialogueAction.TOGGLE_SIT);
        helper.assertTrue(companion.seated(), "Dialogue TOGGLE_SIT must seat the companion");

        CompanionVessel.recall(owner, true);
        MinecraftForge.EVENT_BUS.post(new PlayerEvent.PlayerLoggedOutEvent(owner));
        clearPlatform(level, center);
        helper.succeed();
    }

    private static void tickPlayerState(CompanionTestPlayer player, int ticks) {
        for (int i = 0; i < ticks; i++) {
            player.tickCount++;
            MinecraftForge.EVENT_BUS.post(new TickEvent.PlayerTickEvent(TickEvent.Phase.END, player));
        }
    }

    private static final class CompanionTestPlayer extends ServerPlayer {
        final List<Component> messages = new ArrayList<>();
        final List<Packet<?>> packets = new ArrayList<>();

        private CompanionTestPlayer(ServerLevel level) {
            this(level, new GameProfile(UUID.randomUUID(), "CompanionFixture"));
        }

        private CompanionTestPlayer(ServerLevel level, GameProfile profile) {
            super(level.getServer(), level, profile);
            connection = new ServerGamePacketListenerImpl(level.getServer(), new Connection(PacketFlow.SERVERBOUND), this) {
                @Override public void send(Packet<?> packet, PacketSendListener listener) { packets.add(packet); }
                @Override public void disconnect(Component reason) {}
            };
        }

        @Override public boolean hasDisconnected() { return false; }

        @Override
        public void sendSystemMessage(Component component) {
            messages.add(component);
        }
    }
}
