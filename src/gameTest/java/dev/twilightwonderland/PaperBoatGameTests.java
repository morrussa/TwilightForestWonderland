package dev.twilightwonderland;

import com.mojang.authlib.GameProfile;
import dev.twilightwonderland.boat.BoatEntities;
import dev.twilightwonderland.boat.PaperBoat;
import dev.twilightwonderland.boat.PaperBoatColors;
import dev.twilightwonderland.item.WonderlandItems;
import net.minecraft.world.item.DyeColor;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.entity.vehicle.ChestBoat;
import net.minecraft.world.inventory.TransientCraftingContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import twilightforest.world.registration.TFGenerationSettings;

import java.util.List;
import java.util.UUID;

@GameTestHolder(TwilightWonderland.MOD_ID)
@PrefixGameTestTemplate(false)
public final class PaperBoatGameTests {
    @GameTest(template = "empty")
    public static void singleSheetFoldsIntoOnePaperBoat(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        var id = new ResourceLocation(TwilightWonderland.MOD_ID, "paper_boat");
        var recipe = (CraftingRecipe) level.getRecipeManager().byKey(id)
                .orElseThrow(() -> new IllegalStateException("Missing recipe " + id));
        var slots = NonNullList.withSize(4, ItemStack.EMPTY);
        var grid = new TransientCraftingContainer(helper.makeMockPlayer().inventoryMenu, 2, 2, slots);
        helper.assertFalse(recipe.matches(grid, level), "An empty grid must not craft a paper boat");
        slots.set(3, new ItemStack(Items.PAPER));
        helper.assertTrue(recipe.matches(grid, level), "One sheet must match in a 2 by 2 grid");
        ItemStack result = recipe.assemble(grid, level.registryAccess());
        helper.assertTrue(result.is(WonderlandItems.PAPER_BOAT.get()) && result.getCount() == 1,
                "One sheet must craft exactly one paper boat");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void placesWithClearanceAndCanBeBoarded(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos pool = new BlockPos(4, 1, 3);
        BlockPos obstruction = pool.north().above();
        helper.setBlock(pool, Blocks.WATER);
        helper.setBlock(obstruction, Blocks.STONE);
        Vec3 view = helper.absoluteVec(new Vec3(4.5, 2.6, 3.5));
        FakePlayer player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "PaperBoatFixture"));
        player.setGameMode(GameType.SURVIVAL);
        player.setPos(view.x, view.y, view.z);
        player.lookAt(EntityAnchorArgument.Anchor.EYES, helper.absoluteVec(new Vec3(4.5, 1.7, 3.5)));
        ItemStack item = new ItemStack(WonderlandItems.PAPER_BOAT.get());
        player.setItemInHand(InteractionHand.MAIN_HAND, item);
        helper.assertTrue(item.use(level, player, InteractionHand.MAIN_HAND).getResult() == InteractionResult.FAIL
                        && item.getCount() == 1, "A hull collision must reject placement without consuming the paper boat");

