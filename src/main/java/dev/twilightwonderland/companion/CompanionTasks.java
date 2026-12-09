package dev.twilightwonderland.companion;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.config.WonderlandConfig;
import dev.twilightwonderland.isolation.ForkLevel;
import dev.twilightwonderland.isolation.IsolationArea;
import dev.twilightwonderland.isolation.IsolationDirectory;
import dev.twilightwonderland.isolation.IsolationService;
import dev.twilightwonderland.sen.PlayerSen;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import twilightforest.world.registration.TFGenerationSettings;

import javax.annotation.Nullable;
import java.util.*;

/**
 * Registry and built-in implementations for Wonderland companion tasks,
 * backed by the TouhouLittleMaid-inspired CompanionAI tactical engine.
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
            // Defend owner/self reactively if attacked, otherwise follow owner or anchor
            CompanionAI.tickCombatTask(companion, owner, false, true);
            if (companion.tickCount % 600 == 200 && !companion.tactics().isRegrouping(companion, owner)
                    && companion.getTarget() == null
                    && companion.distanceToSqr(owner) <= 8 * 8) {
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
                CompanionNetwork.sendRabbitSpeech(owner, companion, Component.translatable(murmurKey)
                        .withStyle(deepBond ? ChatFormatting.LIGHT_PURPLE : ChatFormatting.GRAY));
            }
        }
    });

    public static final CompanionTask GUARD = register(new CompanionTask() {
        @Override public ResourceLocation id() { return GUARD_ID; }
        @Override public String translationKey() { return "task.twilight_wonderland.companion.guard"; }

        @Override
        public void tick(WonderlandCompanion companion, ServerPlayer owner) {
            CompanionAI.tickCombatTask(companion, owner, true, true);
            trySweepItems(companion, owner, 20);
        }
    });

    public static final CompanionTask GUIDE = register(new CompanionTask() {
        @Override public ResourceLocation id() { return GUIDE_ID; }
        @Override public String translationKey() { return "task.twilight_wonderland.companion.guide"; }

        @Override
        public void tick(WonderlandCompanion companion, ServerPlayer owner) {
            CompanionAI.tickCombatTask(companion, owner, false, true);
            trySweepItems(companion, owner, 10);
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
        public void tick(WonderlandCompanion companion, ServerPlayer owner) {
            companion.setRunning(false);
            companion.getNavigation().stop();
            // In Ranged mode while seated, she can still provide stationary overwatch fire against nearby threats!
            if (companion.combatStyle() == CompanionCombatStyle.RANGED) {
                CompanionAI.tickCombatTask(companion, owner, false, false);
            } else {
                companion.engage(null);
                if (companion.distanceToSqr(owner) <= 10 * 10) {
                    companion.getLookControl().setLookAt(owner, 25.0F, 25.0F);
                }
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
        CompanionTactics tactics = companion.tactics();
        if (distSqr <= stopDist * stopDist) {
            tactics.clearApproach();
            companion.setRunning(false);
            companion.getNavigation().stop();
            companion.getLookControl().setLookAt(owner, 28.0F, 28.0F);
            return;
        }

        boolean catchUp = distSqr > runDist * runDist;
        boolean stalled = catchUp && tactics.stalled(companion.tickCount, Math.sqrt(distSqr));
        if (!catchUp) tactics.clearApproach();
        if (!tactics.shouldRepath(companion.tickCount)) return;

        if (distSqr > 20.0 * 20.0 || stalled) {
            Vec3 behind = owner.position().subtract(Vec3.directionFromRotation(0.0F, owner.getYRot()).scale(2.5));
            Vec3 spot = CompanionVessel.validateSpot(owner.serverLevel(), behind)
                    .or(() -> CompanionVessel.findSafeSpotNear(owner)).orElse(null);
            if (spot != null) {
                companion.stopCombat();
                companion.moveTo(spot.x, spot.y, spot.z, owner.getYRot() + 180.0F, 0.0F);
                companion.setDeltaMovement(Vec3.ZERO);
                companion.smoke(6);
                return;
            }
        }

        Vec3 offset = companion.position().subtract(owner.position());
        Vec3 approach = new Vec3(offset.x, 0, offset.z).normalize().scale(2.3);
        Vec3 spot = CompanionVessel.validateSpot(owner.serverLevel(), owner.position().add(approach)).orElse(null);
        double speed = catchUp ? 1.32D : 0.98D;
        boolean moving = spot != null && companion.getNavigation().moveTo(spot.x, spot.y, spot.z, speed);
        if (!moving) moving = companion.getNavigation().moveTo(owner, speed);
        companion.setRunning(moving && catchUp);
    }

    private static void trySweepItems(WonderlandCompanion companion, ServerPlayer owner, int interval) {
        if (companion.tickCount % interval == 0 && companion.getTarget() == null
                && !companion.tactics().isRegrouping(companion, owner) && companion.pickupEnabled()
                && WonderlandConfig.COMPANION_PICKUP_ITEMS.get() && WonderlandConfig.COMPANION_BACKPACK_ENABLED.get()) {
            sweepNearbyItems(companion, owner);
        }
    }

    private static void sweepNearbyItems(WonderlandCompanion companion, ServerPlayer owner) {
        SimpleContainer satchel = CompanionVessel.record(owner).satchel();
        List<ItemEntity> drops = companion.level().getEntitiesOfClass(
                ItemEntity.class,
                companion.getBoundingBox().inflate(4.5, 2.0, 4.5),
                item -> item.isAlive() && !item.hasPickUpDelay() && !item.getItem().isEmpty());
        if (drops.isEmpty()) return;
        boolean collectedAny = false;
        for (ItemEntity itemEntity : drops) {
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
            CompanionVessel.commitChanges(owner);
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
            CompanionVessel.commitChanges(owner);
            companion.gestureTalk(60);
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
