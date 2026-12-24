package dev.twilightwonderland.hatter;

import com.mojang.brigadier.context.CommandContext;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.WonderlandLevels;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * Registers Mad Hatter entity type, attributes, MushroomTower Floor-5 Tea Deck move-in,
 * and {@code /wonderland hatter summon}.
 */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID)
public final class MadHatterEntities {
    private static final DeferredRegister<EntityType<?>> TYPES =
            DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, TwilightWonderland.MOD_ID);

    public static final RegistryObject<EntityType<MadHatterEntity>> MAD_HATTER = TYPES.register("mad_hatter",
            () -> EntityType.Builder.of(MadHatterEntity::new, MobCategory.MISC)
                    .sized(0.62F, 1.72F)
                    .clientTrackingRange(8)
                    .build(TwilightWonderland.MOD_ID + ":mad_hatter"));

    /**
     * Candidate open floor tiles on Six O'Clock MushroomTower Floor 5 (Tea Party Deck, y = anchor + 46).
     * Never depends on intact chairs or tables: simply finds the first loaded solid standing spot!
     */
    private static final int[][] TEA_DECK_CANDIDATES = {
            {0, 46, 20},
            {0, 46, 30},
            {4, 46, 25},
            {-4, 46, 25},
            {0, 46, 17},
            {3, 46, 29},
            {-3, 46, 29}
    };

    public static void register(IEventBus bus) {
        TYPES.register(bus);
        bus.addListener(MadHatterEntities::attributes);
    }

    private static void attributes(EntityAttributeCreationEvent event) {
        event.put(MAD_HATTER.get(), MadHatterEntity.attributes().build());
    }

    /** Moves Mad Hatter onto Floor 5 of a Six O'Clock Mushroom Tower safely, resilient to player remodels. */
    public static boolean moveIn(ServerLevel level, BlockPos anchor) {
        if (!WonderlandLevels.isWonderland(level)) return false;
        for (int[] off : TEA_DECK_CANDIDATES) {
            BlockPos at = anchor.offset(off[0], off[1], off[2]);
            if (!level.hasChunkAt(at) || !level.areEntitiesLoaded(new ChunkPos(at).toLong())) continue;
            if (!level.getBlockState(at.below()).isSolidRender(level, at.below())) continue;
            if (!level.getFluidState(at).isEmpty()) continue;

            MadHatterEntity hatter = MAD_HATTER.get().create(level);
            if (hatter == null) return false;
            hatter.setHomePos(at);
            hatter.moveTo(at.getX() + 0.5D, at.getY(), at.getZ() + 0.5D, 180.0F, 0.0F);
            if (level.noCollision(hatter) && level.addFreshEntity(hatter)) {
                return true;
            }
        }
        return false;
    }

    @SubscribeEvent
    public static void registerCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("wonderland")
                .then(Commands.literal("hatter")
                        .requires(src -> src.hasPermission(2))
                        .then(Commands.literal("summon").executes(MadHatterEntities::summonNearPlayer))));
    }

    private static int summonNearPlayer(CommandContext<CommandSourceStack> ctx) {
        try {
            ServerPlayer player = ctx.getSource().getPlayerOrException();
            ServerLevel level = player.serverLevel();
            Vec3 look = player.getLookAngle();
            Vec3 flat = new Vec3(look.x, 0.0D, look.z);
            if (flat.lengthSqr() < 1.0E-4D) flat = new Vec3(0.0D, 0.0D, 1.0D);
            else flat = flat.normalize();
            Vec3 target = player.position().add(flat.scale(2.4D));
            MadHatterEntity hatter = MAD_HATTER.get().create(level);
            if (hatter == null) return 0;
            hatter.setHomePos(BlockPos.containing(target));
            hatter.moveTo(target.x, player.getY(), target.z, player.getYRot() + 180.0F, 0.0F);
            level.addFreshEntity(hatter);
            player.sendSystemMessage(Component.translatable("command.twilight_wonderland.hatter.summoned")
                    .withStyle(ChatFormatting.LIGHT_PURPLE));
            return 1;
        } catch (Exception e) {
            return 0;
        }
    }

    private MadHatterEntities() {}
}
