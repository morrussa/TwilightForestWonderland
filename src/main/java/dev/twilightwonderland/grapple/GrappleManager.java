package dev.twilightwonderland.grapple;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.companion.PocketWatchSounds;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Server-authoritative state machine for Mad Hatter's dual-mode Grappling Hook (留座针).
 * Solid-blocks-only latching (never attaches to entities/mobs for full modpack compatibility),
 * Pehkui-aware clearance/hitbox checks, and fair fall-distance arrest that respects Lich Stage II
 * 1.9x fall damage, Alice Shoes, and NagaAirMemory.
 */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID)
public final class GrappleManager {

    public enum Phase {
        IDLE,
        SWINGING,
        SEAT_ANCHORED,
        SEAT_PULLING
    }

    public static final class State {
        public Phase phase = Phase.IDLE;
        public GrappleMode mode = GrappleMode.SWING;
        public Vec3 anchorPos = Vec3.ZERO;
        @Nullable public BlockPos anchorBlock;
        public Direction anchorFace = Direction.UP;
        public double ropeLength;
        public double maxTetherLength = GrappleConfig.BASE_TETHER_MAX_LENGTH;
        public int activeTicks;
        public int pullBackTicks;
        public int blockedTicks;
        public int cooldownTicks;
        public int maxCooldownTicks;
        public double distanceTraveled;
        public Vec3 lastPos = Vec3.ZERO;
        public float strafeInput;
        public float forwardInput;
        public boolean jumpQueued;
        public boolean rightArm = true;
        public float tension;
    }

    private static final Map<UUID, State> STATES = new ConcurrentHashMap<>();

    public static State stateFor(UUID playerId) {
        return STATES.computeIfAbsent(playerId, id -> new State());
    }

    @Nullable
    public static State getExisting(UUID playerId) {
        return STATES.get(playerId);
    }

