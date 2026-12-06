package dev.twilightwonderland.companion;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.config.WonderlandConfig;
import dev.twilightwonderland.isolation.ForkLevel;
import dev.twilightwonderland.isolation.IsolationArea;
import dev.twilightwonderland.isolation.IsolationDirectory;
import dev.twilightwonderland.isolation.IsolationService;
import dev.twilightwonderland.messenger.RabbitMessenger;
import dev.twilightwonderland.sen.PlayerSen;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import twilightforest.world.registration.TFGenerationSettings;

import javax.annotation.Nullable;
import java.util.*;

/**
 * Registry and built-in implementations for Wonderland companion tasks.
 */
public final class CompanionTasks {
    public static final ResourceLocation IDLE_ID = new ResourceLocation(TwilightWonderland.MOD_ID, "idle");
    public static final ResourceLocation GUARD_ID = new ResourceLocation(TwilightWonderland.MOD_ID, "guard");
    public static final ResourceLocation GUIDE_ID = new ResourceLocation(TwilightWonderland.MOD_ID, "guide");
    public static final ResourceLocation STAY_ID = new ResourceLocation(TwilightWonderland.MOD_ID, "stay");

    private static final Map<ResourceLocation, CompanionTask> REGISTRY = new LinkedHashMap<>();

    public static final CompanionTask IDLE = register(new CompanionTask() {
        @Override public ResourceLocation id() { return IDLE_ID; }
        @Override public String translationKey() { return "task.twilight_wonderland.companion.idle"; }

        @Override
        public void tick(WonderlandCompanion companion, ServerPlayer owner) {
            followOwner(companion, owner, 3.4, 7.5);
            if (companion.tickCount % 600 == 200 && companion.distanceToSqr(owner) <= 8 * 8) {
                boolean lowSen = PlayerSen.get(owner) <= WonderlandConfig.LOW_SEN_THRESHOLD.get();
                boolean deepBond = CompanionVessel.record(owner).covenantLevel() >= 3
                        && owner.getRandom().nextBoolean();
                companion.gestureTalk(45);
                String murmurKey;
                if (deepBond) {
                    murmurKey = lowSen
                            ? "dialogue.twilight_wonderland.companion.murmur_covenant3_low"
                            : "dialogue.twilight_wonderland.companion.murmur_covenant3_high";
                } else {
                    murmurKey = lowSen
                            ? "dialogue.twilight_wonderland.companion.murmur_low"
                            : "dialogue.twilight_wonderland.companion.murmur_high";
                }
                owner.displayClientMessage(Component.translatable(murmurKey)
                        .withStyle(deepBond ? ChatFormatting.LIGHT_PURPLE : ChatFormatting.GRAY), true);
            }
        }
    });

    public static final CompanionTask GUARD = register(new CompanionTask() {
        @Override public ResourceLocation id() { return GUARD_ID; }
        @Override public String translationKey() { return "task.twilight_wonderland.companion.guard"; }

        @Override
        public void tick(WonderlandCompanion companion, ServerPlayer owner) {
            LivingEntity threat = findThreat(companion, owner);
            if (threat == null) {
                companion.setTarget(null);
                followOwner(companion, owner, 3.6, 7.5);
                return;
            }
            if (companion.distanceToSqr(owner) > 22 * 22) {
                companion.setTarget(null);
                followOwner(companion, owner, 3.6, 7.5);
                return;
            }
            companion.setTarget(threat);
            companion.getLookControl().setLookAt(threat, 30.0F, 30.0F);
            double distSqr = companion.distanceToSqr(threat);
            companion.setRunning(distSqr > 3.0 * 3.0);
            if (companion.tickCount % 8 == 0) {
                companion.getNavigation().moveTo(threat, 1.32D);
            }
            if (distSqr <= 2.6 * 2.6 && companion.hasLineOfSight(threat)) {
                companion.tryStrike(threat);
            }
        }
    });

