package dev.twilightwonderland.client.hallucination;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.companion.WonderlandCompanion;
import dev.twilightwonderland.messenger.RabbitMessenger;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.ambient.AmbientCreature;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.WaterAnimal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.RenderLivingEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * Module A (High-Compatibility Entity Hallucinations):
 * 1) Spatial Phase Desync: entities render offset from their real hitboxes (passive/neutral at
 *    tier >= 3; hostile mobs join in combat at tier >= hostileMinStage or meltdown) and twitch
 *    back into place when swung at or stared at.
 * 2) Uncanny Head-Lock: nearby passive creatures outside the player's crosshair slowly twist their
 *    heads to stare at the player, snapping back to normal the instant you look at them.
 * 3) Distant Client-Only Mirages: tall dark rabbit-eared silhouettes stand silently in the trees
 *    and dissolve into ash (leaving a blood stain) if approached.
 */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID, value = Dist.CLIENT)
public final class HallucinationEntityEffects {
    private static final ResourceLocation MIRAGE_TEXTURE =
            new ResourceLocation(TwilightWonderland.MOD_ID, "textures/hallucination/mirage_silhouette.png");

    private static final Map<Integer, DesyncEntry> DESYNC = new HashMap<>();
    private static final List<MirageFigure> MIRAGES = new ArrayList<>();
    private static final ThreadLocal<RenderRestore> RESTORE = new ThreadLocal<>();
    private static int lastClearGen = -1;
    private static int mirageCooldown = 180;

    private static final class DesyncEntry {
        double offsetX;
        double offsetZ;
        float driftPhase;
        float driftSpeed;
        int stareTicks;
        int snapTicks;
        int cooldownTicks;
        long lastSeenTick;
    }

    private static final class MirageFigure {
        Vec3 pos;
        final long bornTick;
        final int maxAge;
        final boolean defiant;
        boolean steppedCloser;
        int stareTicks;

        MirageFigure(Vec3 pos, long bornTick, int maxAge, boolean defiant) {
            this.pos = pos;
            this.bornTick = bornTick;
            this.maxAge = maxAge;
            this.defiant = defiant;
        }
    }

    private record RenderRestore(int entityId, boolean pushedPose, boolean headOverridden,
                                 float yHeadRot, float yHeadRotO, float xRot, float xRotO) {}

    private static void checkClear() {
        int gen = ClientHallucinationState.clearGeneration();
        if (gen != lastClearGen) {
            lastClearGen = gen;
            DESYNC.clear();
            MIRAGES.clear();
            mirageCooldown = 140;
        }
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        checkClear();
        Minecraft mc = Minecraft.getInstance();
        if (mc.isPaused() || mc.level == null || mc.player == null || !mc.player.isAlive()) return;
        if (!ClientHallucinationState.earlyEntityAnomaliesAllowed()) {
            if (!DESYNC.isEmpty()) DESYNC.clear();
            if (!MIRAGES.isEmpty()) MIRAGES.clear();
            return;
        }

        LocalPlayer player = mc.player;
        long now = ClientHallucinationState.localTicks();
        float severity = ClientHallucinationState.effectiveSeverity();
        int tier = ClientHallucinationState.activeTier();
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle().normalize();

        // Update entity desync states
        Iterator<Map.Entry<Integer, DesyncEntry>> it = DESYNC.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<Integer, DesyncEntry> e = it.next();
            DesyncEntry entry = e.getValue();
            if (now - entry.lastSeenTick > 100L) {
                it.remove();
                continue;
            }
            if (entry.snapTicks > 0) entry.snapTicks--;
            if (entry.cooldownTicks > 0) entry.cooldownTicks--;

            var ent = mc.level.getEntity(e.getKey());
            if (!(ent instanceof LivingEntity living) || !living.isAlive()) {
                it.remove();
                continue;
            }
            if (entry.snapTicks == 0 && entry.cooldownTicks == 0) {
                Vec3 fakeCenter = living.getEyePosition().add(entry.offsetX, 0, entry.offsetZ);
                Vec3 toFake = fakeCenter.subtract(eye).normalize();
                if (toFake.dot(look) > 0.965 && eye.distanceToSqr(fakeCenter) < 16.0 * 16.0) {
                    entry.stareTicks++;
                    if (entry.stareTicks > 20) {
                        triggerSnap(player, entry);
                    }
                } else {
                    entry.stareTicks = Math.max(0, entry.stareTicks - 1);
                }
            }
        }