    /** Immediately detaches any active grapple or seat-anchor (used on cinematics, teleport, death, flight). */
    public static void forceDetach(ServerPlayer player, boolean silent) {
        State st = STATES.get(player.getUUID());
        if (st == null || st.phase == Phase.IDLE) return;
        st.phase = Phase.IDLE;
        st.anchorBlock = null;
        st.activeTicks = 0;
        st.pullBackTicks = 0;
        st.blockedTicks = 0;
        st.jumpQueued = false;
        st.tension = 0.0F;
        if (!silent) {
            player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.SHEEP_SHEAR, SoundSource.PLAYERS, 0.55F, 1.35F);
        }
        sync(player, st);
    }

    // ── Player Action Handlers (called from GrappleNetwork on server thread) ──

    public static void handleToggleMode(ServerPlayer player, InteractionHand hand) {
        ItemStack stack = resolveHookStack(player, hand);
        if (stack.isEmpty()) return;
        State st = stateFor(player.getUUID());
        GrappleMode next = HatterGrappleHookItem.toggleMode(stack);
        st.mode = next;
        // Switching away from active swing cleanly releases; switching mode while Seat-Anchored keeps the
        // reserved seat intact ONLY if still in hotbar — actually per design, switching mode does not delete
        // a reserved seat if you switch back, OR switching to Swing lets you swing while seat waits?
        // To keep visual/mental model crystal clear (one active thread at a time), switching out of active
        // SWING detaches swing; switching from SEAT_ANCHOR while anchored keeps the seat until cut OR fired.
        if (st.phase == Phase.SWINGING) {
            finishSwing(player, st, GrapplePhysics.DetachReason.RELEASED_BY_PLAYER, false);
        } else {
            sync(player, st);
        }
        if (PocketWatchSounds.TICK.isPresent()) {
            player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                    PocketWatchSounds.TICK.get(), SoundSource.PLAYERS, 0.72F, next == GrappleMode.SWING ? 1.18F : 0.86F);
        } else {
            player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.LEVER_CLICK, SoundSource.PLAYERS, 0.55F, next == GrappleMode.SWING ? 1.35F : 0.92F);
        }
        Component label = Component.translatable(next == GrappleMode.SWING
                ? "hud.twilight_wonderland.grapple.mode.swing"
                : "hud.twilight_wonderland.grapple.mode.seat_anchor")
                .withStyle(next == GrappleMode.SWING ? ChatFormatting.GOLD : ChatFormatting.RED);
        player.displayClientMessage(Component.translatable("message.twilight_wonderland.grapple.mode_switched", label), true);
    }

    public static void handleFireOrInteract(ServerPlayer player, InteractionHand hand, boolean sneak, boolean quickTrigger) {
        if (!canOperate(player)) return;
        ItemStack stack = resolveHookStack(player, hand);
        if (stack.isEmpty()) return;
        State st = stateFor(player.getUUID());
        GrappleMode mode = HatterGrappleHookItem.getMode(stack);
        st.mode = mode;
        st.rightArm = isRightArm(player, hand, stack);

        // Quick-grapple convenience: if a Seat-Anchor is ALREADY planted, quick trigger pulls you back immediately!
        if (st.phase == Phase.SEAT_ANCHORED && (quickTrigger || mode == GrappleMode.SEAT_ANCHOR)) {
            if (sneak) {
                forceDetach(player, false);
                player.displayClientMessage(Component.translatable("message.twilight_wonderland.grapple.seat_cut")
                        .withStyle(ChatFormatting.GRAY), true);
                return;
            }
            if (st.cooldownTicks > 0) return;
            startSeatPullBack(player, st);
            return;
        }
        if (st.phase == Phase.SEAT_PULLING) {
            // Re-pressing cancels pullback mid-flight if desired
            st.phase = Phase.IDLE;
            st.anchorBlock = null;
            st.tension = 0.0F;
            applyCooldown(st, GrapplePhysics.computePullBackCooldownTicks(GrappleBonuses.hasHatterLv1Perk(player)));
            sync(player, st);
            return;
        }

        if (mode == GrappleMode.SWING) {
            if (st.phase == Phase.SWINGING || st.cooldownTicks > 0) return;
            tryLaunchSwing(player, st);
        } else {
            if (st.cooldownTicks > 0) return;
            tryPlantSeatAnchor(player, st, sneak);
        }
    }

    public static void handleReleaseSwing(ServerPlayer player) {
        State st = STATES.get(player.getUUID());
        if (st == null || st.phase != Phase.SWINGING) return;
        finishSwing(player, st, GrapplePhysics.DetachReason.RELEASED_BY_PLAYER, false);
    }

    public static void handleCutSeat(ServerPlayer player) {
        State st = STATES.get(player.getUUID());
        if (st == null) return;
        if (st.phase == Phase.SEAT_ANCHORED || st.phase == Phase.SEAT_PULLING) {
            forceDetach(player, false);
            player.displayClientMessage(Component.translatable("message.twilight_wonderland.grapple.seat_cut")
                    .withStyle(ChatFormatting.GRAY), true);
        }
    }

    public static void handleSwingInput(ServerPlayer player, float strafe, float forward, boolean jumpPressed) {
        State st = STATES.get(player.getUUID());
        if (st == null || st.phase != Phase.SWINGING) return;
        st.strafeInput = Math.max(-1.0F, Math.min(1.0F, strafe));
        st.forwardInput = Math.max(-1.0F, Math.min(1.0F, forward));
        if (jumpPressed) st.jumpQueued = true;
    }

    public static void handleAdjustTether(ServerPlayer player, double delta) {
        State st = STATES.get(player.getUUID());
        if (st == null || st.phase != Phase.SEAT_ANCHORED) return;
        double clampedDelta = Math.max(-4.0D, Math.min(4.0D, delta));
        double maxLen = GrappleBonuses.maxTetherLength(player);
        st.maxTetherLength = maxLen;
        double before = st.ropeLength;
        st.ropeLength = GrapplePhysics.adjustTetherLength(st.ropeLength, clampedDelta, maxLen);
        if (Math.abs(st.ropeLength - before) > 0.05D) {
            if (PocketWatchSounds.TICK.isPresent()) {
                player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                        PocketWatchSounds.TICK.get(), SoundSource.PLAYERS, 0.35F, clampedDelta < 0 ? 1.28F : 0.92F);
            }
            sync(player, st);
        }
    }

    // ── Internal Launches ──

    private static void tryLaunchSwing(ServerPlayer player, State st) {
        double range = GrappleBonuses.swingRange(player);
        BlockHitResult hit = raycastSolidBlock(player, range);
        if (hit == null) {
            // Subtle dry click when nothing solid is in range — never starts a fake cooldown or resets fallDistance
            player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.TRIPWIRE_CLICK_OFF, SoundSource.PLAYERS, 0.45F, 1.45F);
            return;
        }
        Vec3 anchor = anchorPointFromHit(hit);
        Vec3 center = playerCenter(player);
        double dist = center.distanceTo(anchor);
        if (dist < 1.8D) return;

        st.phase = Phase.SWINGING;
        st.mode = GrappleMode.SWING;
        st.anchorPos = anchor;
        st.anchorBlock = hit.getBlockPos().immutable();
        st.anchorFace = hit.getDirection();
        st.ropeLength = dist;
        st.activeTicks = 0;
        st.distanceTraveled = 0.0D;
        st.lastPos = player.position();
        st.jumpQueued = false;
        st.tension = 0.75F;

        Vec3 launchVel = GrapplePhysics.computeSwingLaunchImpulse(center, player.getDeltaMovement(), anchor, player.onGround());
        player.setDeltaMovement(launchVel);
        player.hurtMarked = true;

        player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.CROSSBOW_SHOOT, SoundSource.PLAYERS, 0.75F, 1.42F);
        player.level().playSound(null, anchor.x, anchor.y, anchor.z,
                SoundEvents.CHAIN_PLACE, SoundSource.PLAYERS, 0.85F, 1.35F);
        sync(player, st);
    }

    private static void tryPlantSeatAnchor(ServerPlayer player, State st, boolean atFeet) {
        BlockHitResult hit = null;
        if (atFeet) {
            BlockPos below = BlockPos.containing(player.getX(), player.getY() - 0.15D, player.getZ());
            if (isSolidAnchorBlock(player.level(), below)) {
                hit = new BlockHitResult(new Vec3(player.getX(), below.getY() + 1.0D, player.getZ()), Direction.UP, below, false);
            }
        }
        if (hit == null) {
            hit = raycastSolidBlock(player, GrappleBonuses.seatPlantRange(player));
        }
        if (hit == null) {
            player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                    SoundEvents.TRIPWIRE_CLICK_OFF, SoundSource.PLAYERS, 0.45F, 1.15F);
            return;
        }
        Vec3 anchor = anchorPointFromHit(hit);
        double maxLen = GrappleBonuses.maxTetherLength(player);
        double initialDist = Math.max(GrappleConfig.MIN_TETHER_LENGTH + 2.0D,
                Math.min(maxLen, playerCenter(player).distanceTo(anchor) + 4.0D));

        st.phase = Phase.SEAT_ANCHORED;
        st.mode = GrappleMode.SEAT_ANCHOR;
        st.anchorPos = anchor;
        st.anchorBlock = hit.getBlockPos().immutable();
        st.anchorFace = hit.getDirection();
        st.maxTetherLength = maxLen;
        st.ropeLength = Math.min(maxLen, Math.max(initialDist, maxLen * 0.75D));
        st.activeTicks = 0;
        st.pullBackTicks = 0;
        st.blockedTicks = 0;
        st.tension = 0.15F;

        player.level().playSound(null, anchor.x, anchor.y, anchor.z,
                SoundEvents.CHAIN_HIT, SoundSource.PLAYERS, 0.75F, 1.55F);
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.UI_LOOM_SELECT_PATTERN, SoundSource.PLAYERS, 0.70F, 1.25F);
        player.displayClientMessage(Component.translatable("message.twilight_wonderland.grapple.seat_planted")
                .withStyle(ChatFormatting.RED), true);
        sync(player, st);
    }

    private static void startSeatPullBack(ServerPlayer player, State st) {
        st.phase = Phase.SEAT_PULLING;
        st.pullBackTicks = 0;
        st.blockedTicks = 0;
        st.lastPos = player.position();
        st.tension = 1.0F;
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.FISHING_BOBBER_RETRIEVE, SoundSource.PLAYERS, 0.85F, 1.48F);
        sync(player, st);
    }

    private static void finishSwing(ServerPlayer player, State st, GrapplePhysics.DetachReason reason, boolean broochBurst) {
        boolean lv1 = GrappleBonuses.hasHatterLv1Perk(player);
        int cd = GrapplePhysics.computeSwingCooldownTicks(st.distanceTraveled, st.activeTicks, lv1);
        st.phase = Phase.IDLE;
        st.anchorBlock = null;
        st.activeTicks = 0;
        st.jumpQueued = false;
        st.tension = 0.0F;
        applyCooldown(st, cd);

        if (broochBurst && GrappleBonuses.hasSeatTagBrooch(player)) {
            player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 45, 0, true, false, true));
        }

        float pitch = reason == GrapplePhysics.DetachReason.JUMP_SLINGSHOT ? 1.52F
                : (reason == GrapplePhysics.DetachReason.LEDGE_MANTLED ? 1.35F : 1.05F);
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                SoundEvents.FISHING_BOBBER_RETRIEVE, SoundSource.PLAYERS, 0.58F, pitch);
        sync(player, st);
    }

    private static void applyCooldown(State st, int ticks) {
        st.cooldownTicks = Math.max(st.cooldownTicks, ticks);
        st.maxCooldownTicks = Math.max(1, st.cooldownTicks);
    }

    // ── Server Tick Loop ──

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player)) return;
        State st = STATES.get(player.getUUID());
        if (st == null) return;

        boolean dirty = false;
        if (st.cooldownTicks > 0) {
            st.cooldownTicks--;
            if (st.cooldownTicks == 0) dirty = true;
        }

        if (st.phase == Phase.IDLE) {
            if (dirty) sync(player, st);
            return;
        }

        // Universal safety cancellations (flight, death, spectator, riding, missing hook in hotbar, broken anchor block)
        if (!canOperate(player) || HatterGrappleHookItem.findInHotbarOrHands(player).isEmpty()
                || st.anchorBlock == null || !isSolidAnchorBlock(player.level(), st.anchorBlock)) {
            forceDetach(player, false);
            return;
        }

        if (st.phase == Phase.SWINGING) {
            tickSwing(player, st);
        } else {
            tickSeatAnchor(player, st);
        }
    }

    private static void tickSwing(ServerPlayer player, State st) {
        st.activeTicks++;
        Vec3 pos = player.position();
        st.distanceTraveled += pos.distanceTo(st.lastPos);
        st.lastPos = pos;

        Vec3 center = playerCenter(player);
        boolean ledgeClear = isLedgeClear(player, st.anchorBlock);
        boolean jump = st.jumpQueued;
        st.jumpQueued = false;

        var result = GrapplePhysics.stepSwing(new GrapplePhysics.SwingInput(
                center,
                player.getDeltaMovement(),
                st.anchorPos,
                st.ropeLength,
                player.getLookAngle(),
                st.strafeInput,
                st.forwardInput,
                jump,
                player.onGround(),
                ledgeClear,
                st.activeTicks,
                GrappleBonuses.hasSeatTagBrooch(player)
        ));

        st.ropeLength = result.nextRopeLength();
        st.tension = (float) result.tension();
        player.setDeltaMovement(result.nextVelocity());
        player.hurtMarked = true;
        if (result.resetFallDistance()) {
            player.resetFallDistance();
        }

        if (result.detach()) {
            boolean burst = result.reason() == GrapplePhysics.DetachReason.JUMP_SLINGSHOT
                    || result.reason() == GrapplePhysics.DetachReason.LEDGE_MANTLED;
            finishSwing(player, st, result.reason(), burst);
        } else if (st.activeTicks % 2 == 0) {
            sync(player, st);
        }
    }

    private static void tickSeatAnchor(ServerPlayer player, State st) {
        st.activeTicks++;
        boolean pulling = st.phase == Phase.SEAT_PULLING;
        if (pulling) {
            st.pullBackTicks++;
            double moved = player.position().distanceTo(st.lastPos);
            st.lastPos = player.position();
            if (moved < 0.08D && st.pullBackTicks > 3) {
                st.blockedTicks++;
            } else {
                st.blockedTicks = Math.max(0, st.blockedTicks - 1);
            }
        }

        double maxLen = GrappleBonuses.maxTetherLength(player);
        st.maxTetherLength = maxLen;
        if (st.ropeLength > maxLen) st.ropeLength = maxLen;

        var result = GrapplePhysics.stepSeatTether(new GrapplePhysics.TetherInput(
                playerCenter(player),
                player.getDeltaMovement(),
                st.anchorPos,
                st.ropeLength,
                maxLen,
                pulling,
                st.pullBackTicks,
                st.blockedTicks,
                GrappleBonuses.hasSeatTagBrooch(player)
        ));

        st.tension = (float) result.tension();
        if (pulling || result.tension() > 0.01D) {
            player.setDeltaMovement(result.nextVelocity());
            player.hurtMarked = true;
        }
        if (result.resetFallDistance()) {
            player.resetFallDistance();
        }

        if (result.detach()) {
            st.phase = Phase.IDLE;
            st.anchorBlock = null;
            st.activeTicks = 0;
            st.pullBackTicks = 0;
            st.blockedTicks = 0;
            st.tension = 0.0F;
            if (pulling) {
                applyCooldown(st, GrapplePhysics.computePullBackCooldownTicks(GrappleBonuses.hasHatterLv1Perk(player)));
            }
            if (result.reason() == GrapplePhysics.DetachReason.OUT_OF_RANGE) {
                player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                        SoundEvents.ITEM_BREAK, SoundSource.PLAYERS, 0.55F, 1.65F);
                player.displayClientMessage(Component.translatable("message.twilight_wonderland.grapple.seat_snapped")
                        .withStyle(ChatFormatting.RED), true);
            } else if (result.reason() == GrapplePhysics.DetachReason.OBSTRUCTED) {
                player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                        SoundEvents.WOOD_HIT, SoundSource.PLAYERS, 0.65F, 0.9F);
                player.displayClientMessage(Component.translatable("message.twilight_wonderland.grapple.seat_blocked")
                        .withStyle(ChatFormatting.YELLOW), true);
            } else if (result.arrivedAtSeat()) {
                player.level().playSound(null, player.getX(), player.getY(), player.getZ(),
                        SoundEvents.WOOL_STEP, SoundSource.PLAYERS, 0.70F, 1.25F);
            }
            sync(player, st);
        } else if (st.activeTicks % 5 == 0 || pulling) {
            sync(player, st);
        }
    }

    // ── Lifecycle Cleanup ──

    @SubscribeEvent
    public static void onDeath(LivingDeathEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) forceDetach(player, true);
    }

    @SubscribeEvent
    public static void onDimensionChange(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) forceDetach(player, true);
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        STATES.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) forceDetach(player, true);
    }

    // ── Geometry & Raycast Helpers ──

    private static boolean canOperate(ServerPlayer player) {
        return player.isAlive()
                && !player.isSpectator()
                && !player.isPassenger()
                && !player.isSleeping()
                && !player.getAbilities().flying;
    }

    @Nullable
    public static BlockHitResult raycastSolidBlock(net.minecraft.world.entity.player.Player player, double maxRange) {
        Vec3 start = player.getEyePosition();
        Vec3 end = start.add(player.getLookAngle().scale(maxRange));
        BlockHitResult hit = player.level().clip(new ClipContext(start, end,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        if (hit.getType() != HitResult.Type.BLOCK) return null;
        if (!isSolidAnchorBlock(player.level(), hit.getBlockPos())) return null;
        return hit;
    }

    public static boolean isSolidAnchorBlock(Level level, BlockPos pos) {
        if (!level.isLoaded(pos)) return false;
        BlockState state = level.getBlockState(pos);
        return !state.isAir() && !state.getCollisionShape(level, pos).isEmpty();
    }

    /** Pehkui-aware ledge clearance check: verifies space above anchor block can hold player's current hitbox! */
    public static boolean isLedgeClear(net.minecraft.world.entity.player.Player player, @Nullable BlockPos anchorBlock) {
        if (anchorBlock == null) return false;
        Level level = player.level();
        double w = Math.max(0.35D, player.getBbWidth() * 0.45D);
        double h = Math.max(0.9D, player.getBbHeight());
        double cx = anchorBlock.getX() + 0.5D;
        double topY = anchorBlock.getY() + 1.02D;
        double cz = anchorBlock.getZ() + 0.5D;
        AABB standingBox = new AABB(cx - w, topY, cz - w, cx + w, topY + h, cz + w);
        return level.noCollision(player, standingBox);
    }

    private static Vec3 anchorPointFromHit(BlockHitResult hit) {
        Direction dir = hit.getDirection();
        return hit.getLocation().add(dir.getStepX() * 0.06D, dir.getStepY() * 0.06D, dir.getStepZ() * 0.06D);
    }

    private static Vec3 playerCenter(ServerPlayer player) {
        return player.position().add(0.0D, player.getBbHeight() * 0.55D, 0.0D);
    }

    private static ItemStack resolveHookStack(ServerPlayer player, InteractionHand hand) {
        ItemStack direct = player.getItemInHand(hand);
        if (direct.getItem() instanceof HatterGrappleHookItem) return direct;
        return HatterGrappleHookItem.findInHotbarOrHands(player);
    }

    private static boolean isRightArm(ServerPlayer player, InteractionHand hand, ItemStack stack) {
        if (player.getMainHandItem() == stack) return player.getMainArm() == HumanoidArm.RIGHT;
        if (player.getOffhandItem() == stack) return player.getMainArm() == HumanoidArm.LEFT;
        return hand == InteractionHand.MAIN_HAND
                ? player.getMainArm() == HumanoidArm.RIGHT
                : player.getMainArm() == HumanoidArm.LEFT;
    }

    private static void sync(ServerPlayer player, State st) {
        if (!(player.level() instanceof ServerLevel)) return;
        GrappleNetwork.broadcastState(player, st);
    }

    private GrappleManager() {}
}
