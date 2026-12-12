package dev.twilightwonderland;

import com.mojang.authlib.GameProfile;
import dev.twilightwonderland.combat.revolver.Cartridge;
import dev.twilightwonderland.combat.revolver.FirearmItem;
import dev.twilightwonderland.combat.revolver.GunAttachmentSlot;
import dev.twilightwonderland.combat.revolver.GunAttachments;
import dev.twilightwonderland.combat.revolver.RevolverItem;
import dev.twilightwonderland.combat.revolver.RevolverTiming;
import dev.twilightwonderland.item.WonderlandItems;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.ShapelessRecipe;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.Objects;
import java.util.UUID;

@GameTestHolder(TwilightWonderland.MOD_ID)
@PrefixGameTestTemplate(false)
public final class RevolverGameTests {
    private static final int FULL_RELOAD_TICKS = RevolverTiming.reloadDuration(RevolverItem.CAPACITY);
    private static final int FIRST_INSERTION_TICK = RevolverTiming.insertionSeatTick(0);
    private static final int SECOND_INSERTION_TICK = RevolverTiming.insertionSeatTick(1);
    private static final float SHOT_DAMAGE = RevolverItem.BASE_DAMAGE;
    private static final ResourceLocation TIE_SCALPEL = ResourceLocation.fromNamespaceAndPath(TwilightWonderland.MOD_ID, "tie_scalpel");

