package dev.twilightwonderland;

import com.mojang.authlib.GameProfile;
import dev.twilightwonderland.combat.revolver.GunAttachmentSlot;
import dev.twilightwonderland.combat.revolver.GunAttachments;
import dev.twilightwonderland.combat.revolver.RevolverItem;
import dev.twilightwonderland.item.WonderlandItems;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.CraftingContainer;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeType;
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
    private static final int RELOAD_TICKS = 32;
    private static final float SHOT_DAMAGE = 7.0F;
    private static final ResourceLocation TIE_SCALPEL = ResourceLocation.fromNamespaceAndPath(TwilightWonderland.MOD_ID, "tie_scalpel");

    private RevolverGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void dryFirePartialReloadAndServerHit(GameTestHelper helper) {
        FakePlayer player = survivalPlayer(helper);
        var revolver = WonderlandItems.REVOLVER.get();
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(revolver));
        LivingEntity target = target(helper);
        float health = target.getHealth();

        helper.startSequence()
                .thenExecute(() -> {
                    fireAt(helper, player, target);
                    helper.assertTrue(target.getHealth() == health && chambers(player) == 0,
                            "Dry fire must leave the target unharmed and the revolver empty");
                })
                .thenExecuteFor(RELOAD_TICKS, player::doTick)
                .thenExecute(() -> {
                    var inventory = player.getInventory();
                    inventory.setItem(1, new ItemStack(Items.GOLD_NUGGET, 6));
                    player.setShiftKeyDown(true);
                    helper.assertTrue(useMainHand(player) == InteractionResult.FAIL && !player.isUsingItem(),
                            "Gold nuggets alone must not start a reload");
                    inventory.setItem(2, new ItemStack(Items.IRON_NUGGET));
                    inventory.setItem(9, new ItemStack(Items.IRON_NUGGET));
                    startReload(helper, player);
                })
                .thenExecuteFor(10, player::doTick)
                .thenExecute(() -> {
                    player.releaseUsingItem();
                    helper.assertTrue(chambers(player) == 0 && player.getInventory().countItem(Items.IRON_NUGGET) == 2,
                            "Letting go before the reload ends must not spend ammunition");
                    startReload(helper, player);
                })
                .thenExecuteFor(RELOAD_TICKS - 1, player::doTick)
                .thenExecute(() -> {
                    var inventory = player.getInventory();
                    helper.assertTrue(player.isUsingItem() && chambers(player) == 0
                                    && inventory.countItem(Items.IRON_NUGGET) == 2,
                            "After 31 held ticks no rounds may be loaded or nuggets spent");
                    player.doTick();
                    helper.assertTrue(!player.isUsingItem() && chambers(player) == 2
                                    && inventory.countItem(Items.IRON_NUGGET) == 0,
                            "Tick 32 must load exactly the two available iron nuggets");
                    helper.assertTrue(inventory.countItem(Items.GOLD_NUGGET) == 6 && target.getHealth() == health,
                            "Reload must leave non-ammo and the target untouched");

                    fireAt(helper, player, target);
                    helper.assertTrue(health - target.getHealth() == SHOT_DAMAGE,
                            "The server shot must deal 7 HP; dealt " + (health - target.getHealth()));
                    helper.assertTrue(chambers(player) == 1 && player.getCooldowns().isOnCooldown(revolver),
                            "A shot must spend one round and start the item cooldown");
                    helper.assertTrue(useMainHand(player) == InteractionResult.PASS && chambers(player) == 1,
                            "The server must reject a second click during the cooldown");
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void stoneWallStopsRevolverShot(GameTestHelper helper) {
        FakePlayer player = survivalPlayer(helper);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(WonderlandItems.REVOLVER.get()));
        player.getInventory().setItem(1, new ItemStack(Items.IRON_NUGGET, RevolverItem.CAPACITY + 2));
        LivingEntity target = target(helper);
        float health = target.getHealth();
        BlockPos wall = new BlockPos(2, 1, 4);
        helper.setBlock(wall, Blocks.STONE);
        helper.setBlock(wall.above(), Blocks.STONE);

        helper.startSequence()
                .thenExecute(() -> startReload(helper, player))
                .thenExecuteFor(RELOAD_TICKS, player::doTick)
                .thenExecute(() -> {
                    helper.assertTrue(chambers(player) == RevolverItem.CAPACITY
                                    && player.getInventory().countItem(Items.IRON_NUGGET) == 2,
                            "A full reload must fill the cylinder and leave the excess nuggets");
                    fireAt(helper, player, target);
                    helper.assertTrue(target.getHealth() == health && chambers(player) == RevolverItem.CAPACITY - 1,
                            "A shot into the stone wall must spend one round without hurting the target");
                })
                .thenExecuteFor(RELOAD_TICKS, player::doTick)
                .thenExecute(() -> {
                    // Positive control: the same target and line of fire, now without the wall.
                    helper.setBlock(wall, Blocks.AIR);
                    helper.setBlock(wall.above(), Blocks.AIR);
                    fireAt(helper, player, target);
                    helper.assertTrue(health - target.getHealth() == SHOT_DAMAGE,
                            "The same shot must hit for 7 HP once the wall is removed");
                })
                .thenSucceed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void tieScalpelCraftingPreservesRevolverAndAddsMeleeDamage(GameTestHelper helper) {
        FakePlayer player = survivalPlayer(helper);
        ItemStack revolver = new ItemStack(WonderlandItems.REVOLVER.get());
        revolver.setHoverName(Component.literal("Named GameTest Revolver"));
        revolver.getOrCreateTagElement("GameTest").putString("marker", "preserve me");
        player.setItemInHand(InteractionHand.MAIN_HAND, revolver);
        player.getInventory().setItem(1, new ItemStack(Items.IRON_NUGGET, 3));

        helper.startSequence()
                .thenExecute(() -> startReload(helper, player))
                .thenExecuteFor(RELOAD_TICKS, player::doTick)
                .thenExecute(() -> craftAndCheckMelee(helper, player))
                .thenSucceed();
    }

    private static void craftAndCheckMelee(GameTestHelper helper, FakePlayer player) {
        ServerLevel level = helper.getLevel();
        var recipes = level.getRecipeManager();
        var recipe = recipes.byKey(TIE_SCALPEL).orElseThrow(() -> new IllegalStateException("Missing server recipe " + TIE_SCALPEL));
        ItemStack revolver = player.getMainHandItem();
        helper.assertTrue(RevolverItem.chambers(revolver) == 3, "The crafting input must have three loaded chambers");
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
        helper.assertTrue(RevolverItem.chambers(tied) == 3 && tied.hasCustomHoverName() && originalName.equals(tied.getHoverName()),
                "The output must keep the loaded chambers and custom name");
        CompoundTag outputTag = tied.getOrCreateTag();
        ItemStack reloaded = ItemStack.of(tied.save(new CompoundTag()));
        helper.assertTrue(ItemStack.isSameItemSameTags(GunAttachments.get(reloaded, GunAttachmentSlot.UNDERBARREL), scalpelInput),
                "The installed scalpel's custom name and item NBT must survive saving the gun");
        GunAttachments.set(reloaded, GunAttachmentSlot.UNDERBARREL, ItemStack.EMPTY);
        helper.assertTrue(!RevolverItem.hasScalpel(reloaded) && RevolverItem.chambers(reloaded) == 3,
                "Removing the saved attachment must keep loaded ammunition");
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
    }

    private static FakePlayer survivalPlayer(GameTestHelper helper) {
        FakePlayer player = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "RevolverFixture"));
        player.setGameMode(GameType.SURVIVAL);
        Vec3 position = helper.absoluteVec(new Vec3(2.5, 1.0, 1.5));
        player.setPos(position.x, position.y, position.z);
        player.setNoGravity(true);
        // The fixture stays unregistered; the sequences drive its normal server-side use and cooldown ticks.
        return player;
    }

    private static LivingEntity target(GameTestHelper helper) {
        LivingEntity target = helper.spawnWithNoFreeWill(EntityType.IRON_GOLEM, new BlockPos(2, 1, 6));
        target.setNoGravity(true);
        return target;
    }

    private static InteractionResult useMainHand(FakePlayer player) {
        return player.gameMode.useItem(player, player.serverLevel(), player.getMainHandItem(), InteractionHand.MAIN_HAND);
    }

    private static void startReload(GameTestHelper helper, FakePlayer player) {
        player.setShiftKeyDown(true);
        helper.assertTrue(useMainHand(player).consumesAction() && player.isUsingItem()
                        && player.getUsedItemHand() == InteractionHand.MAIN_HAND
                        && player.getUseItemRemainingTicks() == RELOAD_TICKS,
                "Sneak-use of the held revolver must start a 32-tick reload");
    }

    private static void fireAt(GameTestHelper helper, FakePlayer player, LivingEntity target) {
        player.setShiftKeyDown(false);
        player.lookAt(EntityAnchorArgument.Anchor.EYES, target.getBoundingBox().getCenter());
        helper.assertTrue(useMainHand(player).consumesAction(), "The server must accept normal use of the held revolver");
    }

    private static int chambers(FakePlayer player) {
        return RevolverItem.chambers(player.getMainHandItem());
    }

    private static double attackDamageWith(FakePlayer player, ItemStack held) {
        player.setItemInHand(InteractionHand.MAIN_HAND, held);
        player.doTick();
        return player.getAttributeValue(Attributes.ATTACK_DAMAGE);
    }
}
