package dev.twilightwonderland.morrow;

import com.mojang.logging.LogUtils;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.WonderlandLevels;
import dev.twilightwonderland.companion.CompanionVessel;
import dev.twilightwonderland.config.WonderlandConfig;
import dev.twilightwonderland.isolation.ForkLevel;
import dev.twilightwonderland.isolation.IsolationArea;
import dev.twilightwonderland.isolation.IsolationDirectory;
import dev.twilightwonderland.isolation.IsolationService;
import dev.twilightwonderland.item.WonderlandItems;
import dev.twilightwonderland.companion.RuleFortyTwo;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetChunkCacheRadiusPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import twilightforest.init.TFBlocks;

import javax.annotation.Nullable;
import java.io.IOException;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/** Turning the key near Wonderland's ceiling opens the way; the plaza always offers a free return. */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID)
public final class MorrowTravel {
    public static final BlockPos SPAWN = new BlockPos(0, 160, 0);
    public static final BlockPos RETURN = new BlockPos(0, 159, 3);
    static final String PREFIX = "message.twilight_wonderland.morrow.travel.";
    private static final String TRIP = "morrowTravel";
    private static final Map<ServerPlayer, Integer> CROUCH = new WeakHashMap<>();
    private static final Map<ServerPlayer, Ascent> ASCENTS = new WeakHashMap<>();
    private record Ascent(BlockPos root, @Nullable UUID branch, double y, boolean startedBelow) {}

    static void hint(ServerPlayer player, String key) {
        player.displayClientMessage(Component.translatable(PREFIX + key), true);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void use(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player instanceof FakePlayer
                || !WonderlandLevels.isWonderland(player.level()) || !player.isAlive()
                || event.getUseBlock() == Event.Result.DENY || event.getUseItem() == Event.Result.DENY) return;
        if (CompanionVessel.record(player).whiteRabbitSlain()) return;
        var level = player.serverLevel();
        // The spare used to be under her orchid. Personal unlock survives handover.
        if (player.isShiftKeyDown() && event.getItemStack().is(Items.GOLD_INGOT)
                && level.getBlockState(event.getPos()).is(Blocks.POTTED_BLUE_ORCHID)
                && !player.isSpectator() && level.mayInteract(player, event.getPos())
                && (CompanionVessel.record(player).morrowKeyGranted() || RuleFortyTwo.signedOff(player))) {
            event.setCancellationResult(InteractionResult.CONSUME);
            event.setCanceled(true);
            if (player.getInventory().hasAnyMatching(s -> s.is(WonderlandItems.MORROW_KEY.get()))) {
                hint(player, "already");
            } else if (player.getInventory().getFreeSlot() >= 0
                    && player.getInventory().add(new ItemStack(WonderlandItems.MORROW_KEY.get()))) {
                if (!player.getAbilities().instabuild) event.getItemStack().shrink(1);
                hint(player, "spare");
            } else hint(player, "full");
            return;
        }
        MorrowTravelStalk.plant(player, event);
    }

