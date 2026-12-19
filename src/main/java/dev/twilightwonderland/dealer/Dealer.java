package dev.twilightwonderland.dealer;

import dev.twilightwonderland.combat.revolver.RevolverSounds;
import dev.twilightwonderland.companion.CompanionNetwork;
import dev.twilightwonderland.companion.CompanionVessel;
import dev.twilightwonderland.companion.SevenCursesWatch;
import dev.twilightwonderland.config.WonderlandConfig;
import dev.twilightwonderland.dealer.Roulette.Action;
import dev.twilightwonderland.dealer.Roulette.Scene;
import dev.twilightwonderland.item.WonderlandItems;
import dev.twilightwonderland.sen.PlayerSen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.syncher.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.NetworkHooks;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.*;
import software.bernie.geckolib.util.GeckoLibUtil;

import java.util.Random;
import java.util.UUID;

import static dev.twilightwonderland.TwilightWonderland.MOD_ID;

/** A stationary, non-saving invitation. The signed debt lives with the player, never the chair. */
public final class Dealer extends Entity implements GeoEntity {
    private static final EntityDataAccessor<Integer> PHASE = SynchedEntityData.defineId(Dealer.class, EntityDataSerializers.INT);
    private static final int LIVE_FLAG = 1 << 7;
    private static final int FIRE_TICK = 15;
    private static final String DEBT = "DealerDebt", CHEATS = "DealerCheats", ACTIVE = "DealerContract";
    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
    final Random shuffle = new Random();
    private final Roulette game = new Roulette(shuffle);
    private UUID owner;
    private BlockPos table;
    private Direction forward;
    private int age, revision, choices;
    private boolean signed, raised;
    private Component line = Component.empty();

    public Dealer(EntityType<? extends Dealer> type, Level level) {
        super(type, level);
        noPhysics = true;
    }

    static boolean occupied(ServerPlayer player) {
        var record = data(player);
        return record.hasUUID(ACTIVE) && player.serverLevel().getEntity(record.getUUID(ACTIVE)) instanceof Dealer;
    }
    public static boolean seated(ServerPlayer player) {
        return !player.level().getEntitiesOfClass(Dealer.class, player.getBoundingBox().inflate(6),
                d -> d.eligible(player) && d.scene() != Scene.BREACH && d.scene() != Scene.VANISH).isEmpty();
    }
    static Component text(String key, Object... args) {
        return Component.translatable("dealer.twilight_wonderland." + key, args);
    }
    void seat(ServerPlayer player, BlockPos pos, Direction direction) {
        owner = player.getUUID();
        table = pos.immutable();
        forward = direction;
        Vec3 seat = Vec3.atBottomCenterOf(table.relative(direction));
        moveTo(seat.x, seat.y, seat.z, direction.getOpposite().toYRot(), 0);
    }
    void arrive(ServerPlayer player) {
        boolean owed = data(player).getInt(DEBT) != 0;
        data(player).remove(DEBT);
        line = text(owed ? "paid" : "terms");
        enter(player, Scene.ARRIVE);
    }

    private static CompoundTag data(ServerPlayer player) {
        CompoundTag root = player.getPersistentData();
        if (!root.contains(MOD_ID)) root.put(MOD_ID, new CompoundTag());
        return root.getCompound(MOD_ID);
    }

    public static void tickDebt(ServerPlayer player) {
        if (player.tickCount % 20 != 0 && player.getSleepTimer() != 20) return;
        if (data(player).hasUUID(ACTIVE)) {
            if (occupied(player)) return;
            // Non-saving chairs disappear on logout, chunk unload or dimension transfer.
            data(player).remove(ACTIVE);
            data(player).putInt(DEBT, 180);
        }
        int debt = data(player).getInt(DEBT);
        if (debt == 0) return;
        if (debt > 0 && player.tickCount % 20 == 0) {
            if (debt == 1) data(player).remove(DEBT);
            else data(player).putInt(DEBT, debt - 1);
        }
        if (player.isSpectator() || !WonderlandConfig.HALLUCINATIONS_ENABLED.get()
                || CompanionVessel.record(player).sedated()) return;
        if (player.getRandom().nextInt(24) == 0 || player.getSleepTimer() == 20) {
            player.playNotifySound(RevolverSounds.COCK.get(), SoundSource.AMBIENT, .55f, .72f);
            CompanionNetwork.sendRabbitWhisper(player, CompanionNetwork.DialogueSpeaker.INNER_VOICE,
                    text(player.isSleeping() ? "bed" : debt < 0 ? "broken" : "owed"));
        }
    }