    public static final CompanionTask GUIDE = register(new CompanionTask() {
        @Override public ResourceLocation id() { return GUIDE_ID; }
        @Override public String translationKey() { return "task.twilight_wonderland.companion.guide"; }

        @Override
        public void tick(WonderlandCompanion companion, ServerPlayer owner) {
            followOwner(companion, owner, 3.4, 7.5);
            if (companion.tickCount % 10 == 0 && WonderlandConfig.COMPANION_PICKUP_ITEMS.get()) {
                sweepNearbyItems(companion, owner);
            }
            if (companion.tickCount % 40 == 0 && WonderlandConfig.COMPANION_ISOLATION_WARNINGS.get()) {
                checkIsolationHazard(companion, owner);
            }
        }
    });

    public static final CompanionTask STAY = register(new CompanionTask() {
        @Override public ResourceLocation id() { return STAY_ID; }
        @Override public String translationKey() { return "task.twilight_wonderland.companion.stay"; }
        @Override public boolean seated() { return true; }

        @Override
        public void onActivated(WonderlandCompanion companion, @Nullable ServerPlayer owner) {
            companion.setRunning(false);
            companion.setTarget(null);
            companion.getNavigation().stop();
        }

        @Override
        public void tick(WonderlandCompanion companion, ServerPlayer owner) {
            companion.setRunning(false);
            companion.setTarget(null);
            companion.getNavigation().stop();
            if (companion.distanceToSqr(owner) <= 10 * 10) {
                companion.getLookControl().setLookAt(owner, 25.0F, 25.0F);
            }
        }
    });

    public static synchronized CompanionTask register(CompanionTask task) {
        Objects.requireNonNull(task, "task");
        REGISTRY.put(task.id(), task);
        return task;
    }

    public static CompanionTask byId(@Nullable ResourceLocation id) {
        if (id == null) return IDLE;
        return REGISTRY.getOrDefault(id, IDLE);
    }

    public static CompanionTask next(@Nullable ResourceLocation currentId) {
        List<CompanionTask> ordered = new ArrayList<>(REGISTRY.values());
        if (ordered.isEmpty()) return IDLE;
        for (int i = 0; i < ordered.size(); i++) {
            if (ordered.get(i).id().equals(currentId)) {
                return ordered.get((i + 1) % ordered.size());
            }
        }
        return ordered.get(0);
    }

    public static Collection<CompanionTask> all() {
        return Collections.unmodifiableCollection(REGISTRY.values());
    }

    public static void followOwner(WonderlandCompanion companion, ServerPlayer owner, double stopDist, double runDist) {
        double distSqr = companion.distanceToSqr(owner);
        if (distSqr > 20 * 20) {
            CompanionVessel.findSafeSpotNear(owner).ifPresent(spot -> {
                companion.getNavigation().stop();
                companion.setRunning(false);
                companion.moveTo(spot.x, spot.y, spot.z, owner.getYRot() + 180.0F, 0.0F);
                companion.smoke(6);
            });
            return;
        }
        if (distSqr > stopDist * stopDist) {
            boolean catchUp = distSqr > runDist * runDist;
            companion.setRunning(catchUp);
            if (companion.tickCount % 10 == 0 || companion.getNavigation().isDone()) {
                companion.getNavigation().moveTo(owner, catchUp ? 1.32D : 0.95D);
            }
        } else {
            companion.setRunning(false);
            companion.getNavigation().stop();
            companion.getLookControl().setLookAt(owner, 28.0F, 28.0F);
        }
    }

    @Nullable
    private static LivingEntity findThreat(WonderlandCompanion companion, ServerPlayer owner) {
        LivingEntity hurtBy = owner.getLastHurtByMob();
        if (validThreat(companion, owner, hurtBy) && owner.tickCount - owner.getLastHurtByMobTimestamp() < 160) {
            return hurtBy;
        }
        LivingEntity hurtTarget = owner.getLastHurtMob();
        if (validThreat(companion, owner, hurtTarget) && owner.tickCount - owner.getLastHurtMobTimestamp() < 160) {
            return hurtTarget;
        }
        List<Mob> candidates = companion.level().getEntitiesOfClass(
                Mob.class,
                owner.getBoundingBox().inflate(12.0, 5.0, 12.0),
                mob -> validThreat(companion, owner, mob) && mob instanceof Enemy
                        && (mob.getTarget() == owner || mob.getTarget() == companion));
        candidates.sort(Comparator.comparingDouble(companion::distanceToSqr));
        return candidates.isEmpty() ? null : candidates.get(0);
    }

