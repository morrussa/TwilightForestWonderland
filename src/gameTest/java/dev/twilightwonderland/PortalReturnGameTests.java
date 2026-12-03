package dev.twilightwonderland;

import dev.twilightwonderland.config.WonderlandConfig;
import dev.twilightwonderland.portal.WonderlandBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Rabbit;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.common.util.ITeleporter;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import twilightforest.block.TFPortalBlock;
import twilightforest.init.TFBlocks;
import twilightforest.world.NoReturnTeleporter;
import twilightforest.world.TFTeleporter;
import twilightforest.world.registration.TFGenerationSettings;

@GameTestHolder(TwilightWonderland.MOD_ID)
@PrefixGameTestTemplate(false)
public final class PortalReturnGameTests {
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void returnConfigControlsTravelAndPortalCreation(GameTestHelper helper) throws Exception {
        boolean originalSetting = WonderlandConfig.ALLOW_RETURN_FROM_WONDERLAND.get();
        try {
            helper.assertTrue(!originalSetting, "A new world's return setting must default to false");
            ServerLevel overworld = helper.getLevel();
            ServerLevel wonderland = overworld.getServer().getLevel(TFGenerationSettings.DIMENSION_KEY);
            helper.assertTrue(wonderland != null, "Twilight Forest dimension must be loaded");

            RecordingRabbit incoming = new RecordingRabbit(overworld);
            TFPortalBlock.attemptSendEntity(incoming, false, true);
            helper.assertTrue(incoming.destination == wonderland, "Entry must still target Wonderland");
            helper.assertTrue(incoming.teleporter instanceof TFTeleporter,
                    "Entry must preserve Twilight Forest's teleporter");

            BlockPos portalPos = helper.absolutePos(new BlockPos(2, 2, 2))
                    .atY(wonderland.getMinBuildHeight() + 32);
            for (BlockPos pos : BlockPos.betweenClosed(portalPos.offset(-1, 0, -1), portalPos.offset(2, 0, 2))) {
                wonderland.setBlockAndUpdate(pos, Blocks.GRASS_BLOCK.defaultBlockState());
            }
            helper.assertTrue(wonderland.getBlockState(portalPos).is(Blocks.GRASS_BLOCK),
                    "The test landing pad must be inside Wonderland's build height");
            var createPortal = TFTeleporter.class.getDeclaredMethod("makePortalAt", Level.class, BlockPos.class);
            createPortal.setAccessible(true);
            createPortal.invoke(incoming.teleporter, wonderland, portalPos);
            helper.assertTrue(wonderland.getBlockState(portalPos).is(Blocks.GRASS_BLOCK),
                    "Disabled return must leave the landing area without portal blocks");

            RecordingRabbit outgoing = new RecordingRabbit(wonderland);
            TFPortalBlock.attemptSendEntity(outgoing, false, true);
            helper.assertTrue(outgoing.teleporter.getPortalInfo(outgoing, overworld, ignored -> null) == null,
                    "An existing portal must not allow return");
            TFPortalBlock.attemptSendEntity(outgoing, true, true);
            helper.assertTrue(outgoing.teleporter.getPortalInfo(outgoing, overworld, ignored -> null) == null,
                    "Forced portal entry must not bypass disabled return");

            createPortal.invoke(new NoReturnTeleporter(), wonderland, portalPos);
            helper.assertTrue(wonderland.getBlockState(portalPos).is(Blocks.GRASS_BLOCK),
                    "Special entry paths must also respect disabled return");

            WonderlandConfig.ALLOW_RETURN_FROM_WONDERLAND.set(true);
            incoming = new RecordingRabbit(overworld);
            TFPortalBlock.attemptSendEntity(incoming, false, false);
            createPortal.invoke(incoming.teleporter, wonderland, portalPos);
            for (BlockPos pos : BlockPos.betweenClosed(portalPos, portalPos.offset(3, 0, 3))) {
                helper.assertTrue(wonderland.getBlockState(pos).is(WonderlandBlocks.RABBIT_PORTAL.get()),
                        "Enabled return must generate a portal even on the special no-return entry path");
            }

            createPortal.invoke(new TFTeleporter(false), overworld, portalPos);
            outgoing = new RecordingRabbit(wonderland);
            double scale = wonderland.dimensionType().coordinateScale();
            outgoing.setPos(portalPos.getX() / scale, portalPos.getY(), portalPos.getZ() / scale);
            TFPortalBlock.attemptSendEntity(outgoing, false, true);
            helper.assertTrue(outgoing.destination == overworld, "Enabled return must target the origin dimension");
            helper.assertTrue(outgoing.teleporter.getPortalInfo(outgoing, overworld, ignored -> null) != null,
                    "Enabled return must produce a real arrival location");

            WonderlandConfig.ALLOW_RETURN_FROM_WONDERLAND.set(false);
            outgoing = new RecordingRabbit(wonderland);
            TFPortalBlock.attemptSendEntity(outgoing, false, true);
            helper.assertTrue(outgoing.teleporter.getPortalInfo(outgoing, overworld, ignored -> null) == null,
                    "Turning the setting off must block return through an existing portal again");
            helper.succeed();
        } finally {
            WonderlandConfig.ALLOW_RETURN_FROM_WONDERLAND.set(originalSetting);
        }
    }

    /** Capture the real portal method's dispatch without moving entities outside the test arena. */
    private static final class RecordingRabbit extends Rabbit {
        private ServerLevel destination;
        private ITeleporter teleporter;

        private RecordingRabbit(Level level) {
            super(EntityType.RABBIT, level);
        }

        @Override
        public Entity changeDimension(ServerLevel destination, ITeleporter teleporter) {
            this.destination = destination;
            this.teleporter = teleporter;
            return this;
        }
    }
}
