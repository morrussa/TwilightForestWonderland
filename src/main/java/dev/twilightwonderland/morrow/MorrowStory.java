package dev.twilightwonderland.morrow;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.companion.*;
import dev.twilightwonderland.decor.*;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.Map;
import java.util.WeakHashMap;

@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID)
public final class MorrowStory {
    private static final BlockPos HOME = new BlockPos(-10, 161, -6);
    private static final BlockPos CHAIR = new BlockPos(128, 160, 11);
    private static final BlockPos TEA = new BlockPos(-12, 161, -9);
    private static final String HEARD = "twilight_wonderland:morrow_first_bell";
    private static final BlockPos LEFT = new BlockPos(-140, 161, 23), RIGHT = LEFT.east(2);
    private static final Map<ServerPlayer, Visit> VISITS = new WeakHashMap<>();
    private static final class Visit {
        boolean asked, waiting, home, borrowed, stood, called, read, tea;
        int lookout, chair, bell, lastTalk = -1200;
        SwingSeatEntity seat;
    }

    private static void line(ServerPlayer p, String name) {
        p.displayClientMessage(Component.translatable("morrow.twilight_wonderland." + name), false);
    }

    public static boolean talk(ServerPlayer p) {
        if (!Morrow.in(p.level())) return false;
        if (!p.isAlive() || p.isSpectator() || !SevenCursesWatch.isWatchActive(p)) return true;
        Visit visit = VISITS.computeIfAbsent(p, k -> new Visit());
        if (p.tickCount - visit.lastTalk < 15) return true;
        visit.lastTalk = p.tickCount;
        String name = visit.waiting ? "here" : !visit.asked ? "where" : "far";
        if (!visit.waiting) {
            if (Math.hypot(p.getX(), p.getZ() + 128) < 42) name = "tower";
            else if (p.position().horizontalDistance() < 42 && (visit.asked || visit.home)) name = "street";
        }
        line(p, name);
        visit.waiting = false;
        visit.asked = true;
        return true;
    }

    @SubscribeEvent
    public static void chair(PlayerInteractEvent.RightClickBlock event) {
        if (!Morrow.in(event.getLevel()) || !event.getItemStack().isEmpty()
                || event.getHand() != InteractionHand.MAIN_HAND || event.getEntity().isSpectator()) return;
        boolean tea = event.getPos().equals(TEA) && event.getLevel().getBlockState(TEA).is(Blocks.FLOWER_POT);
        boolean seal = event.getPos().equals(CHAIR.south().above(2))
                && event.getLevel().getBlockState(event.getPos()).is(MorrowBlocks.BROKEN_CREST.get());
        boolean chair = (event.getPos().equals(CHAIR) || event.getPos().equals(CHAIR.above()))
                && event.getLevel().getBlockState(CHAIR).is(Blocks.LIGHT_BLUE_WOOL);
        if (!chair && !seal && !tea) return;
        if (event.getEntity() instanceof ServerPlayer p && SevenCursesWatch.isWatchActive(p)) {
            var visit = VISITS.computeIfAbsent(p, k -> new Visit());
            if (tea) {
                if (!visit.tea) line(p, "cup");
                visit.tea = true;
            } else if (seal) {
                if (!visit.read) line(p, visit.tea ? "seal" : "gap");
                visit.read = true;
            } else if (visit.chair == 0) {
                line(p, "chair");
                visit.chair = 40;
            }
        }
        event.setCancellationResult(InteractionResult.sidedSuccess(event.getLevel().isClientSide));
        event.setCanceled(true);
    }

