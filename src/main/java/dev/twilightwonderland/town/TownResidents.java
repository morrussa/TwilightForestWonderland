package dev.twilightwonderland.town;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.WonderlandLevels;
import dev.twilightwonderland.worldgen.MushroomTower;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityAttributeCreationEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID)
public final class TownResidents {
    private static final DeferredRegister<EntityType<?>> TYPES =
            DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, TwilightWonderland.MOD_ID);
    public static final RegistryObject<EntityType<Capfolk>> CAPFOLK = TYPES.register("capfolk",
            () -> EntityType.Builder.of(Capfolk::new, MobCategory.MISC).sized(.68F, 1.56F)
                    .clientTrackingRange(6).build(TwilightWonderland.MOD_ID + ":capfolk"));

    public static void register(IEventBus bus) {
        TYPES.register(bus);
        bus.addListener(TownResidents::attributes);
    }

    private static void attributes(EntityAttributeCreationEvent event) {
        event.put(CAPFOLK.get(), Capfolk.attributes().build());
    }

    @SubscribeEvent public static void visit(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player)
                || player.tickCount % 40 != 0 || !WonderlandLevels.isWonderland(player.level())) return;
        visit(player.serverLevel(), player.chunkPosition());
    }

    /** Look up just this chunk's references. Never load a distant shop or maintain a global NPC list. */
    public static void visit(ServerLevel level, ChunkPos pos) {
        LevelChunk chunk = level.getChunkSource().getChunkNow(pos.x, pos.z);
        if (chunk == null) return;
        chunk.getAllReferences().forEach((structure, refs) -> {
            if (structure instanceof MushroomTower tower) {
                for (long ref : refs) {
                    LevelChunk center = level.getChunkSource().getChunkNow(ChunkPos.getX(ref), ChunkPos.getZ(ref));
                    if (center != null) tower.populate(level, center);
                }
            }
        });
    }

    public static boolean moveIn(ServerLevel level, BlockPos anchor, TownAddress address) {
        BlockPos at = anchor.offset(address.shop());
        if (!WonderlandLevels.isWonderland(level) || !level.hasChunkAt(at) || !level.areEntitiesLoaded(new ChunkPos(at).toLong())
                || !level.getBlockState(at.below()).isSolidRender(level, at.below())
                || !level.getFluidState(at).isEmpty()) return false;
        Capfolk resident = CAPFOLK.get().create(level);
        if (resident == null) return false;
        resident.setHome(anchor, address);
        resident.moveTo(at.getX() + .5, at.getY(), at.getZ() + .5, address.facing().toYRot(), 0);
        return level.noCollision(resident) && level.addFreshEntity(resident);
    }

    private TownResidents() {}
}