    private RevolverGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 140)
    public static void dryFirePartialReloadAndServerHit(GameTestHelper helper) {
        FakePlayer player = survivalPlayer(helper);
        var revolver = WonderlandItems.REVOLVER.get();
        var standard = WonderlandItems.STANDARD_CARTRIDGE.get();
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(revolver));
        LivingEntity target = target(helper);
        float health = target.getHealth();
        int twoRoundDuration = RevolverTiming.reloadDuration(2);
        int oneRoundDuration = RevolverTiming.reloadDuration(1);

        helper.startSequence()
                .thenExecute(() -> {
                    fireAt(helper, player, target);
                    helper.assertTrue(target.getHealth() == health && chambers(player) == 0,
                            "Dry fire must leave the target unharmed and the revolver empty");
                })
                .thenExecuteFor(8, player::doTick)
                .thenExecute(() -> {
                    var inventory = player.getInventory();
                    inventory.setItem(1, new ItemStack(Items.GOLD_NUGGET, 6));
                    player.setShiftKeyDown(true);
                    helper.assertTrue(useMainHand(player) == InteractionResult.FAIL && !player.isUsingItem(),
                            "Gold nuggets alone must not start a reload");
                    inventory.setItem(2, new ItemStack(Items.IRON_NUGGET, 2));
                    helper.assertTrue(useMainHand(player) == InteractionResult.FAIL && !player.isUsingItem(),
                            "Loose iron nuggets must not act as cartridges");
                    inventory.setItem(3, new ItemStack(standard));
                    inventory.setItem(9, new ItemStack(standard));
                    ItemStack idle = player.getMainHandItem().copy();
                    startReload(helper, player, twoRoundDuration);
                    helper.assertTrue(!revolver.shouldCauseReequipAnimation(idle, player.getMainHandItem(), false),
                            "Setting the transient reload plan must not visibly re-equip the gun");
                })
                .thenExecuteFor(FIRST_INSERTION_TICK - 1, player::doTick)
                .thenExecute(() -> {
                    player.releaseUsingItem();
                    helper.assertTrue(!player.isUsingItem() && player.getMainHandItem().getUseDuration() == FULL_RELOAD_TICKS
                                    && chambers(player) == 0 && player.getInventory().countItem(standard) == 2,
                            "Releasing one tick before the first seat must spend nothing and clear the plan");
                    startReload(helper, player, twoRoundDuration);
                })
                .thenExecuteFor(FIRST_INSERTION_TICK, player::doTick)
                .thenExecute(() -> {
                    ItemStack stack = player.getMainHandItem();
                    var inventory = player.getInventory();
                    assertCylinder(helper, stack, 0, Cartridge.STANDARD, null, null, null, null, null);
                    helper.assertTrue(player.isUsingItem() && inventory.countItem(standard) == 1,
                            "The first seat must consume exactly one standard cartridge");
                    helper.assertTrue(stack.getUseDuration() == twoRoundDuration && player.getTicksUsingItem() == FIRST_INSERTION_TICK,
                            "The use duration and elapsed tick must stay on the initial plan when the chambers change");
                    revolver.onUseTick(helper.getLevel(), player, stack, twoRoundDuration - FIRST_INSERTION_TICK + 1);
                    helper.assertTrue(chambers(player) == 1 && inventory.countItem(standard) == 1,
                            "Repeating the same insertion callback must not load or spend another round");
                    ItemStack beforeRelease = stack.copy();
                    player.releaseUsingItem();
                    helper.assertTrue(!player.isUsingItem() && chambers(player) == 1 && inventory.countItem(standard) == 1,
                            "Releasing after the first seat must keep that round without spending the next one");
                    helper.assertTrue(stack.getUseDuration() == FULL_RELOAD_TICKS
                                    && !revolver.shouldCauseReequipAnimation(beforeRelease, stack, false),
                            "Clearing a canceled plan must not keep the old duration or re-equip the gun");
                    startReload(helper, player, oneRoundDuration);
                })
                .thenExecuteFor(oneRoundDuration - 1, player::doTick)
                .thenExecute(() -> {
                    var inventory = player.getInventory();
                    helper.assertTrue(player.isUsingItem() && chambers(player) == 2 && inventory.countItem(standard) == 0,
                            "The last available round must already be seated before the closing phase ends");
                    player.doTick();
                    helper.assertTrue(!player.isUsingItem() && chambers(player) == 2 && inventory.countItem(standard) == 0,
                            "A one-round reload must finish in " + oneRoundDuration + " ticks without adding or spending another round");
                    helper.assertTrue(player.getMainHandItem().getUseDuration() == FULL_RELOAD_TICKS,
                            "Finishing a partial reload must clear the old duration");
                    helper.assertTrue(inventory.countItem(Items.GOLD_NUGGET) == 6 && inventory.countItem(Items.IRON_NUGGET) == 2
                                    && target.getHealth() == health,
                            "Reload must leave loose nuggets and the target untouched");

                    ItemStack before = player.getMainHandItem().copy();
                    fireAt(helper, player, target);
                    ItemStack after = player.getMainHandItem();
                    helper.assertTrue(!revolver.shouldCauseReequipAnimation(before, after, false),
                            "Synced firing state must not lower the gun as if re-equipped");
                    helper.assertTrue(revolver.shouldCauseReequipAnimation(before, after, true),
                            "A real slot change must still re-equip the gun");
                    ItemStack renamed = after.copy();
                    renamed.setHoverName(Component.literal("A visibly different revolver"));
                    helper.assertTrue(revolver.shouldCauseReequipAnimation(after, renamed, false),
                            "Non-combat tags must still be considered for re-equipping");
                    helper.assertTrue(health - target.getHealth() == SHOT_DAMAGE,
                            "The server shot must deal " + SHOT_DAMAGE + " HP; dealt " + (health - target.getHealth()));
                    helper.assertTrue(chambers(player) == 1 && player.getCooldowns().isOnCooldown(revolver),
                            "A shot must spend one round and start the item cooldown");
                    helper.assertTrue(useMainHand(player) == InteractionResult.PASS && chambers(player) == 1,
                            "The server must reject a second click during the cooldown");
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 140)
    public static void stoneWallStopsTracerShot(GameTestHelper helper) {
        FakePlayer player = survivalPlayer(helper);
        ItemStack gun = new ItemStack(WonderlandItems.REVOLVER.get());
        player.setItemInHand(InteractionHand.MAIN_HAND, gun);
        var tracer = Cartridge.TRACER.item();
        player.getInventory().setItem(1, new ItemStack(tracer, RevolverItem.CAPACITY + 2));
        LivingEntity target = target(helper);
        float health = target.getHealth();
        BlockPos wall = new BlockPos(2, 1, 4);
        helper.setBlock(wall, Blocks.STONE);
        helper.setBlock(wall.above(), Blocks.STONE);

        helper.startSequence()
                .thenExecute(() -> startReload(helper, player, Cartridge.TRACER, RevolverItem.CAPACITY))
                .thenExecuteFor(FULL_RELOAD_TICKS - 1, player::doTick)
                .thenExecute(() -> {
                    assertCylinder(helper, gun, 0, Cartridge.TRACER, Cartridge.TRACER, Cartridge.TRACER,
                            Cartridge.TRACER, Cartridge.TRACER, Cartridge.TRACER);
                    helper.assertTrue(player.isUsingItem() && player.getInventory().countItem(tracer) == 2,
                            "All six tracers must already be seated while the gun is still closing");
                    player.doTick();
                    helper.assertTrue(!player.isUsingItem() && chambers(player) == RevolverItem.CAPACITY
                                    && player.getInventory().countItem(tracer) == 2,
                            "The full reload must finish on tick " + FULL_RELOAD_TICKS + " and leave two tracers in reserve");
                    helper.assertTrue(useMainHand(player) == InteractionResult.FAIL && !player.isUsingItem(),
                            "A full cylinder must not start another reload");
                    fireAt(helper, player, target);
                    helper.assertTrue(target.getHealth() == health && chambers(player) == RevolverItem.CAPACITY - 1,
                            "A tracer must be spent but must not damage the target through stone");
                })
                .thenExecuteFor(RevolverTiming.SETTLE_TICKS, player::doTick)
                .thenExecute(() -> {
                    // Positive control: the same target and line of fire, now without the wall.
                    helper.setBlock(wall, Blocks.AIR);
                    helper.setBlock(wall.above(), Blocks.AIR);
                    fireAt(helper, player, target);
                    helper.assertTrue(target.getHealth() < health && chambers(player) == RevolverItem.CAPACITY - 2,
                            "The next tracer must hit along the same line once the wall is removed");
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 150)
    public static void scatterHitsNearButNotFar(GameTestHelper helper) {
        FakePlayer player = survivalPlayer(helper);
        ItemStack gun = new ItemStack(WonderlandItems.REVOLVER.get());
        player.setItemInHand(InteractionHand.MAIN_HAND, gun);
        player.getInventory().setItem(1, new ItemStack(Cartridge.SCATTER.item(), 2));
        player.getInventory().setItem(2, new ItemStack(WonderlandItems.STANDARD_CARTRIDGE.get()));
        LivingEntity target = target(helper);
        float health = target.getHealth();

        helper.startSequence()
                .thenExecute(() -> startReload(helper, player, Cartridge.SCATTER, 2))
                .thenExecuteFor(RevolverTiming.reloadDuration(2), player::doTick)
                .thenExecute(() -> startReload(helper, player, Cartridge.STANDARD, 1))
                .thenExecuteFor(RevolverTiming.reloadDuration(1), player::doTick)
                .thenExecute(() -> {
                    assertCylinder(helper, gun, 0, Cartridge.SCATTER, Cartridge.SCATTER, Cartridge.STANDARD, null, null, null);
                    // Shoot about 24 blocks downward to stay in this fixture's column, clear of neighboring tests.
                    movePlayer(helper, player, new Vec3(2.5, 25.0, 6.5));
                    fireAt(helper, player, target);
                    helper.assertTrue(target.getHealth() == health && chambers(player) == 2,
                            "A scatter shot must be spent without reaching the distant target");
                })
                .thenExecuteFor(RevolverTiming.SETTLE_TICKS, player::doTick)
                .thenExecute(() -> {
                    movePlayer(helper, player, new Vec3(2.5, 1.0, 3.5));
                    fireAt(helper, player, target);
                    helper.assertTrue(target.getHealth() < health && chambers(player) == 1,
                            "A scatter shot must hit the same target at close range");
                })
                .thenExecuteFor(RevolverTiming.SETTLE_TICKS, player::doTick)
                .thenExecute(() -> {
                    movePlayer(helper, player, new Vec3(2.5, 25.0, 6.5));
                    float before = target.getHealth();
                    fireAt(helper, player, target);
                    helper.assertTrue(before - target.getHealth() == SHOT_DAMAGE && chambers(player) == 0,
                            "A standard round must hit from the distant firing position, confirming the line is clear");
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 175)
    public static void blanksAndSelfShotsShareTheForwardCooldown(GameTestHelper helper) {
        ServerPlayer player = damageablePlayer(helper);
        // Absorb half of a 20 HP self-shot so the shooter survives to verify the shared cooldown and follow-up shot.
        player.setAbsorptionAmount(10.0F);
        var firearm = (FirearmItem) WonderlandItems.REVOLVER.get();
        ItemStack gun = new ItemStack(firearm);
        player.setItemInHand(InteractionHand.MAIN_HAND, gun);
        player.getInventory().setItem(1, new ItemStack(Cartridge.BLANK.item(), 2));
        player.getInventory().setItem(2, new ItemStack(WonderlandItems.STANDARD_CARTRIDGE.get(), 2));
        LivingEntity target = target(helper);
        float targetHealth = target.getHealth();
        float playerHealth = player.getHealth();
        ServerLevel level = helper.getLevel();
        InteractionHand hand = InteractionHand.MAIN_HAND;
        Runnable tick = () -> {
            player.tick(); // Unlike doTick(), this also ages ServerPlayer's initial spawn protection.
            player.doTick();
        };

        helper.startSequence()
                .thenExecute(() -> startReload(helper, player, Cartridge.BLANK, 2))
                .thenExecuteFor(RevolverTiming.reloadDuration(2), tick)
                .thenExecute(() -> startReload(helper, player, Cartridge.STANDARD, 2))
                .thenExecuteFor(RevolverTiming.reloadDuration(2), tick)
                .thenExecute(() -> {
                    assertCylinder(helper, gun, 0, Cartridge.BLANK, Cartridge.BLANK, Cartridge.STANDARD, Cartridge.STANDARD, null, null);
                    fireAt(helper, player, target);
                    helper.assertTrue(target.getHealth() == targetHealth && player.getHealth() == playerHealth
                                    && chambers(player) == 3 && FirearmItem.shotSequence(gun) == 1,
                            "A forward blank must spend its chamber without hurting the shooter or the target");
                    helper.assertTrue(player.getCooldowns().isOnCooldown(firearm) && !firearm.fireAtSelf(level, player, hand)
                                    && chambers(player) == 3 && FirearmItem.shotSequence(gun) == 1,
                            "The forward cooldown must also reject a self shot without spending the next blank");
                })
                .thenExecuteFor(RevolverTiming.SETTLE_TICKS, tick)
                .thenExecute(() -> {
                    aimAt(player, target);
                    helper.assertTrue(firearm.fireAtSelf(level, player, hand), "A chambered self blank must discharge");
                    helper.assertTrue(target.getHealth() == targetHealth && player.getHealth() == playerHealth
                                    && chambers(player) == 2 && FirearmItem.shotSequence(gun) == 2,
                            "A self blank must spend its chamber without hurting the shooter or the target in front");
                })
                .thenExecuteFor(RevolverTiming.SETTLE_TICKS, tick)
                .thenExecute(() -> {
                    aimAt(player, target);
                    helper.assertTrue(firearm.fireAtSelf(level, player, hand), "A chambered live self shot must discharge");
                    float after = player.getHealth();
                    helper.assertTrue(after < playerHealth && target.getHealth() == targetHealth
                                    && chambers(player) == 1 && FirearmItem.shotSequence(gun) == 3,
                            "A live self shot must hurt only the shooter and spend one chamber");
                    helper.assertTrue(player.getCooldowns().isOnCooldown(firearm) && !firearm.fireAtSelf(level, player, hand)
                                    && useMainHand(player) == InteractionResult.PASS
                                    && chambers(player) == 1 && FirearmItem.shotSequence(gun) == 3
                                    && player.getHealth() == after && target.getHealth() == targetHealth,
                            "The live self shot must block both fire modes on the same cooldown");
                })
                .thenExecuteFor(RevolverTiming.SETTLE_TICKS, tick)
                .thenExecute(() -> {
                    fireAt(helper, player, target);
                    helper.assertTrue(targetHealth - target.getHealth() == SHOT_DAMAGE && chambers(player) == 0,
                            "After the self shot's cooldown, the last live round must hit the target in front");
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void reloadPlanIsFixedAndCannotOverdraw(GameTestHelper helper) {
        FakePlayer player = survivalPlayer(helper);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(WonderlandItems.REVOLVER.get()));
        var inventory = player.getInventory();
        inventory.setItem(1, new ItemStack(WonderlandItems.STANDARD_CARTRIDGE.get(), 2));
        int duration = RevolverTiming.reloadDuration(2);

        helper.startSequence()
                .thenExecute(() -> startReload(helper, player, duration))
                .thenExecuteFor(FIRST_INSERTION_TICK, player::doTick)
                .thenExecute(() -> {
                    helper.assertTrue(chambers(player) == 1 && inventory.countItem(WonderlandItems.STANDARD_CARTRIDGE.get()) == 1,
                            "One round must already be seated before the reserve changes");
                    inventory.setItem(1, ItemStack.EMPTY);
                })
                .thenExecuteFor(SECOND_INSERTION_TICK - FIRST_INSERTION_TICK, player::doTick)
                .thenExecute(() -> {
                    helper.assertTrue(!player.isUsingItem() && chambers(player) == 1
                                    && inventory.countItem(WonderlandItems.STANDARD_CARTRIDGE.get()) == 0,
                            "Losing the remaining reserve must stop the next insertion, not create a round");
                    inventory.setItem(1, new ItemStack(WonderlandItems.STANDARD_CARTRIDGE.get(), 2));
                    startReload(helper, player, duration);
                    inventory.setItem(1, new ItemStack(WonderlandItems.STANDARD_CARTRIDGE.get(), 6));
                })
                .thenExecuteFor(FIRST_INSERTION_TICK, player::doTick)
                .thenExecute(() -> {
                    // Forge can replace the active stack with a synced copy during use.
                    player.setItemInHand(InteractionHand.MAIN_HAND, player.getMainHandItem().copy());
                })
                .thenExecuteFor(duration - FIRST_INSERTION_TICK - 1, player::doTick)
                .thenExecute(() -> {
                    helper.assertTrue(player.isUsingItem() && chambers(player) == 3
                                    && inventory.countItem(WonderlandItems.STANDARD_CARTRIDGE.get()) == 4,
                            "Neither extra reserve nor a synced stack copy may extend or restart the two-round plan");
                    player.doTick();
                    helper.assertTrue(!player.isUsingItem() && chambers(player) == 3
                                    && inventory.countItem(WonderlandItems.STANDARD_CARTRIDGE.get()) == 4,
                            "A two-round reload must finish in " + duration + " ticks and must not spend again at completion");
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void creativeReloadNeedsAndConsumesNoReserve(GameTestHelper helper) {
        FakePlayer player = survivalPlayer(helper);
        player.setGameMode(GameType.CREATIVE);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(WonderlandItems.REVOLVER.get()));

        helper.startSequence()
                .thenExecute(() -> {
                    startReload(helper, player, FULL_RELOAD_TICKS);
                    player.getInventory().setItem(1, new ItemStack(WonderlandItems.STANDARD_CARTRIDGE.get()));
                })
                .thenExecuteFor(FULL_RELOAD_TICKS, player::doTick)
                .thenExecute(() -> helper.assertTrue(!player.isUsingItem() && chambers(player) == RevolverItem.CAPACITY
                                && player.getInventory().countItem(WonderlandItems.STANDARD_CARTRIDGE.get()) == 1,
                        "Creative must fill every chamber without needing or consuming reserve ammunition"))
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 150)
    public static void tieScalpelCraftingPreservesRevolverAndAddsMeleeDamage(GameTestHelper helper) {
        FakePlayer player = survivalPlayer(helper);
        ItemStack revolver = new ItemStack(WonderlandItems.REVOLVER.get());
        revolver.setHoverName(Component.literal("Named GameTest Revolver"));
        revolver.getOrCreateTagElement("GameTest").putString("marker", "preserve me");
        // Old saves stored only a count and the next cylinder index, not individual cartridges.
        revolver.getOrCreateTag().putInt("Chambers", 2);
        revolver.getOrCreateTag().putInt("CylinderIndex", 5);
        player.setItemInHand(InteractionHand.MAIN_HAND, revolver);
        assertCylinder(helper, revolver, 5, Cartridge.STANDARD, null, null, null, null, Cartridge.STANDARD);
        helper.assertTrue(FirearmItem.selectedCartridge(revolver) == Cartridge.STANDARD,
                "A legacy gun must default to selecting standard cartridges");

        var inventory = player.getInventory();
        inventory.setItem(1, new ItemStack(Cartridge.TRACER.item(), 2));
        inventory.setItem(2, new ItemStack(Cartridge.SCATTER.item()));
        inventory.setItem(9, new ItemStack(Cartridge.BLANK.item()));
        int oneRoundDuration = RevolverTiming.reloadDuration(1);
        helper.startSequence()
                .thenExecute(() -> startReload(helper, player, Cartridge.TRACER, 2))
                .thenExecuteFor(FIRST_INSERTION_TICK, player::doTick)
                .thenExecute(() -> {
                    assertCylinder(helper, revolver, 5, Cartridge.STANDARD, Cartridge.TRACER, null, null, null, Cartridge.STANDARD);
                    helper.assertTrue(player.isUsingItem() && inventory.countItem(Cartridge.TRACER.item()) == 1,
                            "The first mixed seat must use exactly one tracer in the first empty chamber");
                    player.releaseUsingItem();
                    assertCylinder(helper, revolver, 5, Cartridge.STANDARD, Cartridge.TRACER, null, null, null, Cartridge.STANDARD);
                    helper.assertTrue(!player.isUsingItem() && inventory.countItem(Cartridge.TRACER.item()) == 1
                                    && inventory.countItem(Cartridge.SCATTER.item()) == 1 && inventory.countItem(Cartridge.BLANK.item()) == 1,
                            "Interrupting the mixed reload must keep the seated tracer and leave all other rounds in reserve");
                    startReload(helper, player, Cartridge.SCATTER, 1);
                })
                .thenExecuteFor(FIRST_INSERTION_TICK, player::doTick)
                .thenExecute(() -> assertCylinder(helper, revolver, 5,
                        Cartridge.STANDARD, Cartridge.TRACER, Cartridge.SCATTER, null, null, Cartridge.STANDARD))
                .thenExecuteFor(oneRoundDuration - FIRST_INSERTION_TICK, player::doTick)
                .thenExecute(() -> {
                    assertCylinder(helper, revolver, 0, Cartridge.STANDARD, Cartridge.STANDARD, Cartridge.TRACER, Cartridge.SCATTER, null, null);
                    helper.assertTrue(!player.isUsingItem() && inventory.countItem(Cartridge.SCATTER.item()) == 0,
                            "Closing after the restarted reload must preserve the firing order across the wrap");
                    startReload(helper, player, Cartridge.BLANK, 1);
                })
                .thenExecuteFor(oneRoundDuration, player::doTick)
                .thenExecute(() -> {
                    helper.assertTrue(!player.isUsingItem() && inventory.countItem(Cartridge.TRACER.item()) == 1
                                    && inventory.countItem(Cartridge.BLANK.item()) == 0,
                            "Finishing the mixed cylinder must spend the blank, not the spare tracer");
                    craftAndCheckMelee(helper, player);
                })
                .thenSucceed();
    }

    @GameTest(template = "empty")
    public static void cartridgeRecipesCraftInAnyOrder(GameTestHelper helper) {
        FakePlayer player = survivalPlayer(helper);
        var menu = new CraftingMenu(1, player.getInventory());
        var grid = (CraftingContainer) menu.getSlot(1).container;
        Item torchberries = BuiltInRegistries.ITEM.getOptional(ResourceLocation.fromNamespaceAndPath("twilightforest", "torchberries"))
                .orElseThrow();
        assertCartridgeRecipe(helper, grid, Cartridge.STANDARD, Items.IRON_NUGGET, Items.GUNPOWDER, Items.COPPER_INGOT);
        assertCartridgeRecipe(helper, grid, Cartridge.TRACER, torchberries, Items.GUNPOWDER, Items.COPPER_INGOT);
        assertCartridgeRecipe(helper, grid, Cartridge.SCATTER, Items.SAND, Items.GUNPOWDER, Items.COPPER_INGOT);
        assertCartridgeRecipe(helper, grid, Cartridge.BLANK, Items.GUNPOWDER, Items.COPPER_INGOT);
        helper.succeed();
    }

    private static void assertCartridgeRecipe(GameTestHelper helper, CraftingContainer grid, Cartridge cartridge, Item... ingredients) {
        ServerLevel level = helper.getLevel();
        var recipes = level.getRecipeManager();
        ResourceLocation id = BuiltInRegistries.ITEM.getKey(cartridge.item());
        var recipe = recipes.byKey(id).orElseThrow(() -> new IllegalStateException("Missing server recipe " + id));
        helper.assertTrue(recipe instanceof ShapelessRecipe, id + " must be a loaded shapeless recipe");
        for (int[] slots : new int[][] {{0, 1, 2}, {8, 4, 6}}) {
            grid.clearContent();
            for (int i = 0; i < ingredients.length; i++) grid.setItem(slots[i], new ItemStack(ingredients[i]));
            var match = recipes.getRecipeFor(RecipeType.CRAFTING, grid, level)
                    .orElseThrow(() -> new IllegalStateException(id + " must match both ingredient layouts"));
            helper.assertTrue(match == recipe, id + " must be selected for both ingredient layouts");
            ItemStack result = match.assemble(grid, level.registryAccess());
            helper.assertTrue(result.is(cartridge.item()) && result.getCount() == 6,
                    id + " must produce six of the corresponding cartridge");
        }
    }

    private static void craftAndCheckMelee(GameTestHelper helper, FakePlayer player) {
        ServerLevel level = helper.getLevel();
        var recipes = level.getRecipeManager();
        var recipe = recipes.byKey(TIE_SCALPEL).orElseThrow(() -> new IllegalStateException("Missing server recipe " + TIE_SCALPEL));
        ItemStack revolver = player.getMainHandItem();
        assertFinishedMixedCylinder(helper, revolver);
        CompoundTag originalTag = revolver.getOrCreateTag().copy();
        Component originalName = revolver.getHoverName();
        double plainDamage = attackDamageWith(player, revolver);
        double bareDamage = attackDamageWith(player, ItemStack.EMPTY);
        helper.assertTrue(plainDamage == bareDamage, "The plain revolver must not add scalpel attack damage");

        BlockPos table = new BlockPos(3, 1, 2);
        helper.setBlock(table, Blocks.CRAFTING_TABLE);
        var menu = new CraftingMenu(1, player.getInventory(), ContainerLevelAccess.create(level, helper.absolutePos(table)));
        player.containerMenu = menu;
        var grid = (CraftingContainer) menu.getSlot(1).container;
        var result = menu.getSlot(CraftingMenu.RESULT_SLOT);
        ItemStack scalpel = new ItemStack(WonderlandItems.SCALPEL.get());
        scalpel.setHoverName(Component.literal("Named GameTest Scalpel"));
        ItemStack scalpelInput = scalpel.copy();
        grid.setItem(1, revolver);
        grid.setItem(4, scalpel);
        helper.assertTrue(result.getItem().isEmpty(), "Tying a scalpel requires string");
        grid.setItem(8, new ItemStack(Items.STRING, 2));
        helper.assertTrue(recipes.getRecipeFor(RecipeType.CRAFTING, grid, level).orElse(null) == recipe,
                "The server must load the tie_scalpel recipe and match gun, scalpel and string");
        grid.setItem(1, grid.removeItemNoUpdate(8));
        grid.setItem(8, revolver);
        helper.assertTrue(recipes.getRecipeFor(RecipeType.CRAFTING, grid, level).orElse(null) == recipe,
                "Swapping the gun and string must still match the shapeless recipe");
        helper.assertTrue(originalTag.equals(revolver.getTag()), "Previewing the craft must not mutate the input revolver");

        menu.clicked(CraftingMenu.RESULT_SLOT, 0, ClickType.PICKUP, player);
        ItemStack tied = menu.getCarried();
        helper.assertTrue(tied.is(WonderlandItems.REVOLVER.get()) && tied.getCount() == 1 && RevolverItem.hasScalpel(tied),
                "Taking the result must give exactly one revolver with a tied scalpel");
        helper.assertTrue(grid.getItem(8).isEmpty() && grid.getItem(4).isEmpty()
                        && grid.getItem(1).is(Items.STRING) && grid.getItem(1).getCount() == 1,
                "One craft must consume the gun, the scalpel and exactly one string");
        helper.assertTrue(tied.hasCustomHoverName() && originalName.equals(tied.getHoverName()),
                "The output must keep the gun's custom name");
        assertFinishedMixedCylinder(helper, tied);
        ItemStack copy = tied.copy();
        assertFinishedMixedCylinder(helper, copy);
        CompoundTag outputTag = tied.getOrCreateTag();
        ItemStack reloaded = ItemStack.of(tied.save(new CompoundTag()));
        assertFinishedMixedCylinder(helper, reloaded);
        helper.assertTrue(ItemStack.isSameItemSameTags(GunAttachments.get(reloaded, GunAttachmentSlot.UNDERBARREL), scalpelInput),
                "The installed scalpel's custom name and item NBT must survive saving the gun");
        GunAttachments.set(reloaded, GunAttachmentSlot.UNDERBARREL, ItemStack.EMPTY);
        helper.assertTrue(!RevolverItem.hasScalpel(reloaded) && RevolverItem.hasScalpel(tied),
                "Detaching the saved attachment must not affect the original crafted gun");
        assertFinishedMixedCylinder(helper, reloaded);
        for (String key : originalTag.getAllKeys()) {
            helper.assertTrue(Objects.equals(originalTag.get(key), outputTag.get(key)), "Crafting must preserve original NBT: " + key);
        }

        menu.setCarried(ItemStack.EMPTY);
        grid.setItem(8, tied);
        grid.setItem(4, new ItemStack(WonderlandItems.SCALPEL.get()));
        helper.assertTrue(result.getItem().isEmpty(), "A revolver that already has a scalpel cannot be bound again");
        player.containerMenu = player.inventoryMenu;
        helper.assertTrue(attackDamageWith(player, grid.removeItemNoUpdate(4)) == bareDamage + 1.0,
                "A standalone scalpel held in the main hand must add exactly 1 attack damage");
        helper.assertTrue(attackDamageWith(player, grid.removeItemNoUpdate(8)) == bareDamage + 1.0,
                "A revolver with a tied scalpel held in the main hand must add exactly 1 attack damage");

        player.setItemInHand(InteractionHand.MAIN_HAND, copy);
        LivingEntity target = target(helper);
        float health = target.getHealth();
        fireAt(helper, player, target);
        assertCylinder(helper, copy, 1, null, Cartridge.STANDARD, Cartridge.TRACER, Cartridge.SCATTER, Cartridge.BLANK, null);
        helper.assertTrue(health - target.getHealth() == SHOT_DAMAGE,
                "The copied gun must fire its migrated standard round first, not its selected blank");
        assertFinishedMixedCylinder(helper, tied);
    }

    private static void assertFinishedMixedCylinder(GameTestHelper helper, ItemStack gun) {
        assertCylinder(helper, gun, 0, Cartridge.STANDARD, Cartridge.STANDARD, Cartridge.TRACER, Cartridge.SCATTER, Cartridge.BLANK, null);
        helper.assertTrue(FirearmItem.selectedCartridge(gun) == Cartridge.BLANK,
                "The mixed gun must keep its selected reload cartridge");
    }

    private static FakePlayer survivalPlayer(GameTestHelper helper) {
        FakePlayer player = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "RevolverFixture"));
        preparePlayer(helper, player);
        // The fixture stays unregistered; the sequences drive its normal server-side use and cooldown ticks.
        return player;
    }

    private static ServerPlayer damageablePlayer(GameTestHelper helper) {
        // Forge's FakePlayer rejects all damage. Use a real, unregistered ServerPlayer with no client channel.
        ServerLevel level = helper.getLevel();
        ServerPlayer player = new ServerPlayer(level.getServer(), level, new GameProfile(UUID.randomUUID(), "RevolverSelf"));
        player.connection = new ServerGamePacketListenerImpl(level.getServer(), new Connection(PacketFlow.SERVERBOUND), player);
        preparePlayer(helper, player);
        return player;
    }

    private static void preparePlayer(GameTestHelper helper, ServerPlayer player) {
        player.setGameMode(GameType.SURVIVAL);
        movePlayer(helper, player, new Vec3(2.5, 1.0, 1.5));
        player.setNoGravity(true);
    }

    private static void movePlayer(GameTestHelper helper, ServerPlayer player, Vec3 relative) {
        Vec3 position = helper.absoluteVec(relative);
        player.setPos(position.x, position.y, position.z);
    }

    private static LivingEntity target(GameTestHelper helper) {
        LivingEntity target = helper.spawnWithNoFreeWill(EntityType.IRON_GOLEM, new BlockPos(2, 1, 6));
        target.setNoGravity(true);
        return target;
    }

    private static InteractionResult useMainHand(ServerPlayer player) {
        return player.gameMode.useItem(player, player.serverLevel(), player.getMainHandItem(), InteractionHand.MAIN_HAND);
    }

    private static void startReload(GameTestHelper helper, ServerPlayer player, Cartridge cartridge, int rounds) {
        FirearmItem.selectCartridge(player.getMainHandItem(), cartridge);
        startReload(helper, player, RevolverTiming.reloadDuration(rounds));
    }

    private static void startReload(GameTestHelper helper, ServerPlayer player, int duration) {
        player.setShiftKeyDown(true);
        helper.assertTrue(useMainHand(player).consumesAction() && player.isUsingItem()
                        && player.getUsedItemHand() == InteractionHand.MAIN_HAND
                        && player.getUseItemRemainingTicks() == duration,
                "Sneak-use of the held revolver must start a " + duration + "-tick reload");
    }

    private static void aimAt(ServerPlayer player, LivingEntity target) {
        player.setShiftKeyDown(false);
        player.setOnGround(true);
        player.lookAt(EntityAnchorArgument.Anchor.EYES, target.getBoundingBox().getCenter());
    }

    private static void fireAt(GameTestHelper helper, ServerPlayer player, LivingEntity target) {
        aimAt(player, target);
        helper.assertTrue(useMainHand(player).consumesAction(), "The server must accept normal use of the held revolver");
    }

    private static int chambers(ServerPlayer player) {
        return RevolverItem.chambers(player.getMainHandItem());
    }

    private static void assertCylinder(GameTestHelper helper, ItemStack gun, int next, Cartridge... rounds) {
        var firearm = (FirearmItem) gun.getItem();
        helper.assertTrue(firearm.cylinderIndex(gun) == next, "Expected next chamber to be slot " + next);
        int loaded = 0;
        for (int slot = 0; slot < rounds.length; slot++) {
            Cartridge actual = firearm.chamber(gun, slot);
            helper.assertTrue(actual == rounds[slot], "Expected slot " + slot + " to contain " + rounds[slot] + ", found " + actual);
            if (rounds[slot] != null) loaded++;
        }
        helper.assertTrue(firearm.loaded(gun) == loaded, "Expected " + loaded + " loaded cartridges");
    }

    private static double attackDamageWith(FakePlayer player, ItemStack held) {
        player.setItemInHand(InteractionHand.MAIN_HAND, held);
        player.doTick();
        return player.getAttributeValue(Attributes.ATTACK_DAMAGE);
    }
}