    @SubscribeEvent
    public static void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p)
                || p.tickCount % 5 != 0 || !Morrow.in(p.level()) || !p.isAlive() || p.isSpectator()) return;
        var visit = VISITS.computeIfAbsent(p, k -> new Visit());
        if (visit.bell > 0 && (visit.bell -= 5) == 0 && RuleFortyTwo.signedOff(p)) {
            var saved = p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
            if (!saved.getBoolean(HEARD)) {
                p.playNotifySound(SoundEvents.BELL_BLOCK, SoundSource.AMBIENT, .68F, .53F);
                saved.putBoolean(HEARD, true);
                p.getPersistentData().put(Player.PERSISTED_NBT_TAG, saved);
            }
        }
        if (visit.seat != null && (!(p.getVehicle() instanceof SwingSeatEntity) || !visit.seat.isVehicle()))
            stand(p, visit);
        if (!SevenCursesWatch.isWatchActive(p) || CompanionVessel.isEmbodiedAsRabbit(p)) return;
        if (visit.chair > 0 && (visit.chair -= 5) == 0) line(p, "once");
        if (!visit.home && HOME.closerToCenterThan(p.position(), 4) && p.level().getBlockState(HOME).is(Blocks.POTTED_BLUE_ORCHID)) {
            visit.home = true;
            line(p, "key");
        }
        boolean lookout = p.getY() >= 169 && p.getY() < 173 && p.getX() >= -149 && p.getX() < -133
                && p.getZ() >= 26 && p.getZ() < 33;
        visit.lookout = lookout ? visit.lookout + 5 : 0;
        if (visit.lookout >= 840 && p.tickCount - visit.lastTalk >= 1200 && !visit.called) {
            visit.called = true;
            visit.waiting = true;
            line(p, "there");
        }
        if (visit.seat == null && p.getVehicle() instanceof SwingSeatEntity seat && p.tickCount % 20 == 0) {
            if (seat.anchorPos().equals(LEFT)) join(p, visit, RIGHT);
            else if (seat.anchorPos().equals(RIGHT)) join(p, visit, LEFT);
        }
    }

    private static void join(ServerPlayer p, Visit visit, BlockPos at) {
        var level = p.serverLevel();
        var state = level.getBlockState(at);
        if (!state.is(WonderlandDecorContent.WONDERLAND_SWING.get()) || state.getValue(WonderlandSwingBlock.BROKEN)
                || !level.getEntitiesOfClass(SwingSeatEntity.class, WonderlandSwingBlock.seatSearchBox(at),
                seat -> seat.anchorPos().equals(at)).isEmpty()) return;
        var rabbit = CompanionVessel.active(p);
        boolean borrowed = rabbit == null;
        if (borrowed) rabbit = CompanionVessel.manifest(p, Vec3.atBottomCenterOf(at.south().below()));
        if (rabbit == null || rabbit.isPassenger() || rabbit.level() != level) return;
        var seat = SwingSeatEntity.createAt(level, at, state.getValue(WonderlandSwingBlock.FACING),
                WonderlandSwingBlockEntity.findBeamHeight(level, at));
        if (seat != null && level.addFreshEntity(seat) && rabbit.startRiding(seat, true)) {
            visit.seat = seat;
            visit.borrowed = borrowed;
            visit.stood = !rabbit.seated();
            if (visit.stood) CompanionVessel.toggleSitFollow(p, rabbit, false);
            rabbit.setYRot(0);
        } else if (borrowed) CompanionVessel.recall(p, true);
    }

    private static void stand(ServerPlayer p, Visit visit) {
        var rabbit = CompanionVessel.active(p);
        if (rabbit != null && visit.seat != null) {
            if (rabbit.getVehicle() == visit.seat) rabbit.stopRiding();
            if (visit.stood && rabbit.seated()) CompanionVessel.toggleSitFollow(p, rabbit, false);
            if (visit.borrowed) CompanionVessel.recall(p, true);
        }
        visit.seat = null;
    }

    private static void leave(ServerPlayer p) {
        var visit = VISITS.remove(p);
        if (visit != null) stand(p, visit);
    }

    @SubscribeEvent public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) leave(p);
    }

    @SubscribeEvent public static void change(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) {
            leave(p);
            if (event.getTo().equals(Morrow.KEY) && RuleFortyTwo.signedOff(p))
                VISITS.computeIfAbsent(p, k -> new Visit()).bell = 60;
        }
    }
}