        // Update distant client-only mirages
        Iterator<MirageFigure> mit = MIRAGES.iterator();
        while (mit.hasNext()) {
            MirageFigure m = mit.next();
            long age = now - m.bornTick;
            double distSq = player.position().distanceToSqr(m.pos);
            Vec3 toMirage = m.pos.add(0, 1.25, 0).subtract(eye).normalize();
            if (toMirage.dot(look) > 0.94) {
                m.stareTicks++;
            }

            // Defiant mirage (~18%): instead of politely vanishing when stared at, cuts ambient audio
            // and lurches 3.5 blocks closer along the ground, leaving a wet blood drag where it stood!
            if (m.defiant && !m.steppedCloser && m.stareTicks == 24 && distSq > 9.0 * 9.0) {
                m.steppedCloser = true;
                Vec3 oldPos = m.pos;
                Vec3 toward = player.position().subtract(oldPos);
                Vec3 flat = new Vec3(toward.x, 0.0, toward.z);
                if (flat.lengthSqr() > 0.01) {
                    Vec3 candidate = oldPos.add(flat.normalize().scale(3.6));
                    Vec3 top = new Vec3(candidate.x, oldPos.y + 4.0, candidate.z);
                    Vec3 bot = new Vec3(candidate.x, oldPos.y - 5.0, candidate.z);
                    var hit = mc.level.clip(new ClipContext(top, bot, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
                    if (hit.getType() == HitResult.Type.BLOCK) {
                        m.pos = hit.getLocation();
                        dev.twilightwonderland.client.audio.WonderlandAudioDirector.triggerVacuumSilence(35);
                        if (ClientHallucinationState.groundDecalsAllowed()) {
                            HallucinationDecalRenderer.spawnStainAt(mc.level, oldPos, true);
                        }
                        if (ClientHallucinationState.phantomSoundsAllowed()) {
                            var cue = mc.level.random.nextBoolean()
                                    ? dev.twilightwonderland.sound.WonderlandSounds.REAR_BREATH
                                    : dev.twilightwonderland.sound.WonderlandSounds.RABBIT_GIGGLE_EERIE;
                            if (cue.isPresent()) {
                                player.playSound(cue.get(), 0.42F, 0.94F);
                            }
                        }
                    }
                }
            }

            int vanishStareLimit = m.steppedCloser ? 44 : 65;
            if (age >= m.maxAge || distSq < 6.2 * 6.2 || m.stareTicks > vanishStareLimit) {
                if (distSq < 28.0 * 28.0) {
                    for (int i = 0; i < 10; i++) {
                        mc.level.addParticle(ParticleTypes.ASH,
                                m.pos.x + (mc.level.random.nextDouble() - 0.5) * 0.6,
                                m.pos.y + 0.3 + mc.level.random.nextDouble() * 1.4,
                                m.pos.z + (mc.level.random.nextDouble() - 0.5) * 0.6,
                                0, 0.02, 0);
                    }
                    if (ClientHallucinationState.groundDecalsAllowed()) {
                        HallucinationDecalRenderer.spawnStainAt(mc.level, m.pos, true);
                    }
                }
                mit.remove();
            }
        }

        // Periodically spawn a distant standing mirage at tier >= 4, tier 3 high severity, or early deep Low SEN
        boolean allowMirage = tier >= 4
                || (tier >= 3 && severity >= 0.65F)
                || ClientHallucinationState.ambientSeverity() >= 0.34F;
        if (allowMirage) {
            if (mirageCooldown > 0) {
                mirageCooldown--;
            } else if (MIRAGES.size() < (tier >= 4 ? 2 : 1)) {
                trySpawnMirage(mc, player, now);
                int baseCd = (int) Mth.clamp(460 / Math.max(0.38F, severity), 180, 720);
                mirageCooldown = baseCd + mc.level.random.nextInt(180);
            }
        }
    }

    @SubscribeEvent
    public static void onAttackInput(InputEvent.InteractionKeyMappingTriggered event) {
        if (!event.isAttack() || !ClientHallucinationState.entityDesyncAllowed()) return;
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) return;
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle().normalize();

        // Swinging at an offset entity makes it twitch violently back to its real hitbox
        for (Map.Entry<Integer, DesyncEntry> e : DESYNC.entrySet()) {
            DesyncEntry entry = e.getValue();
            if (entry.snapTicks > 0 || entry.cooldownTicks > 0) continue;
            var ent = mc.level.getEntity(e.getKey());
            if (!(ent instanceof LivingEntity living)) continue;
            Vec3 fakePos = living.getEyePosition().add(entry.offsetX, 0, entry.offsetZ);
            if (fakePos.distanceToSqr(eye) <= 7.0 * 7.0 && fakePos.subtract(eye).normalize().dot(look) > 0.80) {
                triggerSnap(player, entry);
            }
        }
    }