        helper.setBlock(obstruction, Blocks.AIR);
        helper.assertTrue(item.use(level, player, InteractionHand.MAIN_HAND).getResult().consumesAction() && item.isEmpty(),
                "A valid use must consume one paper boat");
        var boats = level.getEntitiesOfClass(PaperBoat.class, new AABB(helper.absolutePos(pool)).inflate(1.0));
        helper.assertTrue(boats.size() == 1, "The server must spawn the registered paper hull");
        PaperBoat boat = boats.get(0);
        try {
            helper.assertTrue(boat.interact(player, InteractionHand.MAIN_HAND).consumesAction()
                            && player.getVehicle() == boat, "The normal interaction must board the paper boat");
        } finally {
            player.stopRiding();
            boat.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void onlyWetWonderlandWoodenBoatsSink(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        for (var dimension : List.of(WonderlandLevels.KEY, Level.OVERWORLD, TFGenerationSettings.DIMENSION_KEY)) {
            ServerLevel level = server.getLevel(dimension);
            helper.assertTrue(level != null, "Missing boat test dimension " + dimension.location());
            checkPool(helper, level);
        }
        helper.succeed();
    }

    private static void checkPool(GameTestHelper helper, ServerLevel level) {
        BlockPos testOrigin = helper.absolutePos(new BlockPos(2, 2, 2));
        // Keep the basin high above terrain and fully within one loaded chunk in each dimension.
        var poolCenter = new BlockPos((testOrigin.getX() & ~15) + 8, level.getMaxBuildHeight() - 12,
                (testOrigin.getZ() & ~15) + 8);
        var cells = BlockPos.betweenClosed(poolCenter.offset(-2, 0, -2), poolCenter.offset(2, 4, 2));
        for (BlockPos pos : cells) {
            helper.assertTrue(level.isEmptyBlock(pos), "Boat test needs an empty sky basin in " + level.dimension().location());
        }
        try {
            for (BlockPos pos : cells) {
                level.setBlock(pos, Blocks.WATER.defaultBlockState(), Block.UPDATE_KNOWN_SHAPE);
            }
            BlockPos top = poolCenter.above(4);
            double surface = level.getFluidState(top).getHeight(level, top);
            Vec3 start = Vec3.atBottomCenterOf(top).add(0.0D, surface - 0.3D, 0.0D);
            boolean wonderland = WonderlandLevels.isWonderland(level);
            checkBuoyancy(helper, new Boat(EntityType.BOAT, level), start, wonderland);
            if (wonderland) {
                Boat raft = new Boat(EntityType.BOAT, level);
                raft.setVariant(Boat.Type.BAMBOO);
                checkBuoyancy(helper, raft, start, false);
                checkBuoyancy(helper, new ChestBoat(EntityType.CHEST_BOAT, level), start, false);
                checkBuoyancy(helper, new PaperBoat(BoatEntities.PAPER_BOAT.get(), level), start, false);

                Boat dry = new Boat(EntityType.BOAT, level);
                dry.moveTo(Vec3.atBottomCenterOf(top).add(0.0D, surface + 0.02D, 0.0D));
                dry.tick();
                helper.assertTrue(!dry.isInWater() && Math.abs(dry.getDeltaMovement().y + 0.04D) < 1.0E-5D,
                        "A water block under a dry hull does not count as fluid contact");
            }
        } finally {
            for (BlockPos pos : cells) {
                level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_KNOWN_SHAPE);
            }
        }
    }

    private static void checkBuoyancy(GameTestHelper helper, Boat boat, Vec3 start, boolean shouldSink) {
        boat.moveTo(start);
        boat.tick();
        String where = boat.getType() + "/" + boat.getVariant() + " in " + boat.level().dimension().location();
        helper.assertTrue(boat.isInWater(), "Expected true water contact for " + where);
        if (shouldSink) {
            double firstStep = start.y - boat.getY();
            helper.assertTrue(firstStep > 0.0D && firstStep < 0.12D, "First sink tick must not teleport " + where);
        }
        // Drive the real physics without advancing level ticks or spawning fixture boats into the world.
        for (int tick = 1; tick < 24; tick++) {
            boat.tick();
        }
        double descent = start.y - boat.getY();
        helper.assertTrue(shouldSink ? boat.isUnderWater() && descent > 1.0D
                        : !boat.isUnderWater() && Math.abs(descent) < 0.15D,
                "Unexpected buoyancy for " + where + ": Y drop=" + descent);
        if (boat instanceof PaperBoat paper) {
            helper.assertTrue(paper.hullLift(1.0F) >= 0.30F && paper.getPassengersRidingOffset() == paper.hullLift(1.0F),
                    "The folded hull and its seat must rise together at the surface");
        }
    }

