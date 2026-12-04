package dev.twilightwonderland;

import com.mojang.authlib.GameProfile;
import dev.twilightwonderland.config.WonderlandConfig;
import dev.twilightwonderland.item.WonderlandItems;
import dev.twilightwonderland.sen.CheshireGuidance;
import dev.twilightwonderland.sen.PlayerSen;
import dev.twilightwonderland.sen.WonderlandParticles;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.TransientCraftingContainer;
import net.minecraft.world.item.*;
import net.minecraft.world.item.alchemy.PotionUtils;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import twilightforest.world.registration.TFGenerationSettings;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@GameTestHolder(TwilightWonderland.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SenGameTests {
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void drinkingAndEatingCompleteOnceAtFullHunger(GameTestHelper helper) {
        TestPlayer player = new TestPlayer(helper.getLevel());
        PlayerSen.set(player, 50);
        player.getFoodData().setFoodLevel(20);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(WonderlandItems.DRINK_ME.get(), 2));
        WonderlandItems.DRINK_ME.get().use(player.level(), player, InteractionHand.MAIN_HAND);
        for (int i = 0; i < 31; i++) player.useTick();
        helper.assertTrue(PlayerSen.get(player) == 50, "SEN must not change before drinking completes");
        player.useTick();
        helper.assertTrue(PlayerSen.get(player) == 30, "Drinking must reduce SEN exactly once");
        helper.assertTrue(player.getMainHandItem().getCount() == 1, "One drink must be consumed");
        helper.assertTrue(player.getInventory().countItem(Items.GLASS_BOTTLE) == 1, "A stacked drink must return one bottle");
        player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(WonderlandItems.EAT_ME.get(), 2));
        WonderlandItems.EAT_ME.get().use(player.level(), player, InteractionHand.OFF_HAND);
        for (int i = 0; i < 32; i++) player.useTick();
        helper.assertTrue(PlayerSen.get(player) == 50, "Offhand food must work at full hunger");
        helper.assertTrue(player.getOffhandItem().getCount() == 1, "One cake must be consumed");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void interruptedUseBoundsAndCreativeRemainders(GameTestHelper helper) {
        TestPlayer player = new TestPlayer(helper.getLevel());
        PlayerSen.set(player, 5);
        ItemStack drink = new ItemStack(WonderlandItems.DRINK_ME.get());
        player.setItemInHand(InteractionHand.MAIN_HAND, drink);
        drink.use(player.level(), player, InteractionHand.MAIN_HAND);
        for (int i = 0; i < 12; i++) player.useTick();
        player.releaseUsingItem();
        helper.assertTrue(PlayerSen.get(player) == 5 && drink.getCount() == 1, "Cancelled use must change nothing");
        ItemStack remainder = drink.finishUsingItem(player.level(), player);
        helper.assertTrue(PlayerSen.get(player) == 0 && remainder.is(Items.GLASS_BOTTLE), "Last drink must clamp at zero and become a bottle");
        PlayerSen.set(player, 95);
        player.getFoodData().setFoodLevel(10);
        new ItemStack(WonderlandItems.EAT_ME.get()).finishUsingItem(player.level(), player);
        helper.assertTrue(PlayerSen.get(player) == 100 && player.getFoodData().getFoodLevel() == 14, "Cake must clamp at 100 and feed the player");
        player.getAbilities().instabuild = true;
        ItemStack creativeDrink = new ItemStack(WonderlandItems.DRINK_ME.get());
        remainder = creativeDrink.finishUsingItem(player.level(), player);
        helper.assertTrue(remainder == creativeDrink && remainder.getCount() == 1 && PlayerSen.get(player) == 80,
                "Creative drinking changes SEN without consuming or producing a bottle");
        helper.assertTrue(player.getInventory().countItem(Items.GLASS_BOTTLE) == 0, "Creative drinking must not generate bottles");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void registeredRecipesRejectOtherPotions(GameTestHelper helper) {
        var manager = helper.getLevel().getRecipeManager();
        CraftingRecipe drink = (CraftingRecipe) manager.byKey(new ResourceLocation(TwilightWonderland.MOD_ID, "drink_me")).orElseThrow();
        CraftingRecipe cake = (CraftingRecipe) manager.byKey(new ResourceLocation(TwilightWonderland.MOD_ID, "eat_me")).orElseThrow();
        var grid = new TransientCraftingContainer(new AbstractContainerMenu(null, 0) {
            @Override public ItemStack quickMoveStack(net.minecraft.world.entity.player.Player player, int slot) { return ItemStack.EMPTY; }
            @Override public boolean stillValid(net.minecraft.world.entity.player.Player player) { return true; }
        }, 2, 2);
        grid.setItem(0, PotionUtils.setPotion(new ItemStack(Items.POTION), Potions.WATER));
        grid.setItem(1, new ItemStack(Items.RED_MUSHROOM));
        grid.setItem(3, new ItemStack(Items.SUGAR));
        helper.assertTrue(drink.matches(grid, helper.getLevel()), "Water bottle recipe must be usable in the player crafting grid");
        grid.setItem(0, PotionUtils.setPotion(new ItemStack(Items.POTION), Potions.HEALING));
        helper.assertTrue(!drink.matches(grid, helper.getLevel()), "Drink Me must not consume arbitrary potions");
        grid.setItem(0, new ItemStack(Items.WHEAT));
        grid.setItem(1, new ItemStack(Items.SWEET_BERRIES));
        grid.setItem(2, new ItemStack(Items.EGG));
        helper.assertTrue(cake.matches(grid, helper.getLevel()), "Cake recipe must be shapeless");
        helper.assertTrue(cake.assemble(grid, helper.getLevel().registryAccess()).getCount() == 2, "Cake recipe must produce two");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void treasureScanDoesNotGenerateLootOrChunks(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Vec3 eye = Vec3.atCenterOf(helper.absolutePos(new BlockPos(1, 5, 1)));
        BlockPos close = BlockPos.containing(eye).offset(6, 0, 0);
        BlockPos far = BlockPos.containing(eye).offset(10, 0, 0);
        BlockPos storage = BlockPos.containing(eye).offset(0, 0, 5);
        level.setBlock(storage, Blocks.BARREL.defaultBlockState(), 3);
        chest(level, close);
        chest(level, far);
        int loaded = level.getChunkSource().getLoadedChunksCount();
        helper.assertTrue(CheshireGuidance.findTarget(level, eye, 16).orElseThrow().equals(close), "Nearest unopened treasure must win over normal storage");
        helper.assertTrue(level.getChunkSource().getLoadedChunksCount() == loaded, "Hint search must not load chunks");
        var container = (RandomizableContainerBlockEntity) level.getBlockEntity(close);
        helper.assertTrue(container.saveWithoutMetadata().contains("LootTable"), "Searching must not unpack loot");
        container.unpackLootTable(null);
        helper.assertTrue(CheshireGuidance.findTarget(level, eye, 16).orElseThrow().equals(far), "Opened treasure must be excluded");
        level.removeBlock(far, false);
        helper.assertTrue(CheshireGuidance.findTarget(level, eye, 16).isEmpty(), "No hidden treasure means no direction");
        level.removeBlock(close, false);
        level.removeBlock(storage, false);
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void lowSenDimensionDirectionAndWalls(GameTestHelper helper) {
        ServerLevel level = helper.getLevel().getServer().getLevel(TFGenerationSettings.DIMENSION_KEY);
        BlockPos base = new BlockPos(8, 200, 8);
        clearCorridor(level, base);
        BlockPos target = base.offset(9, 1, 5);
        chest(level, target);
        TestPlayer player = new TestPlayer(level);
        player.setPos(Vec3.atBottomCenterOf(base));
        player.setYRot(0);
        PlayerSen.set(player, 30);
        var hint = CheshireGuidance.createHint(player).orElseThrow();
        helper.assertTrue(hint.drift().dot(Vec3.atCenterOf(target).subtract(hint.origin())) > 0, "Grin must drift toward real treasure");
        helper.assertTrue(hint.drift().length() > 2.9 && hint.drift().length() <= 3.001, "Clear route must drift three blocks");
        PlayerSen.set(player, 31);
        helper.assertTrue(CheshireGuidance.createHint(player).isEmpty(), "Above threshold must not hint");
        PlayerSen.set(player, 0);
        player.setGameMode(GameType.SPECTATOR);
        helper.assertTrue(CheshireGuidance.createHint(player).isEmpty(), "Spectators must not hint");
        player.setGameMode(GameType.SURVIVAL);
        for (int x = -1; x <= 1; x++) for (int y = 0; y < 4; y++) level.setBlock(base.offset(x, y, 1), Blocks.STONE.defaultBlockState(), 3);
        helper.assertTrue(CheshireGuidance.createHint(player).isEmpty(), "Do not spawn a grin inside the wall in front of the player");
        player.setServerLevel(helper.getLevel());
        helper.assertTrue(!CheshireGuidance.eligible(player), "Low SEN in the overworld must not hint");
        clearCorridor(level, base);
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void guidancePacketsArePrivateAndRateLimited(GameTestHelper helper) {
        ServerLevel level = helper.getLevel().getServer().getLevel(TFGenerationSettings.DIMENSION_KEY);
        BlockPos base = new BlockPos(40, 200, 8);
        level.setChunkForced(2, 0, true);
        level.setChunkForced(3, 0, true);
        clearCorridor(level, base);
        chest(level, base.offset(9, 1, 5));
        TestPlayer low = new TestPlayer(level), high = new TestPlayer(level);
        low.setPos(Vec3.atBottomCenterOf(base));
        high.setPos(low.position());
        PlayerSen.set(low, 20);
        PlayerSen.set(high, 100);
        helper.onEachTick(() -> {
            CheshireGuidance.tick(new TickEvent.PlayerTickEvent(TickEvent.Phase.END, low));
            CheshireGuidance.tick(new TickEvent.PlayerTickEvent(TickEvent.Phase.END, high));
        });
        helper.runAtTickTime(100, () -> {
            helper.assertTrue(low.grins().size() == 1, "Eligible player must receive one actual private particle packet; count="
                    + low.grins().size() + ", target=" + CheshireGuidance.findTarget(level, low.getEyePosition(), 32));
            helper.assertTrue(high.grins().isEmpty(), "High SEN neighbor must receive no grin packets");
            var packet = low.grins().get(0);
            helper.assertTrue(packet.getCount() == 0 && packet.getMaxSpeed() == 1, "Packet must preserve the exact drift vector");
        });
        helper.runAtTickTime(200, () -> {
            helper.assertTrue(low.grins().size() == 1, "Cooldown must prevent hints every tick");
            PlayerSen.set(low, 100);
        });
        helper.runAtTickTime(360, () -> {
            helper.assertTrue(low.grins().size() == 1 && high.grins().isEmpty(), "Restoring SEN must stop scheduled hints");
            clearCorridor(level, base);
            level.setChunkForced(2, 0, false);
            level.setChunkForced(3, 0, false);
            helper.succeed();
        });
    }

    private static void chest(ServerLevel level, BlockPos pos) {
        level.setBlock(pos, Blocks.CHEST.defaultBlockState(), 3);
        ((RandomizableContainerBlockEntity) level.getBlockEntity(pos))
                .setLootTable(new ResourceLocation("twilightforest", "chests/hill_1"), 42);
    }

    private static void clearCorridor(ServerLevel level, BlockPos base) {
        for (BlockPos pos : BlockPos.betweenClosed(base.offset(-2, 0, -2), base.offset(12, 4, 10)))
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
    }

    private static final class TestPlayer extends FakePlayer {
        private final List<Packet<?>> packets = new ArrayList<>();

        private TestPlayer(ServerLevel level) {
            super(level, new GameProfile(UUID.randomUUID(), "SenFixture"));
            connection = new ServerGamePacketListenerImpl(level.getServer(), new Connection(PacketFlow.SERVERBOUND), this) {
                @Override public void send(Packet<?> packet) { packets.add(packet); }
            };
        }

        private void useTick() {
            updateUsingItem(getUseItem());
        }

        private List<ClientboundLevelParticlesPacket> grins() {
            return packets.stream().filter(p -> p instanceof ClientboundLevelParticlesPacket)
                    .map(p -> (ClientboundLevelParticlesPacket) p)
                    .filter(p -> p.getParticle().getType() == WonderlandParticles.CHESHIRE_GRIN.get()).toList();
        }
    }
}
