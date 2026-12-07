package dev.twilightwonderland;

import com.mojang.authlib.GameProfile;
import dev.twilightwonderland.companion.*;
import dev.twilightwonderland.isolation.ForkLevel;
import dev.twilightwonderland.isolation.IsolationArea;
import dev.twilightwonderland.isolation.IsolationService;
import dev.twilightwonderland.item.RabbitCharmItem;
import dev.twilightwonderland.item.WonderlandItems;
import dev.twilightwonderland.narrative.WonderlandArchiveBooks;
import dev.twilightwonderland.scale.PlayerScaleState;
import dev.twilightwonderland.scale.PlayerScaleSystem;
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

        // 2. Verify Stage VI reversed grants permanent toughness/KB resistance, and suspends during meltdown
        var initialMods = item.getAttributeModifiers(survivalCtx, UUID.randomUUID(), equipped);
        helper.assertTrue(initialMods.isEmpty(), "Unreversed watch imposes zero stat debuffs");

        Advancement highlandsAdv = level.getServer().getAdvancements()
                .getAdvancement(new ResourceLocation("twilightforest", "progress_troll"));
        helper.assertTrue(highlandsAdv != null, "Twilight Forest progress_troll advancement must exist");
        var trollProgress = owner.getAdvancements().getOrStartProgress(highlandsAdv);
        for (String criterion : highlandsAdv.getCriteria().keySet()) {
            trollProgress.grantProgress(criterion);
        }
        int unlocked = SevenCursesWatch.refreshProgressMask(owner);
        helper.assertTrue((unlocked & SevenCursesWatch.Stage.HIGHLANDS.bit()) != 0,
                "Earning progress_troll must unlock Stage VI defense reversal bit");

        ItemStack syncedEquipped = SevenCursesWatch.findEquipped(owner).orElseThrow().stack();
        var reversedMods = item.getAttributeModifiers(survivalCtx, UUID.randomUUID(), syncedEquipped);
        double toughness = reversedMods.get(Attributes.ARMOR_TOUGHNESS).iterator().next().getAmount();
        helper.assertTrue(toughness > 0, "Reversed Stage VI watch grants positive armor toughness");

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
        helper.assertTrue(CompanionVessel.record(owner).rewindTicks() == 12000,
                "Default Future Rabbit mutation lasts 10 minutes (12000 ticks)");

        int senBefore = PlayerSen.get(owner);
        helper.assertTrue(CompanionVessel.tryApplyFutureLeakPulse(owner), "Future Leak must pulse during meltdown");
        helper.assertTrue(PlayerSen.get(owner) == senBefore - 3 && owner.hasEffect(MobEffects.DARKNESS),
                "Future Leak pulse drains SEN and applies brief Darkness");

        // 4. Sedative syringe cuts remaining meltdown by 40% once & grants temporary sedation without permanently sealing
        CompanionVessel.SedationResult sedResult = CompanionVessel.applySedativeSuppression(owner);
        CompanionRecord rec = CompanionVessel.record(owner);
        helper.assertTrue(sedResult == CompanionVessel.SedationResult.SHORTENED_AND_SEDATED,
                "First syringe injection shortens meltdown and applies sedation");
        helper.assertTrue(rec.rewindTicks() == 7200 && rec.sedated(),
                "Remaining meltdown drops to 60% (7200 ticks) and sedation timer activates");
        helper.assertTrue(CompanionVessel.tryApplyFutureLeakPulse(owner),
                "Sedation slows and softens pollution but never permanently disables Future Leak");

        rec.clearRewind();
        CompanionVessel.saveRecord(owner);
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

        // 3. Advance to Calibration Lv.3 and trigger low-SEN dial stare (does not force SEN up, activates boost)
        rec.setBond(CompanionRecord.CALIBRATION_LV3);
        CompanionVessel.saveRecord(owner);
        owner.messages.clear();
        helper.assertTrue(CompanionSync.performCalibration(owner),
                "Calibration Lv.3 action must execute");
        helper.assertTrue(PlayerSen.get(owner) == 12 && rec.syncBoostTicks() > 0,
                "Lv.3 low-SEN stare respects low SEN and grants outer-god combat surge");
        helper.assertTrue(!owner.messages.isEmpty(),
                "Lv.3 action emits uncanny dialogue");

        CompanionVessel.recall(owner, true);
        clearPlatform(level, center);
        helper.succeed();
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
        CompanionVessel.saveRecord(owner);
        helper.assertTrue(CompanionVessel.active(owner) == null, "Rabbit is NOT manifested");

        // Trigger lethal death -> Stage VI Phase Revive must save owner & shatter watch into meltdown!
        boolean revived = SevenCursesWatch.tryTriggerPhaseRevive(owner, level.damageSources().generic());
        helper.assertTrue(revived, "Stage VI reversed must cancel lethal death without rabbit out");
        helper.assertTrue(owner.getHealth() >= 1.0F && rec.phaseInvulnerable(), "Phase Revive grants survival & invulnerability");
        helper.assertTrue(rec.rewinding(), "Phase Revive shatters watch straight into meltdown pollution");
        helper.assertTrue(!SevenCursesWatch.tryTriggerPhaseRevive(owner, level.damageSources().generic()),
                "Shattered watch cannot revive again while in meltdown");
        rec.clearRewind();
        CompanionVessel.saveRecord(owner);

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

    @GameTest(template = "empty", timeoutTicks = 120)
    public static void companionCuriosMirrorStrategiesAndPocketWatchTeleportWork(GameTestHelper helper) {
        BlockPos center = preparePlatform(helper);
        ServerLevel level = helper.getLevel();
        CompanionTestPlayer owner = createPlayer(level, center);
        owner.setGameMode(GameType.SURVIVAL);

        // 1. Equip watch & manifest companion
        ItemStack charm = new ItemStack(WonderlandItems.RABBIT_CHARM.get());
        helper.assertTrue(SevenCursesWatch.tryForceEquip(owner, charm), "Watch equips cleanly");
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

        // 4. Verify Pocket Watch recipe is locked by default, gifted at threshold, and craftable even after losing it
        var recipeOpt = level.getRecipeManager().byKey(
                new net.minecraft.resources.ResourceLocation(TwilightWonderland.MOD_ID, "rabbit_pocket_watch"));
        helper.assertTrue(recipeOpt.isPresent(), "Pocket Watch recipe must be registered");
        var craftingMenu = new net.minecraft.world.inventory.CraftingMenu(1, owner.getInventory());
        var craftGrid = new net.minecraft.world.inventory.TransientCraftingContainer(craftingMenu, 3, 3);
        craftGrid.setItem(1, new ItemStack(Items.GOLD_INGOT));
        craftGrid.setItem(3, new ItemStack(Items.AMETHYST_SHARD));
        craftGrid.setItem(4, new ItemStack(Items.CLOCK));
        craftGrid.setItem(5, new ItemStack(Items.AMETHYST_SHARD));
        craftGrid.setItem(7, new ItemStack(Items.GOLD_INGOT));

        var recipe = (net.minecraft.world.item.crafting.CraftingRecipe) recipeOpt.get();
        helper.assertTrue(!recipe.matches(craftGrid, level), "Pocket Watch must NOT be craftable before calibration");

        CompanionRecord rec = CompanionVessel.record(owner);
        rec.addBond(15);
        helper.assertTrue(CompanionVessel.checkAndGrantPocketWatch(owner, reloaded),
                "Reaching calibration threshold must grant the Pocket Watch");
        boolean hasWatchInInv = owner.getInventory().contains(new ItemStack(WonderlandItems.RABBIT_POCKET_WATCH.get()));
        helper.assertTrue(hasWatchInInv, "Gifted Pocket Watch must appear in player inventory");
        // Even after losing the watch, crafting stays unlocked
        owner.getInventory().clearContent();
        helper.assertTrue(recipe.matches(craftGrid, level), "Pocket Watch must be craftable once unlocked even if lost");

        // 5. Verify Pocket Watch teleport moves the White Rabbit cleanly and sets tactical anchor
        Vec3 targetSpot = Vec3.atBottomCenterOf(center.offset(2, 1, 1));
        helper.assertTrue(CompanionVessel.teleportWithWatch(owner, targetSpot),
                "Pocket Watch teleport must succeed on valid ground");
        helper.assertTrue(reloaded.position().distanceTo(targetSpot) < 0.5,
                "White Rabbit must arrive at the dragged teleport coordinate");
        helper.assertTrue(reloaded.activeAnchorPos() != null,
                "Pocket Watch teleport must anchor White Rabbit tactically at destination");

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