    private boolean eligible(ServerPlayer player) {
        return player.getUUID().equals(owner) && player.isAlive() && !player.isSpectator()
                && player.level() == level() && distanceToSqr(player) <= 36 && !isRemoved();
    }

    private void enter(ServerPlayer player, Scene scene) {
        age = 0;
        revision++;
        choices = 0;
        boolean liveShot = (scene == Scene.PLAYER_OTHER || scene == Scene.HOUSE_SELF || scene == Scene.HOUSE_OTHER)
                && game.remaining() > 0 && game.current();
        entityData.set(PHASE, revision << 8 | (liveShot ? LIVE_FLAG : 0) | scene.ordinal());
        if (scene == Scene.TERMS) {
            allow(Action.DEAL);
            if (player.experienceLevel >= 2) allow(Action.RAISE);
        } else if (scene == Scene.TURN) {
            allow(Action.SELF);
            allow(Action.OTHER);
            if (!game.peeked && PlayerSen.get(player) >= 10) allow(Action.PEEK);
            if (game.canRewind() && hasWatch(player)) allow(Action.REWIND);
            if (!game.prayed) allow(Action.PRAY);
            if (!game.switched) allow(Action.SWITCH);
        }
        if (scene == Scene.TERMS || scene == Scene.TURN) allow(Action.STRIKE);
        snapshot(player).send(player);
    }

    DealerDialogue snapshot(ServerPlayer player) {
        Scene scene = scene();
        int liveCount = signed ? game.live() : 0;
        int blankCount = signed ? Math.max(0, game.remaining() - liveCount) : 0;
        int sen = PlayerSen.get(player);
        Component score = switch (scene) {
            case LOAD -> text(game.playerTurn ? "load_player" : "load_house", liveCount, blankCount);
            case TURN -> text("score", game.wins, game.losses, game.player, game.house, liveCount, blankCount, sen);
            default -> Component.empty();
        };
        boolean known = scene == Scene.TURN && game.peeked;
        return new DealerDialogue(getId(), revision, scene, line, score, choices,
                (known || scene.shot() || scene.handling()) && game.remaining() > 0 && game.current(),
                game.wins, game.losses, game.player, game.house, liveCount, blankCount, sen, known);
    }

    private void allow(Action action) { choices |= 1 << action.ordinal(); }
    private boolean hasWatch(ServerPlayer player) {
        var watch = WonderlandItems.RABBIT_POCKET_WATCH.get();
        return !player.getCooldowns().isOnCooldown(watch)
                && (SevenCursesWatch.isEquipped(player) || player.getInventory().contains(new ItemStack(watch)));
    }

    void choose(ServerPlayer player, int token, Action action) {
        if (!eligible(player) || token != revision || scene().ticks != 0
                || !level().getBlockState(table).is(Blocks.CARTOGRAPHY_TABLE)) return;
        if (action == Action.LEAVE) {
            leave(player);
            return;
        }
        if ((choices & (1 << action.ordinal())) == 0) return;
        switch (action) {
            case STRIKE -> breach(player, "attack");
            case DEAL, RAISE -> {
                raised = action == Action.RAISE;
                if (raised && player.experienceLevel < 2) {
                    enter(player, Scene.TERMS);
                    return;
                }
                if (raised) player.giveExperienceLevels(-2);
                signed = true;
                data(player).putUUID(ACTIVE, getUUID());
                game.startRound();
                enter(player, Scene.LOAD);
            }
            case SELF, OTHER -> enter(player, action == Action.SELF ? Scene.PLAYER_SELF : Scene.PLAYER_OTHER);
            case PEEK, REWIND -> {
                if (action == Action.PEEK && PlayerSen.get(player) >= 10) {
                    PlayerSen.set(player, PlayerSen.get(player) - 10);
                    game.peeked = true;
                    enter(player, Scene.INSPECT);
                } else if (action == Action.REWIND && hasWatch(player)) {
                    player.getCooldowns().addCooldown(WonderlandItems.RABBIT_POCKET_WATCH.get(), 200);
                    game.rewind();
                    enter(player, Scene.REVERSE);
                } else prompt(player);
            }
            case PRAY -> {
                game.prayed = true;
                PlayerSen.set(player, PlayerSen.get(player) + 8);
                game.playerTurn = false;
                enter(player, game.houseChoice());
            }
            case SWITCH -> {
                int attempts = data(player).getInt(CHEATS) + 1;
                data(player).putInt(CHEATS, attempts);
                if (attempts >= 3 && random.nextBoolean()) {
                    breach(player, "caught");
                } else if (attempts >= 2 && random.nextBoolean()) {
                    game.switched = true;
                    line = text("wrist");
                    enter(player, Scene.LAUGH);
                } else {
                    game.swap();
                    enter(player, Scene.EXCHANGE);
                }
            }
            default -> throw new IllegalStateException();
        }
    }