    private static boolean validThreat(WonderlandCompanion companion, ServerPlayer owner, @Nullable LivingEntity entity) {
        if (entity == null || !entity.isAlive() || entity.isInvulnerable() || entity.level() != companion.level()) {
            return false;
        }
        if (entity == owner || entity == companion || entity instanceof Player
                || entity instanceof Creeper || entity instanceof WonderlandCompanion
                || entity instanceof RabbitMessenger) {
            return false;
        }
        return entity.distanceToSqr(owner) <= 16 * 16;
    }

    private static void sweepNearbyItems(WonderlandCompanion companion, ServerPlayer owner) {
        SimpleContainer satchel = CompanionVessel.record(owner).satchel();
        List<ItemEntity> drops = companion.level().getEntitiesOfClass(
                ItemEntity.class,
                companion.getBoundingBox().inflate(4.2, 2.0, 4.2),
                item -> item.isAlive() && !item.hasPickUpDelay() && !item.getItem().isEmpty());
        if (drops.isEmpty()) return;
        boolean collectedAny = false;
        for (ItemEntity itemEntity : drops) {
            // Polite multiplayer check: do not snatch items right at another player's feet
            Player nearestPlayer = companion.level().getNearestPlayer(itemEntity, 3.0);
            if (nearestPlayer != null && !nearestPlayer.getUUID().equals(owner.getUUID())) continue;

            ItemStack stack = itemEntity.getItem().copy();
            int before = stack.getCount();
            ItemStack remainder = satchel.addItem(stack);
            if (remainder.getCount() < before) {
                collectedAny = true;
                if (remainder.isEmpty()) itemEntity.discard();
                else itemEntity.setItem(remainder);
            }
        }
        if (collectedAny) {
            CompanionVessel.saveRecord(owner);
            companion.gestureTalk(20);
            owner.playNotifySound(SoundEvents.ITEM_PICKUP, SoundSource.NEUTRAL, 0.35F, 1.35F);
        }
    }

    private static void checkIsolationHazard(WonderlandCompanion companion, ServerPlayer owner) {
        if (!owner.serverLevel().dimension().equals(TFGenerationSettings.DIMENSION_KEY)
                && !(owner.serverLevel() instanceof ForkLevel)) {
            return;
        }
        IsolationService service = IsolationService.get(owner.server);
        IsolationArea area = IsolationArea.atChunk(owner.chunkPosition().x, owner.chunkPosition().z);
        IsolationDirectory.Region region = service.directory.region(area);
        boolean forked = owner.serverLevel() instanceof ForkLevel || !region.branches.isEmpty();
        boolean resetPending = region.resetPending;
        CompanionRecord record = CompanionVessel.record(owner);
        if (!forked && !resetPending) {
            return;
        }
        if (record.shouldWarnIsolation(area.key(), resetPending)) {
            CompanionVessel.saveRecord(owner);
            companion.gestureTalk(60);
            Vec3 pos = companion.position();
            owner.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.NEUTRAL, 0.65F, resetPending ? 0.75F : 1.15F);
            owner.sendSystemMessage(Component.translatable("entity.twilight_wonderland.alice_companion")
                    .withStyle(ChatFormatting.LIGHT_PURPLE)
                    .append(Component.literal("：").withStyle(ChatFormatting.GRAY))
                    .append(Component.translatable(resetPending
                            ? "message.twilight_wonderland.companion_warn_reset"
                            : "message.twilight_wonderland.companion_warn_fork")
                            .withStyle(resetPending ? ChatFormatting.GOLD : ChatFormatting.WHITE)));
        }
    }

    private CompanionTasks() {}
}
