package dev.twilightwonderland;

import dev.twilightwonderland.item.WonderlandItems;
import dev.twilightwonderland.sen.CheshireGuidance;
import dev.twilightwonderland.sen.PlayerSen;
import dev.twilightwonderland.sen.WonderlandParticles;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import twilightforest.world.registration.TFGenerationSettings;

/** Explicit fixture flag only; never compiled into a normal release. */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID)
public final class SenVisualFixture {
    private static ServerPlayer observer;
    private static int age;
    private static volatile String screenshot;

    @SubscribeEvent
    public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        var level = player.server.getLevel(TFGenerationSettings.DIMENSION_KEY);
        for (int x = -10; x <= 26; x++) for (int z = -4; z <= 32; z++) {
            level.setBlock(new BlockPos(x, 79, z), Blocks.GRASS_BLOCK.defaultBlockState(), 3);
            for (int y = 80; y < 92; y++) level.setBlock(new BlockPos(x, y, z), Blocks.AIR.defaultBlockState(), 3);
            if (x >= 6 && x <= 10) level.setBlock(new BlockPos(x, 79, z), Blocks.MOSSY_STONE_BRICKS.defaultBlockState(), 3);
            if ((x == 4 || x == 12) && z >= 10) {
                level.setBlock(new BlockPos(x, 80, z), Blocks.OAK_LEAVES.defaultBlockState(), 3);
                level.setBlock(new BlockPos(x, 81, z), Blocks.OAK_LEAVES.defaultBlockState(), 3);
            }
        }
        for (int x : new int[]{-4, 20}) for (int z : new int[]{14, 25}) {
            for (int y = 80; y <= 86; y++) level.setBlock(new BlockPos(x, y, z), Blocks.DARK_OAK_LOG.defaultBlockState(), 3);
            for (BlockPos pos : BlockPos.betweenClosed(new BlockPos(x - 3, 86, z - 3), new BlockPos(x + 3, 88, z + 3)))
                level.setBlock(pos, Blocks.OAK_LEAVES.defaultBlockState(), 3);
        }
        BlockPos treasure = new BlockPos(17, 80, 17);
        level.setBlock(treasure, Blocks.CHEST.defaultBlockState(), 3);
        ((RandomizableContainerBlockEntity) level.getBlockEntity(treasure))
                .setLootTable(new ResourceLocation("twilightforest", "chests/hill_1"), 42);
        player.setGameMode(GameType.CREATIVE);
        player.teleportTo(level, 8.5, 80, 8.5, 0, 0);
        player.getInventory().setItem(0, new ItemStack(WonderlandItems.DRINK_ME.get(), 5));
        player.getInventory().setItem(1, new ItemStack(WonderlandItems.EAT_ME.get(), 5));
        player.getInventory().selected = 0;
        PlayerSen.set(player, 100);
        observer = player;
        age = 0;
        System.out.println("SEN_VISUAL ready");
    }

    @SubscribeEvent
    public static void tick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || observer == null || observer.isRemoved()) return;
        age++;
        if (age == 100) screenshot = "sen-01-items.png";
        if (age == 120) PlayerSen.set(observer, 20);
        if (age == 220) {
            CheshireGuidance.createHint(observer).ifPresent(hint -> {
                observer.serverLevel().sendParticles(observer, WonderlandParticles.CHESHIRE_GRIN.get(), true,
                        hint.origin().x, hint.origin().y, hint.origin().z, 0,
                        hint.drift().x, hint.drift().y, hint.drift().z, 1);
                System.out.println("SEN_VISUAL hint=" + hint);
            });
        }
        if (age == 234) screenshot = "sen-02-grin-appear.png";
        if (age == 252) screenshot = "sen-03-grin-drift.png";
        if (age == 270) screenshot = "sen-04-grin-fade.png";
        if (age == 282) {
            observer.getInventory().selected = 1;
            new ItemStack(WonderlandItems.EAT_ME.get()).finishUsingItem(observer.level(), observer);
            System.out.println("SEN_VISUAL after cake=" + PlayerSen.get(observer));
        }
        if (age == 300) screenshot = "sen-05-restored.png";
    }

    @Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT)
    public static final class Client {
        @SubscribeEvent
        public static void tick(TickEvent.ClientTickEvent event) {
            if (event.phase != TickEvent.Phase.END) return;
            var minecraft = Minecraft.getInstance();
            minecraft.options.pauseOnLostFocus = false;
            if (minecraft.level == null) return;
            minecraft.options.guiScale().set(2);
            minecraft.options.renderDistance().set(6);
            if (screenshot != null) {
                String filename = screenshot;
                screenshot = null;
                Screenshot.grab(minecraft.gameDirectory, filename, minecraft.getMainRenderTarget(),
                        message -> System.out.println("SEN_VISUAL captured " + filename));
            }
        }
    }
}