    private void prompt(ServerPlayer player) {
        line = game.peeked ? text(game.current() ? "live" : "blank")
                : text(PlayerSen.get(player) <= WonderlandConfig.LOW_SEN_THRESHOLD.get() ? "ward" : "turn");
        enter(player, Scene.TURN);
    }

    @Override public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel level)) return;
        if (owner == null || !(level.getPlayerByUUID(owner) instanceof ServerPlayer player)
                || signed && !getUUID().equals(data(player).hasUUID(ACTIVE) ? data(player).getUUID(ACTIVE) : null)) {
            discard();
            return;
        }
        Scene phase = scene();
        age++;
        if (phase == Scene.VANISH || phase == Scene.BREACH) {
            if (age == phase.ticks) {
                level.sendParticles(ParticleTypes.LARGE_SMOKE, getX(), getY() + 1.4, getZ(), 30, .38, .6, .35, .015);
                discard();
            }
            return;
        }
        if (!eligible(player) || !level.getBlockState(table).is(Blocks.CARTOGRAPHY_TABLE)
                || age > (signed ? 2400 : 600)) {
            leave(player);
            return;
        }
        if (phase == Scene.ARRIVE && age <= 18 && age % 3 == 0) {
            var p = InvitationItem.candle(table, forward, age / 3 - 1);
            level.sendParticles(ParticleTypes.SMOKE, p.getX() + .5, p.getY() + .5, p.getZ() + .5, 9, .06, .1, .06, .01);
        }
        if (phase.shot() && age == FIRE_TICK && game.remaining() > 0) {
            spawnShotParticles(level, phase, game.current());
        }
        if (age != phase.ticks) return;
        switch (phase) {
            case ARRIVE -> enter(player, Scene.TERMS);
            case LOAD -> next(player);
            case INSPECT, REVERSE, EXCHANGE -> prompt(player);
            case PLAYER_SELF, PLAYER_OTHER, HOUSE_SELF, HOUSE_OTHER -> {
                game.fire(phase);
                if (game.finished()) settle(player);
                else if (game.roundOver()) {
                    game.startRound();
                    enter(player, Scene.LOAD);
                } else if (game.remaining() == 0) {
                    game.reload();
                    enter(player, Scene.LOAD);
                } else next(player);
            }
            case OFFER -> enter(player, Scene.WIN);
            case LAUGH -> enter(player, signed ? Scene.TURN : Scene.LOSS);
            default -> {}
        }
    }

    private void next(ServerPlayer player) {
        if (game.playerTurn) prompt(player);
        else enter(player, game.houseChoice());
    }

    private void settle(ServerPlayer player) {
        signed = false;
        data(player).remove(ACTIVE);
        if (game.wins == 2) {
            ItemStack gun = new ItemStack(WonderlandItems.REVOLVER.get());
            if (!player.addItem(gun)) {
                var drop = player.drop(gun, false);
                if (drop != null) drop.setTarget(owner);
            }
            player.giveExperiencePoints(raised ? 240 : 100);
            var advancement = player.server.getAdvancements().getAdvancement(ResourceLocation.fromNamespaceAndPath(MOD_ID, "lost_and_found"));
            if (advancement != null) player.getAdvancements().award(advancement, "won");
            line = text("won", raised ? 240 : 100);
            enter(player, Scene.OFFER);
        } else {
            PlayerSen.set(player, PlayerSen.get(player) - 15);
            line = text("lost");
            enter(player, Scene.LAUGH);
        }
    }

    private void leave(ServerPlayer player) {
        if (signed) {
            data(player).remove(ACTIVE);
            data(player).putInt(DEBT, 180);
            line = text("owed");
            signed = false;
        } else line = Component.empty();
        enter(player, Scene.VANISH);
    }

    private void breach(ServerPlayer player, String reason) {
        signed = false;
        data(player).remove(ACTIVE);
        data(player).putInt(DEBT, -1);
        line = text(reason);
        enter(player, Scene.BREACH);
    }

    @Override public boolean hurt(DamageSource source, float amount) {
        if (source.getEntity() instanceof ServerPlayer player && eligible(player)
                && (signed || scene() == Scene.TERMS || scene() == Scene.ARRIVE)) breach(player, "attack");
        return false;
    }
    @Override public boolean isPickable() { return true; }
    @Override public InteractionResult interact(Player player, InteractionHand hand) {
        if (player instanceof ServerPlayer server && eligible(server) && scene().ticks == 0) enter(server, scene());
        return InteractionResult.sidedSuccess(level().isClientSide);
    }
    private void spawnShotParticles(ServerLevel level, Scene phase, boolean live) {
        Vec3 dir = Vec3.directionFromRotation(0, getYRot());
        Vec3 chest = position().add(dir.scale(0.18)).add(0, 1.52, 0);
        if (phase == Scene.HOUSE_OTHER || phase == Scene.HOUSE_SELF) {
            Vec3 muzzle = phase == Scene.HOUSE_OTHER
                    ? position().add(dir.scale(0.68)).add(0, 1.56, 0)
                    : position().add(dir.scale(0.28)).add(0, 1.62, 0);
            if (live) {
                level.sendParticles(ParticleTypes.FLAME, muzzle.x, muzzle.y, muzzle.z, 9, .08, .08, .08, .04);
                level.sendParticles(ParticleTypes.LARGE_SMOKE, muzzle.x, muzzle.y, muzzle.z, 12, .16, .14, .16, .025);
                level.sendParticles(ParticleTypes.CRIT, muzzle.x, muzzle.y, muzzle.z, 10, .14, .14, .14, .09);
                if (phase == Scene.HOUSE_SELF) {
                    level.sendParticles(ParticleTypes.ASH, chest.x, chest.y + 0.16, chest.z, 22, .24, .22, .24, .04);
                }
            } else {
                level.sendParticles(ParticleTypes.SMOKE, muzzle.x, muzzle.y, muzzle.z, 6, .08, .08, .08, .015);
            }
        } else if (phase == Scene.PLAYER_OTHER && live) {
            level.sendParticles(ParticleTypes.LARGE_SMOKE, chest.x, chest.y + 0.06, chest.z, 14, .22, .20, .22, .025);
            level.sendParticles(ParticleTypes.ASH, chest.x, chest.y + 0.10, chest.z, 24, .26, .24, .26, .04);
            level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, chest.x, chest.y + 0.04, chest.z, 6, .14, .14, .14, .02);
        }
    }

    private static final Scene[] SCENES = Scene.values();
    private int lastAnimation = -1;
    public Scene scene() { return SCENES[entityData.get(PHASE) & 127]; }
    public boolean liveShot() { return (entityData.get(PHASE) & LIVE_FLAG) != 0; }
    @Override protected void defineSynchedData() { entityData.define(PHASE, 0); }
    @Override protected void readAdditionalSaveData(CompoundTag tag) {}
    @Override protected void addAdditionalSaveData(CompoundTag tag) {}
    @Override public Packet<ClientGamePacketListener> getAddEntityPacket() { return NetworkHooks.getEntitySpawningPacket(this); }
    @Override public AnimatableInstanceCache getAnimatableInstanceCache() { return cache; }
    @Override public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new AnimationController<>(this, "table", 2, state -> {
            int phase = entityData.get(PHASE);
            if (lastAnimation != phase) {
                // Hold the offered gun while the player reads the receipt.
                if (scene() != Scene.WIN) state.getController().forceAnimationReset();
                lastAnimation = phase;
            }
            Scene current = scene();
            String clip = switch (current) {
                case ARRIVE -> "appear";
                case LOAD -> "load";
                case HOUSE_OTHER -> "aim";
                case HOUSE_SELF -> "inward";
                case PLAYER_OTHER -> liveShot() ? "hit" : "offer";
                case PLAYER_SELF, INSPECT, EXCHANGE -> "offer";
                case LAUGH -> "laugh";
                case OFFER, WIN -> "defeat";
                case VANISH, BREACH -> "vanish";
                default -> "idle";
            };
            String name = "animation.dealer." + clip;
            return state.setAndContinue(clip.equals("idle") ? RawAnimation.begin().thenLoop(name)
                    : RawAnimation.begin().thenPlayAndHold(name));
        }));
    }
}
