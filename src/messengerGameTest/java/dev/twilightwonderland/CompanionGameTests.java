package dev.twilightwonderland;

import com.mojang.authlib.GameProfile;
import dev.twilightwonderland.companion.*;
import dev.twilightwonderland.isolation.ForkLevel;
import dev.twilightwonderland.isolation.IsolationArea;
import dev.twilightwonderland.isolation.IsolationService;
import dev.twilightwonderland.item.RabbitCharmItem;
import dev.twilightwonderland.item.WonderlandItems;
import dev.twilightwonderland.narrative.WonderlandArchiveBooks;
import dev.twilightwonderland.sen.PlayerSen;
import net.minecraft.advancements.Advancement;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import top.theillusivec4.curios.api.SlotContext;
import top.theillusivec4.curios.api.type.capability.ICurio;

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

        // 2. Put valuables in her 9-slot satchel and cycle tasks through STAY (seated)
        CompanionVessel.satchel(owner).setItem(2, new ItemStack(Items.DIAMOND, 5));
        CompanionVessel.saveRecord(owner);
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
        helper.assertTrue(!owner.messages.isEmpty(),
                "Guide task must warn owner when region is marked resetPending for chunk overwrite");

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
        service.closeFork(fork);
        for (BlockPos p : BlockPos.betweenClosed(origin.offset(-4, -1, -4), origin.offset(4, 3, 4))) {
            forest.setBlock(p, Blocks.AIR.defaultBlockState(), 3);
        }
        clearPlatform(activeLevel, center);
        helper.succeed();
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

        // 2. Verify initial Lich MaxHP curse (-20%) reverses to blessing (+25%) when Twilight Forest advancement is earned
        var cursedMods = item.getAttributeModifiers(survivalCtx, UUID.randomUUID(), equipped);
        double initialHealthMod = cursedMods.get(Attributes.MAX_HEALTH).iterator().next().getAmount();
        helper.assertTrue(initialHealthMod < 0, "Unbeaten Lich stage must impose negative MaxHP curse");

        Advancement lichAdv = level.getServer().getAdvancements()
                .getAdvancement(new ResourceLocation("twilightforest", "progress_lich"));
        helper.assertTrue(lichAdv != null, "Twilight Forest progress_lich advancement must exist");
        var lichProgress = owner.getAdvancements().getOrStartProgress(lichAdv);
        for (String criterion : lichAdv.getCriteria().keySet()) {
            lichProgress.grantProgress(criterion);
        }
        int unlocked = SevenCursesWatch.refreshProgressMask(owner);
        helper.assertTrue((unlocked & SevenCursesWatch.Stage.LICH.bit()) != 0,
                "Earning progress_lich must unlock Stage II reversal bit");

        ItemStack syncedEquipped = SevenCursesWatch.findEquipped(owner).orElseThrow().stack();
        var blessedMods = item.getAttributeModifiers(survivalCtx, UUID.randomUUID(), syncedEquipped);
        double reversedHealthMod = blessedMods.get(Attributes.MAX_HEALTH).iterator().next().getAmount();
        helper.assertTrue(reversedHealthMod > 0, "Defeating Lich must invert MaxHP curse into positive blessing");

        // 3. Companion fatal damage mutates watch into 10-minute '去往未来的白兔' & triggers Future Leak until sealed
        WonderlandCompanion companion = CompanionVessel.manifest(owner, null);
        helper.assertTrue(companion != null, "Companion manifests before fatal hit");
        Zombie killer = EntityType.ZOMBIE.create(level);
        killer.setPos(companion.position());
        companion.hurt(level.damageSources().mobAttack(killer), 500.0F);
        killer.discard();

        ItemStack mutatedWatch = SevenCursesWatch.findEquipped(owner).orElseThrow().stack();
        helper.assertTrue(RabbitCharmItem.isFutureState(mutatedWatch),
                "Equipped watch must mutate into Eldritch Future Rabbit state");
        helper.assertTrue(CompanionVessel.record(owner).rewindTicks() == 12000,
                "Default Future Rabbit mutation lasts 10 minutes (12000 ticks)");

        int senBefore = PlayerSen.get(owner);
        helper.assertTrue(CompanionVessel.tryApplyFutureLeakPulse(owner), "Unsealed Future Leak should pulse");
        helper.assertTrue(PlayerSen.get(owner) == senBefore - 3 && owner.hasEffect(MobEffects.DARKNESS),
                "Future Leak pulse drains SEN and applies brief Darkness");

        // 4. After 10 minutes elapse, reunion triggers dialogue & sealing permanently disables Future Leak
        CompanionRecord rec = CompanionVessel.record(owner);
        rec.clearRewind();
        CompanionVessel.saveRecord(owner);
        helper.assertTrue(!RabbitCharmItem.isFutureState(SevenCursesWatch.findEquipped(owner).orElseThrow().stack()),
                "Watch reverts to normal '停在零时的白兔' after timer completes");

        owner.messages.clear();
        WonderlandCompanion reunited = CompanionVessel.manifest(owner, null);
        helper.assertTrue(reunited != null && !owner.messages.isEmpty(),
                "Next encounter with White Rabbit must offer Future Leak seal dialogue");
        helper.assertTrue(CompanionVessel.setFutureLeakSealed(owner, true),
                "Player can seal the Future Leak after witnessing the incident");

        // Subsequent mutation still shows Eldritch icon, but Future Leak pulses are suppressed
        Zombie secondKiller = EntityType.ZOMBIE.create(level);
        secondKiller.setPos(reunited.position());
        reunited.hurt(level.damageSources().mobAttack(secondKiller), 500.0F);
        secondKiller.discard();
        helper.assertTrue(RabbitCharmItem.isFutureState(SevenCursesWatch.findEquipped(owner).orElseThrow().stack()),
                "Eldritch icon mutation still triggers on death");
        helper.assertTrue(!CompanionVessel.tryApplyFutureLeakPulse(owner),
                "Sealed watch must never trigger Future Leak side-effects again");

        rec.clearRewind();
        CompanionVessel.recall(owner, true);
        clearPlatform(level, center);
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void archiveFoliosTeaFeedingAndZeroHourIntimacyDeepenCovenant(GameTestHelper helper) {
        BlockPos center = preparePlatform(helper);
        ServerLevel level = helper.getLevel();
        CompanionTestPlayer owner = createPlayer(level, center);
        PlayerSen.set(owner, 12);

        WonderlandCompanion companion = CompanionVessel.manifest(owner, null);
        helper.assertTrue(companion != null, "Companion manifests for Covenant test");
        CompanionRecord rec = CompanionVessel.record(owner);
        helper.assertTrue(rec.covenantLevel() == 0, "Initial Covenant level starts at 0");

        // 1. Present a Fairytale Folio: archives without consuming the book and raises bond
        ItemStack folioStack = WonderlandArchiveBooks.create(WonderlandArchiveBooks.Folio.LOOKING_GLASS);
        owner.setItemInHand(InteractionHand.MAIN_HAND, folioStack);
        companion.interact(owner, InteractionHand.MAIN_HAND);
        helper.assertTrue(rec.hasFolio(WonderlandArchiveBooks.Folio.LOOKING_GLASS),
                "Showing Looking-Glass folio records it in archive");
        helper.assertTrue(folioStack.getCount() == 1, "Presenting a folio must not consume the player's book");
        helper.assertTrue(rec.bond() == 12, "New folio grants +12 bond");

        // 2. Full-HP tea feeding grants bond once and prevents accidental spam-consumption
        ItemStack sweets = new ItemStack(WonderlandItems.EAT_ME.get(), 3);
        owner.setItemInHand(InteractionHand.MAIN_HAND, sweets);
        companion.interact(owner, InteractionHand.MAIN_HAND);
        helper.assertTrue(sweets.getCount() == 2 && rec.covenantLevel() >= 1,
                "Feeding Eat Me at full HP consumes 1 item and crosses Covenant Lv.1");
        companion.interact(owner, InteractionHand.MAIN_HAND);
        helper.assertTrue(sweets.getCount() == 2,
                "Immediate second click during savoring cooldown must not waste player's food");

        // 3. Advance to Covenant Lv.3 and trigger Zero-Hour Embrace at low SEN
        rec.setBond(CompanionRecord.COVENANT_LV3_BOND);
        CompanionVessel.saveRecord(owner);
        owner.messages.clear();
        helper.assertTrue(CompanionIntimacy.performIntimacy(owner),
                "Covenant Lv.3 intimacy scene must execute");
        helper.assertTrue(PlayerSen.get(owner) == 37,
                "Lv.3 intimacy restores +25 SEN (12 -> 37)");
        helper.assertTrue(owner.hasEffect(MobEffects.REGENERATION) && owner.hasEffect(MobEffects.ABSORPTION),
                "Lv.3 intimacy grants lingering warmth Regeneration and Absorption");
        helper.assertTrue(owner.messages.size() >= 3,
                "Lv.3 intimacy emits multi-line narrative vignette");

        CompanionVessel.recall(owner, true);
        clearPlatform(level, center);
        helper.succeed();
    }

    private static final class CompanionTestPlayer extends FakePlayer {
        final List<Component> messages = new ArrayList<>();

        private CompanionTestPlayer(ServerLevel level) {
            super(level, new GameProfile(UUID.randomUUID(), "CompanionFixture"));
            connection = new ServerGamePacketListenerImpl(level.getServer(), new Connection(PacketFlow.SERVERBOUND), this) {
                @Override public void send(Packet<?> packet) {}
            };
        }

        @Override
        public void sendSystemMessage(Component component) {
            messages.add(component);
        }
    }
}