    @SubscribeEvent
    public static void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player)
                || player instanceof FakePlayer || player.connection == null || !player.isAlive()
                || player.isSpectator()) return;
        ServerLevel level = player.serverLevel();
        if (level.dimension().equals(Morrow.KEY)) {
            ASCENTS.remove(player);
            inMorrow(player, level);
        } else if (WonderlandLevels.isWonderland(level)) {
            CROUCH.remove(player);
            if (player.tickCount % 40 == 0) MorrowTravelStalk.discover(player);
            ascend(player, level);
        } else {
            ASCENTS.remove(player);
            CROUCH.remove(player);
        }
    }

    private static boolean canTravel(ServerPlayer player) {
        return !player.isPassenger() && !player.isVehicle() && !player.isSleeping()
                && !player.isOnPortalCooldown() && player.canChangeDimensions();
    }

    private static void ascend(ServerPlayer player, ServerLevel level) {
        var climb = MorrowTravelStalk.climb(level, player.blockPosition());
        if (climb == null || !player.onClimbable() || player.getAbilities().flying || player.isFallFlying()) {
            ASCENTS.remove(player);
            return;
        }
        BlockPos root = climb.root();
        UUID branch = level instanceof ForkLevel fork ? fork.branch : null;
        double y = player.getY();
        Ascent last = ASCENTS.get(player);
        double progress = climb.progress(y);
        boolean same = last != null && root.equals(last.root()) && java.util.Objects.equals(branch, last.branch());
        boolean below = progress < 0.8 || same && last.startedBelow();
        ASCENTS.put(player, new Ascent(root, branch, y, below));
        if (player.tickCount % 4 == 0 && progress > 0.2) {
            level.sendParticles(player, ParticleTypes.CLOUD, true, player.getX(), y + 1.6, player.getZ(),
                    (int) (progress * 7), 1.1, .6, 1.1, .015);
        }
        if (!same || !below || progress < 1 || y <= last.y() || !canTravel(player)) return;
        ASCENTS.remove(player);
        hint(player, atLimit(y, level.getMaxBuildHeight()) ? "key" : "higher");
    }

    private static void inMorrow(ServerPlayer player, ServerLevel level) {
        if (player.getY() < level.getMinBuildHeight() + 8
                && (!player.getAbilities().flying || player.getY() < level.getMinBuildHeight())) {
            CROUCH.remove(player);
            player.stopRiding();
            player.ejectPassengers();
            BlockPos landing = plaza(level, player);
            if (landing == null) {
                // A roof or a rebuilt plaza: check its surface instead of dropping into solid blocks.
                for (BlockPos pos : BlockPos.withinManhattan(SPAWN, 5, 0, 5)) {
                    BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, pos);
                    if (!top.below().equals(RETURN) && safe(level, player, top)) {
                        landing = top;
                        break;
                    }
                }
            }
            if (landing != null) transfer(player, level, landing);
            else if (!descend(player)) {
                // Both routes obstructed: hold above the void and retry without changing terrain.
                player.fallDistance = 0;
                player.setDeltaMovement(Vec3.ZERO);
                player.connection.teleport(player.getX(), level.getMinBuildHeight() + 16,
                        player.getZ(), player.getYRot(), 0);
                player.connection.send(new ClientboundSetEntityMotionPacket(player));
            }
            return;
        }
        // On old or damaged plazas a missing/covered stalk must not strand the visitor.
        BlockPos feet = player.blockPosition();
        if (!player.onGround() || !feet.closerThan(SPAWN, 6)) {
            CROUCH.remove(player);
            return;
        }
        boolean intact = level.getBlockState(RETURN).is(TFBlocks.HUGE_STALK.get())
                && level.isEmptyBlock(RETURN.above()) && level.isEmptyBlock(RETURN.above(2));
        boolean pad = intact ? feet.below().equals(RETURN) : feet.getY() == SPAWN.getY() && feet.distSqr(SPAWN) <= 4;
        if (pad && player.tickCount % 20 == 0) hint(player, "return");
        int ticks = held(CROUCH.getOrDefault(player, 0), pad && player.isShiftKeyDown() && canTravel(player));
        if (ticks >= 20) {
            CROUCH.remove(player);
            if (!descend(player)) hint(player, "retry");
        } else if (ticks == 0) CROUCH.remove(player);
        else CROUCH.put(player, ticks);
    }

    static int held(int previous, boolean crouchingOnPad) {
        return crouchingOnPad ? previous + 1 : 0;
    }

    @Nullable
    static UUID returnBranch(CompoundTag trip, IsolationDirectory.Region region, boolean automatic) {
        UUID saved = trip.hasUUID("Branch") ? trip.getUUID("Branch") : null;
        if (saved != null && trip.getLong("Epoch") == region.epoch
                && (saved.equals(region.retainedBranch) || region.branches.containsKey(saved))) return saved;
        return saved != null || automatic ? region.retainedBranch : null;
    }

    /** Resolve only a live, indexed history. Never reopen a retired UUID or skip a reset barrier. */
    private static boolean descend(ServerPlayer player) {
        ServerLevel target = player.server.getLevel(WonderlandLevels.KEY);
        if (target == null) return false;
        CompoundTag data = player.getPersistentData().getCompound(TwilightWonderland.MOD_ID);
        CompoundTag trip = data.getCompound(TRIP);
        boolean known = trip.contains("Root", Tag.TAG_LONG);
        BlockPos root = known ? BlockPos.of(trip.getLong("Root")) : target.getSharedSpawnPos();
        if (!target.getWorldBorder().isWithinBounds(root)) return false;
        IsolationArea area = IsolationArea.at(root);
        var service = IsolationService.get(player.server);
        var region = service.directory.region(area);
        if (region.resetting || IsolationService.readBarrier(target, new ChunkPos(root)) != null
                || service.isPreparing(player.getUUID())) return false;
        UUID branch = returnBranch(trip, region, WonderlandConfig.ISOLATION_ENABLED.get());
        if (branch != null) {
            if (service.directory.owning(branch).orElse(null) != region) return false;
            try {
                target = service.open(area, branch, region.epoch);
            } catch (IOException e) {
                LogUtils.getLogger().debug("Cannot reopen Morrow return scene {}", branch, e);
                return false;
            }
        }
        BlockPos landing = known ? nearby(target, player, trip.getBoolean("FromLedge") ? root : root.west(2), 7, area) : null;
        if (landing == null) {
            // The cloud or its branch may have disappeared while the player was in Morrow.
            for (BlockPos column : BlockPos.withinManhattan(root, 8, 0, 8)) {
                if (!area.equals(IsolationArea.at(column)) || !target.getWorldBorder().isWithinBounds(column)) continue;
                target.getChunk(column);
                BlockPos feet = target.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
                if (safe(target, player, feet)) {
                    landing = feet.immutable();
                    break;
                }
            }
        }
        if (landing == null || !transfer(player, target, landing)) return false;
        data.remove(TRIP);
        return true;
    }

    private static boolean transfer(ServerPlayer player, ServerLevel target, BlockPos feet) {
        boolean changing = player.serverLevel() != target;
        player.stopUsingItem();
        player.closeContainer();
        Vec3 at = Vec3.atBottomCenterOf(feet);
        // Use the same exact-ServerLevel path as IsolationTransferMixin, including Forge travel vetoes.
        player.teleportTo(target, at.x, at.y, at.z, player.getYRot(), 0);
        if (player.serverLevel() != target) return false;
        player.setDeltaMovement(Vec3.ZERO);
        player.fallDistance = 0;
        player.connection.send(new ClientboundSetEntityMotionPacket(player));
        if (changing) {
            int view = player.server.getPlayerList().getViewDistance();
            if (target instanceof ForkLevel) view = Math.min(view, WonderlandConfig.ISOLATION_VIEW_DISTANCE.get());
            player.connection.send(new ClientboundSetChunkCacheRadiusPacket(view));
            player.setPortalCooldown(20);
            CompanionVessel.syncLevelTransition(player);
        }
        return true;
    }

    static boolean atLimit(double feetY, int ceiling) {
        return feetY >= ceiling - 4 && feetY <= ceiling;
    }

    public static boolean enterWithKey(ServerPlayer player, InteractionHand hand) {
        if (player instanceof FakePlayer || !player.isAlive() || player.isSpectator()
                || CompanionVessel.record(player).whiteRabbitSlain()
                || !player.getItemInHand(hand).is(WonderlandItems.MORROW_KEY.get()) || !canTravel(player)) return false;
        ServerLevel level = player.serverLevel();
        if (!WonderlandLevels.isWonderland(level)) {
            hint(player, "elsewhere");
            return false;
        }
        if (!CompanionVessel.record(player).morrowKeyGranted() && !RuleFortyTwo.signedOff(player)) {
            hint(player, "unearned");
            return false;
        }
        if (!atLimit(player.getY(), level.getMaxBuildHeight())) {
            hint(player, "higher");
            return false;
        }
        var climb = MorrowTravelStalk.top(level, player.blockPosition());
        if (player.isFallFlying() || player.getAbilities().flying || !player.onGround()
                && (climb == null || !player.onClimbable())) {
            hint(player, "land");
            return false;
        }
        BlockPos root = climb == null ? player.blockPosition() : climb.root();
        if (!level.getWorldBorder().isWithinBounds(root)) return false;
        UUID branch = level instanceof ForkLevel fork ? fork.branch : null;
        IsolationArea area = IsolationArea.at(root);
        var service = IsolationService.get(player.server);
        if (level instanceof ForkLevel fork && !fork.area.equals(area)) return false;
        if (service.isPreparing(player.getUUID())) return false;
        var region = service.directory.region(area);
        if (region.resetting || IsolationService.readBarrier(level, new ChunkPos(root)) != null) return false;
        ServerLevel target = player.server.getLevel(Morrow.KEY);
        BlockPos landing = target == null ? null : plaza(target, player);
        if (landing == null) {
            hint(player, "unsafe");
            return false;
        }
        CompoundTag trip = new CompoundTag();
        trip.putLong("Root", root.asLong());
        if (climb == null) trip.putBoolean("FromLedge", true);
        trip.putLong("Epoch", region.epoch);
        if (branch != null) trip.putUUID("Branch", branch);
        if (!transfer(player, target, landing)) return false;
        player.getCooldowns().addCooldown(WonderlandItems.MORROW_KEY.get(), 20);
        player.playNotifySound(net.minecraft.sounds.SoundEvents.IRON_DOOR_OPEN,
                net.minecraft.sounds.SoundSource.PLAYERS, .45F, .65F);
        CompoundTag data = player.getPersistentData().getCompound(TwilightWonderland.MOD_ID);
        data.put(TRIP, trip);
        player.getPersistentData().put(TwilightWonderland.MOD_ID, data);
        hint(player, "arrived");
        return true;
    }

    @Nullable
    private static BlockPos plaza(ServerLevel level, ServerPlayer player) {
        return nearby(level, player, SPAWN, 5, null);
    }

    @Nullable
    private static BlockPos nearby(ServerLevel level, ServerPlayer player, BlockPos center, int radius,
                                   @Nullable IsolationArea area) {
        for (BlockPos column : BlockPos.withinManhattan(center, radius, 0, radius)) {
            if (area != null && !area.equals(IsolationArea.at(column))) continue;
            if (!level.getWorldBorder().isWithinBounds(column)
                    || area == null && (column.below().equals(RETURN) || column.distSqr(center) > radius * radius)) continue;
            level.getChunk(column);
            if (safe(level, player, column)) return column.immutable();
            if (area != null && safe(level, player, column.above())) return column.above();
            if (area != null && safe(level, player, column.below())) return column.below();
        }
        return null;
    }

    private static boolean safe(ServerLevel level, ServerPlayer player, BlockPos feet) {
        var standing = player.getDimensions(Pose.STANDING);
        Vec3 at = Vec3.atBottomCenterOf(feet);
        AABB box = standing.makeBoundingBox(at);
        if (feet.getY() <= level.getMinBuildHeight() || feet.getY() > level.getMaxBuildHeight()
                || !level.getWorldBorder().isWithinBounds(BlockPos.containing(box.minX, box.minY, box.minZ))
                || !level.getWorldBorder().isWithinBounds(BlockPos.containing(box.maxX, box.maxY, box.maxZ))) return false;
        BlockPos floor = feet.below();
        if (!level.getBlockState(floor).isFaceSturdy(level, floor, Direction.UP)
                || !level.noCollision(player, box) || level.containsAnyLiquid(box)) return false;
        for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(box.minX, box.minY - .1, box.minZ),
                BlockPos.containing(box.maxX, box.maxY, box.maxZ))) {
            var state = level.getBlockState(pos);
            if (!state.getFluidState().isEmpty() || state.is(BlockTags.PORTALS) || state.is(BlockTags.FIRE)
                    || state.is(BlockTags.CAMPFIRES) || state.is(Blocks.CACTUS) || state.is(Blocks.MAGMA_BLOCK)
                    || state.is(Blocks.POWDER_SNOW) || state.is(Blocks.SWEET_BERRY_BUSH)
                    || state.is(Blocks.WITHER_ROSE) || state.is(Blocks.POINTED_DRIPSTONE)) return false;
        }
        return true;
    }

    private MorrowTravel() {}
}