    private static void triggerSnap(LocalPlayer player, DesyncEntry entry) {
        entry.snapTicks = 14;
        entry.cooldownTicks = 95;
        entry.stareTicks = 0;
        if (ClientHallucinationState.phantomSoundsAllowed()) {
            player.playSound(SoundEvents.BONE_BLOCK_STEP, 0.24F, 1.55F);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onRenderLivingPre(RenderLivingEvent.Pre<LivingEntity, EntityModel<LivingEntity>> event) {
        checkClear();
        LivingEntity entity = event.getEntity();
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || entity == player || !entity.isAlive() || !ClientHallucinationState.earlyEntityAnomaliesAllowed()) {
            return;
        }
        if (entity instanceof WonderlandCompanion || entity instanceof RabbitMessenger) return;
        double distSq = entity.distanceToSqr(player);
        if (distSq > 26.0 * 26.0) return;

        int tier = ClientHallucinationState.activeTier();
        float severity = ClientHallucinationState.effectiveSeverity();
        boolean passive = isPassiveOrNeutral(entity);
        boolean hostile = entity instanceof Enemy;

        boolean applyDesync = ClientHallucinationState.entityDesyncAllowed()
                && ((passive && tier >= 3) || (hostile && ClientHallucinationState.hostilesDesyncAllowed()));
        boolean applyStare = passive && (tier >= 2 || ClientHallucinationState.ambientSeverity() >= 0.08F) && distSq <= 18.0 * 18.0;
        if (!applyDesync && !applyStare) return;

        boolean pushed = false;
        if (applyDesync) {
            DesyncEntry entry = getOrCreateDesync(entity, hostile, severity);
            entry.lastSeenTick = ClientHallucinationState.localTicks();
            double factor = computeOffsetFactor(entry, event.getPartialTick());
            if (factor > 0.005) {
                float t = (ClientHallucinationState.localTicks() + event.getPartialTick()) * entry.driftSpeed + entry.driftPhase;
                double dx = (entry.offsetX + Mth.sin(t) * 0.14) * factor;
                double dz = (entry.offsetZ + Mth.cos(t * 0.83F) * 0.14) * factor;
                event.getPoseStack().pushPose();
                event.getPoseStack().translate(dx, 0.0, dz);
                pushed = true;
            }
        }

        boolean headOverridden = false;
        float origYHead = entity.yHeadRot;
        float origYHeadO = entity.yHeadRotO;
        float origXRot = entity.getXRot();
        float origXRotO = entity.xRotO;

        if (applyStare) {
            Vec3 eye = player.getEyePosition();
            Vec3 look = player.getLookAngle().normalize();
            Vec3 toEntity = entity.getEyePosition().subtract(eye).normalize();
            // Stare relentlessly while in peripheral vision; act innocent when looked at directly!
            if (toEntity.dot(look) < 0.968 && toEntity.dot(look) > 0.15) {
                Vec3 toPlayer = eye.subtract(entity.getEyePosition());
                double horiz = Math.sqrt(toPlayer.x * toPlayer.x + toPlayer.z * toPlayer.z);
                float targetYaw = (float) (Mth.atan2(toPlayer.z, toPlayer.x) * (180.0 / Math.PI)) - 90.0F;
                float targetPitch = (float) (-(Mth.atan2(toPlayer.y, Math.max(0.01, horiz)) * (180.0 / Math.PI)));
                // Subtle eerie twitch
                float twitch = Mth.sin((ClientHallucinationState.localTicks() + event.getPartialTick()) * 0.35F + entity.getId()) * 6.0F;
                entity.yHeadRot = targetYaw + twitch;
                entity.yHeadRotO = entity.yHeadRot;
                entity.setXRot(Mth.clamp(targetPitch, -60.0F, 60.0F));
                entity.xRotO = entity.getXRot();
                headOverridden = true;
            }
        }

        if (pushed || headOverridden) {
            RESTORE.set(new RenderRestore(entity.getId(), pushed, headOverridden,
                    origYHead, origYHeadO, origXRot, origXRotO));
        }
    }

    @SubscribeEvent(priority = EventPriority.HIGH)
    public static void onRenderLivingPost(RenderLivingEvent.Post<LivingEntity, EntityModel<LivingEntity>> event) {
        RenderRestore restore = RESTORE.get();
        if (restore == null || restore.entityId != event.getEntity().getId()) return;
        RESTORE.remove();
        LivingEntity entity = event.getEntity();
        if (restore.headOverridden) {
            entity.yHeadRot = restore.yHeadRot;
            entity.yHeadRotO = restore.yHeadRotO;
            entity.setXRot(restore.xRot);
            entity.xRotO = restore.xRotO;
        }
        if (restore.pushedPose) {
            event.getPoseStack().popPose();
        }
    }

    @SubscribeEvent
    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        checkClear();
        if (MIRAGES.isEmpty() || !ClientHallucinationState.earlyEntityAnomaliesAllowed()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;

        Camera cam = event.getCamera();
        Vec3 camPos = cam.getPosition();
        PoseStack pose = event.getPoseStack();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        VertexConsumer vc = buffers.getBuffer(RenderType.entityTranslucent(MIRAGE_TEXTURE));
        long now = ClientHallucinationState.localTicks();
        float pt = event.getPartialTick();

        for (MirageFigure m : MIRAGES) {
            float age = (now - m.bornTick) + pt;
            float fadeIn = Mth.clamp(age / 25.0F, 0.0F, 1.0F);
            float fadeOut = Mth.clamp((m.maxAge - age) / 35.0F, 0.0F, 1.0F);
            float alpha = fadeIn * fadeOut * Mth.clamp(0.45F + ClientHallucinationState.severity() * 0.25F, 0.35F, 0.78F);
            if (alpha <= 0.02F) continue;

            double rx = m.pos.x - camPos.x;
            double ry = m.pos.y - camPos.y;
            double rz = m.pos.z - camPos.z;

            // Billboard horizontally toward camera so the figure silently faces you
            double dx = camPos.x - m.pos.x;
            double dz = camPos.z - m.pos.z;
            double len = Math.sqrt(dx * dx + dz * dz);
            if (len < 0.01) continue;
            double rightX = -dz / len * 0.52;
            double rightZ = dx / len * 0.52;

            pose.pushPose();
            Matrix4f mat = pose.last().pose();
            int light = LightTexture.pack(4, 6);
            float h = 2.15F;
            vc.vertex(mat, (float) (rx - rightX), (float) ry, (float) (rz - rightZ))
                    .color(1.0F, 1.0F, 1.0F, alpha).uv(0, 1).overlayCoords(OverlayTexture.NO_OVERLAY)
                    .uv2(light).normal(0, 1, 0).endVertex();
            vc.vertex(mat, (float) (rx + rightX), (float) ry, (float) (rz + rightZ))
                    .color(1.0F, 1.0F, 1.0F, alpha).uv(1, 1).overlayCoords(OverlayTexture.NO_OVERLAY)
                    .uv2(light).normal(0, 1, 0).endVertex();
            vc.vertex(mat, (float) (rx + rightX), (float) (ry + h), (float) (rz + rightZ))
                    .color(1.0F, 1.0F, 1.0F, alpha).uv(1, 0).overlayCoords(OverlayTexture.NO_OVERLAY)
                    .uv2(light).normal(0, 1, 0).endVertex();
            vc.vertex(mat, (float) (rx - rightX), (float) (ry + h), (float) (rz - rightZ))
                    .color(1.0F, 1.0F, 1.0F, alpha).uv(0, 0).overlayCoords(OverlayTexture.NO_OVERLAY)
                    .uv2(light).normal(0, 1, 0).endVertex();
            pose.popPose();
        }
        buffers.endBatch(RenderType.entityTranslucent(MIRAGE_TEXTURE));
    }

    private static DesyncEntry getOrCreateDesync(LivingEntity entity, boolean hostile, float severity) {
        return DESYNC.computeIfAbsent(entity.getId(), id -> {
            DesyncEntry d = new DesyncEntry();
            int hash = Integer.rotateLeft(id * 0x9E3779B1, 7) ^ 0x5A3C;
            double angle = ((hash & 0xFFFF) / 65535.0) * Math.PI * 2.0;
            double baseMag = hostile ? (0.95 + 0.85 * Math.min(1.2, severity)) : (0.75 + 0.70 * Math.min(1.2, severity));
            double jitter = (((hash >>> 16) & 0xFF) / 255.0) * 0.45;
            double mag = Math.min(2.2, baseMag + jitter);
            d.offsetX = Math.cos(angle) * mag;
            d.offsetZ = Math.sin(angle) * mag;
            d.driftPhase = ((hash >>> 8) & 0xFF) * 0.05F;
            d.driftSpeed = 0.045F + (((hash >>> 24) & 0x1F) * 0.002F);
            d.lastSeenTick = ClientHallucinationState.localTicks();
            return d;
        });
    }

    private static double computeOffsetFactor(DesyncEntry entry, float partialTick) {
        if (entry.snapTicks > 0) {
            // Sharp twitch snap to 0
            float s = (entry.snapTicks - partialTick) / 14.0F;
            return s > 0.75F ? ((s - 0.75F) * 4.0F) : 0.0;
        }
        if (entry.cooldownTicks > 0) {
            // Slowly creeps back out of sync during the final 25 ticks of cooldown
            return entry.cooldownTicks < 25 ? (1.0 - (entry.cooldownTicks / 25.0)) : 0.0;
        }
        return 1.0;
    }

    private static boolean isPassiveOrNeutral(LivingEntity entity) {
        if (entity instanceof Enemy) return false;
        return entity instanceof Animal
                || entity instanceof AmbientCreature
                || entity instanceof WaterAnimal
                || entity instanceof AbstractVillager
                || entity instanceof NeutralMob
                || entity instanceof Mob;
    }

    private static void trySpawnMirage(Minecraft mc, LocalPlayer player, long now) {
        if (mc.level == null) return;
        Vec3 forward = Vec3.directionFromRotation(0.0F, player.getYRot());
        double angleOffset = (mc.level.random.nextBoolean() ? 1.0 : -1.0) * (0.35 + mc.level.random.nextDouble() * 0.65);
        double dist = 12.0 + mc.level.random.nextDouble() * 9.0;
        Vec3 dir = forward.yRot((float) angleOffset);
        Vec3 probe = player.position().add(dir.scale(dist));
        Vec3 top = new Vec3(probe.x, player.getY() + 6.0, probe.z);
        Vec3 bot = new Vec3(probe.x, player.getY() - 8.0, probe.z);
        var hit = mc.level.clip(new ClipContext(top, bot, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        if (hit.getType() != HitResult.Type.BLOCK) return;
        Vec3 ground = hit.getLocation();
        BlockPos feet = BlockPos.containing(ground.add(0, 0.2, 0));
        if (!mc.level.getBlockState(feet).isAir() || !mc.level.getBlockState(feet.above()).isAir()) return;
        boolean defiant = mc.level.random.nextFloat() < 0.18F;
        MIRAGES.add(new MirageFigure(ground, now, 220 + mc.level.random.nextInt(140), defiant));
    }

    private HallucinationEntityEffects() {}
}