    @GameTest(template = "empty")
    public static void paperBoatKeepsItsTypeAndNeverDropsWood(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos floor = new BlockPos(3, 1, 3);
        helper.setBlock(floor, Blocks.STONE);
        PaperBoat boat = new PaperBoat(BoatEntities.PAPER_BOAT.get(), level);
        boat.moveTo(Vec3.atBottomCenterOf(helper.absolutePos(floor).above()));
        CompoundTag saved = new CompoundTag();
        helper.assertTrue(boat.save(saved), "A paper boat must be saveable");
        PaperBoat restored = (PaperBoat) EntityType.create(saved, level)
                .orElseThrow(() -> new IllegalStateException("Could not reload the paper boat"));
        helper.assertTrue(restored.getType() == BoatEntities.PAPER_BOAT.get()
                        && restored.getUUID().equals(boat.getUUID()) && restored.position().equals(boat.position()),
                "NBT must restore the custom type, UUID and position");
        helper.assertTrue(restored.getPickResult().is(WonderlandItems.PAPER_BOAT.get()), "Pick block must give a paper boat");

        var nearby = restored.getBoundingBox().inflate(1.0D);
        try {
            // At the moment of landing, a vanilla boat with fallDistance > 3 would break into wood.
            restored.fallDistance = 4.0F;
            restored.tick();
            helper.assertTrue(restored.onGround() && restored.fallDistance == 0.0F && !restored.isRemoved()
                            && level.getEntitiesOfClass(ItemEntity.class, nearby).isEmpty(),
                    "A hard landing must not shatter a paper boat into wooden materials");

            restored.hurt(level.damageSources().generic(), 5.0F);
            var drops = level.getEntitiesOfClass(ItemEntity.class, nearby);
            boolean dropsEnabled = level.getGameRules().getBoolean(GameRules.RULE_DOENTITYDROPS);
            helper.assertTrue(restored.isRemoved() && (dropsEnabled
                            ? drops.size() == 1 && drops.get(0).getItem().is(WonderlandItems.PAPER_BOAT.get())
                            : drops.isEmpty()),
                    "Breaking a paper boat may only drop its own item, subject to doEntityDrops");
        } finally {
            level.getEntitiesOfClass(ItemEntity.class, nearby).forEach(Entity::discard);
            restored.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void dyeAndSneakPickupPreservePaperBoatColor(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos floor = new BlockPos(3, 1, 3);
        helper.setBlock(floor, Blocks.STONE);

        PaperBoat boat = new PaperBoat(BoatEntities.PAPER_BOAT.get(), level);
        boat.moveTo(Vec3.atBottomCenterOf(helper.absolutePos(floor).above()));
        level.addFreshEntity(boat);

        FakePlayer player = new FakePlayer(level, new GameProfile(UUID.randomUUID(), "PaperBoatDyeFixture"));
        player.setGameMode(GameType.SURVIVAL);
        player.setPos(boat.getX(), boat.getY(), boat.getZ() + 1.2D);

        try {
            ItemStack dye = new ItemStack(Items.PINK_DYE);
            player.setItemInHand(InteractionHand.MAIN_HAND, dye);
            helper.assertTrue(boat.interact(player, InteractionHand.MAIN_HAND).consumesAction()
                            && dye.isEmpty()
                            && boat.getPaperColor() == DyeColor.PINK.getId(),
                    "Using dye on a paper boat must consume one dye and tint the boat");

            CompoundTag saved = new CompoundTag();
            helper.assertTrue(boat.save(saved), "A dyed paper boat must save cleanly");
            PaperBoat reloaded = (PaperBoat) EntityType.create(saved, level)
                    .orElseThrow(() -> new IllegalStateException("Could not reload dyed paper boat"));
            helper.assertTrue(reloaded.getPaperColor() == DyeColor.PINK.getId(),
                    "NBT must preserve the dyed paper boat color");

            player.setShiftKeyDown(true);
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            helper.assertTrue(boat.interact(player, InteractionHand.MAIN_HAND).consumesAction() && boat.isRemoved(),
                    "Sneak-interacting with an empty paper boat must fold and pick it up");

            ItemStack pickedUp = player.getInventory().items.stream()
                    .filter(s -> s.is(WonderlandItems.PAPER_BOAT.get()))
                    .findFirst()
                    .orElse(ItemStack.EMPTY);
            helper.assertTrue(!pickedUp.isEmpty() && PaperBoatColors.getColor(pickedUp) == DyeColor.PINK.getId(),
                    "Picked-up paper boat item must keep its dyed color");
        } finally {
            boat.discard();
        }
        helper.succeed();
    }
}
