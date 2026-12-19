package dev.twilightwonderland.client.item;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.client.audio.WonderlandAudioDirector;
import dev.twilightwonderland.client.companion.PocketWatchHandRenderer;
import dev.twilightwonderland.client.lich.LichGrabCinematicClient;
import dev.twilightwonderland.client.companion.RabbitWhisperHud;
import dev.twilightwonderland.client.firstperson.FirstPersonChannel;
import dev.twilightwonderland.client.firstperson.FirstPersonFrame;
import dev.twilightwonderland.client.firstperson.FirstPersonLayer;
import dev.twilightwonderland.combat.revolver.Cartridge;
import dev.twilightwonderland.combat.revolver.RevolverItem;
import dev.twilightwonderland.combat.revolver.RevolverSounds;
import dev.twilightwonderland.companion.CompanionNetwork.DialogueSpeaker;
import dev.twilightwonderland.companion.PocketWatchSounds;
import dev.twilightwonderland.config.WonderlandClientConfig;
import dev.twilightwonderland.dealer.Dealer;
import dev.twilightwonderland.dealer.DealerDialogue;
import dev.twilightwonderland.dealer.Roulette.Action;
import dev.twilightwonderland.dealer.Roulette.Scene;
import dev.twilightwonderland.item.WonderlandItems;
import dev.twilightwonderland.sound.WonderlandSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderHandEvent;
import net.minecraftforge.client.event.ViewportEvent;

import javax.annotation.Nullable;
import java.util.EnumSet;
import java.util.Set;

/**
 * First-person theatrical director for the Devil's Roulette table.
 * Coordinates borrowed props (revolver + pocket watch), camera framing, psychological hover anticipation,
 * RevolverSelfEffects-grade impact/blood/tinnitus feedback, and synchronized foley cues.
 */
public final class DealerScene implements FirstPersonLayer {
    public static final DealerScene INSTANCE = new DealerScene();
    private static final Set<FirstPersonChannel> CHANNELS = EnumSet.of(FirstPersonChannel.HANDS,
            FirstPersonChannel.CAMERA, FirstPersonChannel.FOV, FirstPersonChannel.AUDIO, FirstPersonChannel.OVERLAY);
    private static final ResourceLocation VEIN_VIGNETTE =
            ResourceLocation.fromNamespaceAndPath(TwilightWonderland.MOD_ID, "textures/hallucination/vein_vignette.png");
    private static final int FIRE = DealerMotion.FIRE;

    private DealerDialogue page;
    private ItemStack revolverProp = ItemStack.EMPTY;
    private ItemStack watchProp = ItemStack.EMPTY;
    private final RevolverSelfEffects selfEffects = new RevolverSelfEffects();
    private int age;
    private int tableTicks;
    private int awakenCurtainTicks;
    private int awakenTypeChars;
    private DealerMotion last, entry;
    private float peek, rewind, oldSelf, oldOther, oldDanger, oldUtility, oldPeek, oldRewind;

    static float time(float partial) { return INSTANCE.age + partial; }
    @Nullable private Action hoveredAction;
    private float hoverSelfBlend;
    private float hoverOtherBlend;
    private float hoverDangerBlend;
    private float hoverUtilityBlend;

    /** Smoothly interpolated hover anticipation weights consumed by {@code DealerRenderer}. */
    public record HoverCue(float self, float other, float danger, float utility, float peek, float rewind) {
        public static final HoverCue NONE = new HoverCue(0, 0, 0, 0, 0, 0);
    }

    public static HoverCue hoverCue(int entityId, float partial) {
        var p = INSTANCE.page;
        if (p == null || p.entity() != entityId || !DealerScreen.isTableOpen() || p.scene().ticks != 0) {
            return HoverCue.NONE;
        }
        return new HoverCue(
                Mth.lerp(partial, INSTANCE.oldSelf, INSTANCE.hoverSelfBlend),
                Mth.lerp(partial, INSTANCE.oldOther, INSTANCE.hoverOtherBlend),
                Mth.lerp(partial, INSTANCE.oldDanger, INSTANCE.hoverDangerBlend),
                Mth.lerp(partial, INSTANCE.oldUtility, INSTANCE.hoverUtilityBlend),
                Mth.lerp(partial, INSTANCE.oldPeek, INSTANCE.peek),
                Mth.lerp(partial, INSTANCE.oldRewind, INSTANCE.rewind)
        );
    }

    public static boolean atTable() {
        var mc = Minecraft.getInstance();
        return INSTANCE.page != null && (DealerScreen.isTableOpen() || INSTANCE.page.scene() == Scene.AWAKEN)
                && mc.player != null && mc.level != null && mc.getCameraEntity() == mc.player
                && mc.options.getCameraType().isFirstPerson();
    }

    public static boolean isAwakening() {
        var mc = Minecraft.getInstance();
        return INSTANCE.page != null && INSTANCE.page.scene() == Scene.AWAKEN
                && mc.player != null && mc.level != null && mc.player.isAlive();
    }

    public static int awakenAge(int entityId) {
        var p = INSTANCE.page;
        return (p != null && p.entity() == entityId && p.scene() == Scene.AWAKEN) ? INSTANCE.age : -1;
    }

    /** Hides the dealer's tabletop pistol whenever the player is actively holding the borrowed revolver. */
    public static boolean isPlayerHoldingGun(int entityId) {
        var p = INSTANCE.page;
        if (p == null || p.entity() != entityId) return false;
        Scene s = p.scene();
        if (!DealerScreen.isTableOpen() || !atTable() || !WonderlandClientConfig.customFirstPersonAnimationsEnabled()) return false;
        return s == Scene.TURN || s.playerShot() || s.handling();
    }

    public static void setHoveredAction(@Nullable Action action) {
        INSTANCE.hoveredAction = action;
    }

    // Keep the close-up anchored to the chair's axis even if nudged by a companion.
    public static Vec3 eye(float partial) {
        var mc = Minecraft.getInstance();
        Vec3 start = mc.player.getEyePosition(partial);
        var dealer = mc.level.getEntity(INSTANCE.page.entity());
        if (dealer == null) return start;
        float t = INSTANCE.age + partial;
        Scene scene = INSTANCE.page.scene();
        float blend = scene == Scene.ARRIVE ? smooth(t / 22.0F) : 1.0F;
        // Subtle leaning push-in on tense beats (self/other shots, rewind, or hovering high-stakes choices).
        float leanIn = 0.10F * INSTANCE.hoverOtherBlend - 0.06F * INSTANCE.hoverSelfBlend + 0.08F * INSTANCE.hoverDangerBlend;
        if (scene == Scene.PLAYER_OTHER || scene == Scene.HOUSE_OTHER) {
            leanIn = Mth.lerp(smooth(t / 12.0F) * smooth((26.0F - t) / 8.0F), leanIn, .11F);
        } else if (scene == Scene.AWAKEN) {
            // Slow dread dolly-in as he sits up, peels his gloves, and leans across the table.
            float rise = smooth((t - 18.0F) / 36.0F) * 0.24F;
            float whisperPush = smooth((t - 82.0F) / 22.0F) * 0.26F;
            float release = smooth((t - 118.0F) / 12.0F);
            leanIn = Mth.lerp(release, rise + whisperPush, 0.08F);
        }
        Vec3 face = dealer.position().add(0, 1.63, 0);
        Vec3 forward = Vec3.directionFromRotation(0, dealer.getYRot());
        Vec3 seat = face.add(forward.scale(2.94 - leanIn));
        var hit = mc.level.clip(new ClipContext(face, seat, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, mc.player));
        if (hit.getType() == HitResult.Type.BLOCK) seat = hit.getLocation().subtract(forward.scale(.18));
        return start.lerp(seat, blend);
    }

    public static void receive(DealerDialogue next) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !mc.player.isAlive() || mc.level == null) return;
        var previous = INSTANCE.page;
        if (previous != null && previous.entity() == next.entity() && next.revision() <= previous.revision()) return;
        INSTANCE.entry = INSTANCE.last;
        INSTANCE.last = null;
        INSTANCE.page = next;
        INSTANCE.age = 0;
        INSTANCE.awakenCurtainTicks = 0;
        INSTANCE.awakenTypeChars = 0;
        INSTANCE.selfEffects.reset();
        INSTANCE.hoveredAction = null;
        if (next.scene() == Scene.BREACH || next.scene() == Scene.VANISH) {
            if (DealerScreen.isTableOpen()) mc.setScreen(null);
            if (!next.speech().getString().isEmpty())
                RabbitWhisperHud.showLocal(DialogueSpeaker.INNER_VOICE, next.speech());
        } else if (next.scene() == Scene.AWAKEN) {
            if (DealerScreen.isTableOpen()) mc.setScreen(null);
        } else {
            DealerScreen.table(next);
        }
    }

    @Override public Set<FirstPersonChannel> channels(FirstPersonFrame frame) {
        if (page != null && (DealerScreen.isTableOpen()
                || (page.scene() == Scene.BREACH || page.scene() == Scene.AWAKEN) && frame.firstPerson())) {
            return CHANNELS;
        }
        return awakenCurtainTicks > 0 && frame.firstPerson() ? Set.of(FirstPersonChannel.OVERLAY) : Set.of();
    }

    @Override public void tick(FirstPersonFrame frame) {
        if (awakenCurtainTicks > 0) awakenCurtainTicks--;
        if (page == null) return;
        age++;
        tableTicks++;

        // Smooth hover anticipation weights (only active on interactive decision scenes).
        boolean interactive = page.scene().ticks == 0 && DealerScreen.isTableOpen();
        oldSelf = hoverSelfBlend;
        oldOther = hoverOtherBlend;
        oldDanger = hoverDangerBlend;
        oldUtility = hoverUtilityBlend;
        oldPeek = peek;
        oldRewind = rewind;
        peek += ((interactive && hoveredAction == Action.PEEK ? 1 : 0) - peek) * .26F;
        rewind += ((interactive && hoveredAction == Action.REWIND ? 1 : 0) - rewind) * .20F;
        float selfTarget = interactive && hoveredAction == Action.SELF ? 1.0F : 0.0F;
        float otherTarget = interactive && hoveredAction == Action.OTHER ? 1.0F : 0.0F;
        float dangerTarget = interactive && (hoveredAction == Action.STRIKE || hoveredAction == Action.LEAVE) ? 1.0F : 0.0F;
        float utilTarget = interactive && (hoveredAction == Action.PEEK || hoveredAction == Action.REWIND
                || hoveredAction == Action.SWITCH || hoveredAction == Action.PRAY) ? 1.0F : 0.0F;
        hoverSelfBlend += (selfTarget - hoverSelfBlend) * 0.24F;
        hoverOtherBlend += (otherTarget - hoverOtherBlend) * 0.24F;
        hoverDangerBlend += (dangerTarget - hoverDangerBlend) * 0.24F;
        hoverUtilityBlend += (utilTarget - hoverUtilityBlend) * 0.24F;

        selfEffects.tick(hoverSelfBlend);

        // The spawn packet may arrive a tick after the initial invitation.
        if (age > 6 && !(frame.minecraft().level.getEntity(page.entity()) instanceof Dealer)) {
            boolean wasAwaken = page.scene() == Scene.AWAKEN;
            if (DealerScreen.isTableOpen()) frame.minecraft().setScreen(null);
            reset();
            if (wasAwaken) awakenCurtainTicks = 12;
        }
    }

    @Override public void audioTick(FirstPersonFrame frame, boolean ownsAudio) {
        if (!ownsAudio || age < 1) return;
        Scene scene = page.scene();
        selfEffects.audioTick(frame.player(), hoverSelfBlend, true);

        SoundEvent cue = null;
        float volume = 0.80F;
        float pitch = 1.0F;
        if (scene == Scene.ARRIVE) {
            if (age == 1) WonderlandAudioDirector.triggerVacuumSilence(44);
            if (age % 3 == 0 && age <= 18) { cue = SoundEvents.CANDLE_EXTINGUISH; pitch = 0.68F; }
            if (age == 20) { cue = SoundEvents.WOODEN_DOOR_OPEN; pitch = 0.62F; }
            if (age == 28 && WonderlandSounds.VOID_HUM.isPresent()) {
                cue = WonderlandSounds.VOID_HUM.get(); volume = 0.45F; pitch = 0.85F;
            }
        } else if (scene == Scene.LOAD) {
            if (age == 2) cue = RevolverSounds.OPEN.get();
            for (int i = 0; i < 6; i++) if (age == DealerMotion.seatTick(i)) {
                cue = RevolverSounds.SEAT.get(); pitch = .94F + i * .03F;
            }
            if (age == 18) cue = RevolverSounds.SPIN.get();
            if (age == 23) cue = RevolverSounds.CLOSE.get();
        } else if (scene == Scene.INSPECT) {
            if (age == 7) cue = RevolverSounds.OPEN.get();
            if (age == 12) { cue = RevolverSounds.WHEEL_TICK.get(); pitch = page.live() ? 0.86F : 1.18F; }
            if (age == 20) cue = RevolverSounds.CLOSE.get();
        } else if (scene == Scene.REVERSE) {
            if (age == 5) { cue = PocketWatchSounds.OPEN.get(); volume = 0.72F; }
            if (age == 10 || age == 13 || age == 16) {
                cue = PocketWatchSounds.TICK.get(); volume = 0.75F; pitch = 1.28F - (age - 10) * 0.06F;
            }
            if (age == 17) {
                frame.player().playSound(SoundEvents.AMETHYST_BLOCK_CHIME, 0.65F, 0.78F);
            }
            if (age == 21) { cue = PocketWatchSounds.CLOSE.get(); volume = 0.72F; }
        } else if (scene == Scene.EXCHANGE) {
            if (age == 7) cue = RevolverSounds.OPEN.get();
            if (age == 11) { cue = RevolverSounds.EJECT.get(); volume = 0.68F; }
            if (age == 16) { cue = RevolverSounds.SEAT.get(); pitch = 1.05F; }
            if (age == 21) cue = RevolverSounds.CLOSE.get();
        } else if (scene.shot()) {
            if (age == 9) {
                cue = RevolverSounds.COCK.get();
                pitch = scene == Scene.PLAYER_SELF || scene == Scene.HOUSE_OTHER ? 0.88F : 1.02F;
            }
            if (age == 12 && (scene == Scene.PLAYER_SELF || scene == Scene.HOUSE_OTHER)) {
                var hb = WonderlandSounds.HEARTBEAT_CLOSE.isPresent()
                        ? WonderlandSounds.HEARTBEAT_CLOSE.get() : SoundEvents.WARDEN_HEARTBEAT;
                frame.player().playSound(hb, 0.75F, 0.92F);
            }
            if (age == FIRE) {
                if (page.live()) {
                    cue = RevolverSounds.FIRE.get();
                    volume = 0.95F;
                    pitch = scene == Scene.PLAYER_SELF || scene == Scene.HOUSE_OTHER ? 0.80F : 0.92F;
                } else {
                    // Authentic metallic dry-fire snap instead of a pitched gunshot.
                    cue = RevolverSounds.DRY.get();
                    volume = 0.92F;
                    pitch = 1.04F;
                }
            }
            if (age == FIRE + 3 && page.live() && (scene == Scene.PLAYER_OTHER || scene == Scene.HOUSE_SELF)) {
                frame.player().playSound(RevolverSounds.HIT_ENTITY.get(), 0.78F, 0.84F);
            }
            if (age == FIRE + 5) {
                if (page.live()) {
                    cue = SoundEvents.CHAIN_BREAK; volume = 0.75F; pitch = 0.86F;
                } else if (scene == Scene.PLAYER_SELF || scene == Scene.HOUSE_OTHER) {
                    cue = SoundEvents.PLAYER_BREATH; volume = 0.58F; pitch = 0.82F;
                } else {
                    cue = RevolverSounds.WHEEL_TICK.get(); volume = 0.65F;
                }
            }
        } else if (scene == Scene.LAUGH) {
            if (age == 4) { cue = SoundEvents.CHAIN_STEP; volume = 0.55F; pitch = 0.72F; }
        } else if (scene == Scene.BREACH && age == 7) {
            cue = SoundEvents.CHAIN_BREAK; volume = 0.95F; pitch = 0.68F;
            WonderlandAudioDirector.triggerVacuumSilence(34);
        } else if (scene == Scene.AWAKEN) {
            if (age == 1) {
                WonderlandAudioDirector.triggerVacuumSilence(124);
                cue = SoundEvents.PLAYER_ATTACK_STRONG; volume = 0.85F; pitch = 0.72F;
            } else if (age <= 18 && age % 3 == 0) {
                cue = SoundEvents.CANDLE_EXTINGUISH; volume = 0.72F; pitch = 0.80F - (age / 3) * 0.04F;
            } else if (age == 20) {
                cue = SoundEvents.WOODEN_TRAPDOOR_OPEN; volume = 0.48F; pitch = 0.46F;
                if (WonderlandSounds.VOID_HUM.isPresent()) {
                    frame.player().playSound(WonderlandSounds.VOID_HUM.get(), 0.55F, 0.78F);
                }
            } else if (age == 34) {
                cue = WonderlandSounds.HEARTBEAT_CLOSE.isPresent()
                        ? WonderlandSounds.HEARTBEAT_CLOSE.get() : SoundEvents.WARDEN_HEARTBEAT;
                volume = 0.82F; pitch = 0.85F;
            } else if (age == 42) {
                cue = SoundEvents.BONE_BLOCK_BREAK; volume = 0.45F; pitch = 1.48F;
            } else if (age == 52) {
                if (WonderlandSounds.FLESH_TUG.isPresent()) {
                    frame.player().playSound(WonderlandSounds.FLESH_TUG.get(), 0.44F, 0.86F);
                }
                cue = SoundEvents.ARMOR_EQUIP_LEATHER; volume = 0.56F; pitch = 0.76F;
            } else if (age == 62) {
                cue = SoundEvents.ARMOR_EQUIP_LEATHER; volume = 0.44F; pitch = 0.94F;
            } else if (age == 67) {
                cue = SoundEvents.WOOL_PLACE; volume = 0.48F; pitch = 0.84F;
            } else if (age == 75) {
                if (WonderlandSounds.FLESH_TUG.isPresent()) {
                    frame.player().playSound(WonderlandSounds.FLESH_TUG.get(), 0.48F, 0.80F);
                }
                cue = SoundEvents.ARMOR_EQUIP_LEATHER; volume = 0.60F; pitch = 0.70F;
            } else if (age == 83) {
                cue = SoundEvents.ARMOR_EQUIP_LEATHER; volume = 0.46F; pitch = 0.88F;
            } else if (age == 88) {
                frame.player().playSound(SoundEvents.WOOL_PLACE, 0.50F, 0.78F);
                cue = SoundEvents.CHAIN_STEP; volume = 0.65F; pitch = 0.72F;
            } else if (age == 90) {
                var hb = WonderlandSounds.HEARTBEAT_CLOSE.isPresent()
                        ? WonderlandSounds.HEARTBEAT_CLOSE.get() : SoundEvents.WARDEN_HEARTBEAT;
                frame.player().playSound(hb, 0.95F, 0.78F);
                if (WonderlandSounds.REAR_BREATH.isPresent()) {
                    frame.player().playSound(WonderlandSounds.REAR_BREATH.get(), 0.62F, 0.84F);
                }
                if (WonderlandSounds.MUSIC_BOX_BROKEN.isPresent()) {
                    cue = WonderlandSounds.MUSIC_BOX_BROKEN.get(); volume = 0.36F; pitch = 0.72F;
                }
            } else if (age > 90 && age < 118) {
                String full = page.speech().getString();
                if (!full.isEmpty()) {
                    int chars = Mth.clamp((int) ((age - 90) * 0.74F), 0, full.length());
                    if (chars > awakenTypeChars) {
                        awakenTypeChars = chars;
                        if (chars % 2 == 1) {
                            frame.player().playSound(PocketWatchSounds.TICK.get(), 0.22F, 0.76F + (chars % 5) * 0.04F);
                        }
                    }
                }
            } else if (age == 110) {
                cue = RevolverSounds.COCK.get(); volume = 0.92F; pitch = 0.84F;
            } else if (age == 120) {
                frame.player().playSound(RevolverSounds.SPIN.get(), 0.92F, 0.90F);
                cue = SoundEvents.CHAIN_BREAK; volume = 0.96F; pitch = 0.66F;
            }
        } else if (scene == Scene.OFFER && age == 17) {
            cue = RevolverSounds.SPIN.get();
        }
        if (cue != null) frame.player().playSound(cue, volume, pitch);
    }

    private static float smooth(float t) {
        float f = Mth.clamp(t, 0, 1);
        return f * f * (3 - 2 * f);
    }

    @Override public boolean hands(FirstPersonFrame frame, RenderHandEvent event) {
        if (!WonderlandClientConfig.customFirstPersonAnimationsEnabled()) return false;
        Scene scene = page.scene();
        if ((scene != Scene.TURN && !scene.playerShot() && !scene.handling()) || event.getHand() != InteractionHand.MAIN_HAND) return true;
        float t = age + frame.partialTick();
        var arm = frame.player().getMainArm();
        float side = arm == HumanoidArm.RIGHT ? -1 : 1;
        float pt = frame.partialTick();
        var ready = DealerMotion.ready(Mth.lerp(pt, oldSelf, hoverSelfBlend), Mth.lerp(pt, oldOther, hoverOtherBlend),
                Mth.lerp(pt, oldPeek, peek), Mth.lerp(pt, oldRewind, rewind),
                entry == null && scene == Scene.TURN ? smooth(t / 7) : 1, side);
        var motion = scene == Scene.TURN ? ready : DealerMotion.sample(scene, t, side);
        if (entry != null && t < 8) {
            float progress = smooth(t / (scene == Scene.TURN ? 5F : 8F));
            if (scene == Scene.REVERSE && !entry.watch().visible()) {
                motion = entry.towards(DealerMotion.ready(0, 0, 0, progress, 1, side), smooth(t / 4));
            } else motion = entry.towards(motion, progress);
        }
        if (scene.handling() || scene == Scene.PLAYER_SELF && !page.live()) {
            motion = motion.towards(ready, DealerMotion.ease(t, scene == Scene.REVERSE ? 23 : 21, 27));
        }
        last = motion;
        int light = LightTexture.pack(Math.max(13, LightTexture.block(event.getPackedLight())),
                LightTexture.sky(event.getPackedLight()));
        event = new RenderHandEvent(event.getHand(), event.getPoseStack(), event.getMultiBufferSource(), light,
                pt, event.getInterpolatedPitch(), 0, 0, event.getItemStack());
        var wp = motion.watch();
        if (wp.visible() && wp.lift() > .01F) {
            if (watchProp.isEmpty()) watchProp = new ItemStack(WonderlandItems.RABBIT_POCKET_WATCH.get());
            event.getPoseStack().pushPose();
            float center = arm == HumanoidArm.RIGHT ? .30F : -.40F;
            event.getPoseStack().translate(-center, -.65F * (1 - wp.lift()) + .055F, 0);
            PocketWatchHandRenderer.renderProp(event, frame.player(), watchProp,
                    wp.lift(), wp.lid(), wp.needle(), wp.project(), wp.glow(), wp.pitchKick(), wp.rollKick());
            event.getPoseStack().popPose();
            if (wp.lift() > .4F) return true;
        }
        if (revolverProp.isEmpty()) revolverProp = new ItemStack(WonderlandItems.REVOLVER.get());
        var parts = RevolverHandEffects.parts(revolverProp);
        if (parts == null) return false;
        var cartridge = page.live() ? Cartridge.SCATTER : Cartridge.BLANK;
        float shot = scene.playerShot() && t >= FIRE ? t - FIRE : Float.POSITIVE_INFINITY;
        var mechanism = RevolverMechanism.sample(true, motion.frame().open(), shot, Float.POSITIVE_INFINITY, motion.inward(), t);
        if (scene.playerShot() && t < FIRE) {
            mechanism = new RevolverMechanism.State(
                    mechanism.hammerDegrees() * smooth((t - 7.0F) / 2.2F),
                    RevolverMechanism.TRIGGER_PULLED * smooth((t - 12.0F) / 3.0F));
        }
        // Suppress bright gunfire muzzle flash on dry-fire blanks during the table game;
        // real blanks in the gun still keep a subtle hammer snap & click.
        var recoil = scene.playerShot() && t >= FIRE && !page.live()
                ? RevolverRecoil.State.REST
                : RevolverRecoil.sample(shot, 0.92F, Cartridge.STANDARD);
        var sample = new FirearmPose.HandFrame(revolverProp, arm, motion.frame(),
                ((RevolverItem) revolverProp.getItem()).cylinder(revolverProp), cartridge,
                recoil, motion.drum(), mechanism, 0, RevolverLocomotion.Pose.REST);
        var pose = event.getPoseStack();
        pose.pushPose();
        pose.translate(-side * .108F * motion.inward(), 0, 0);
        if (shot < 4 && !page.live()) {
            float snap = RevolverRecoil.impulse(shot, .18F, .55F);
            pose.translate(0, .012F * snap, .018F * snap);
            pose.mulPose(com.mojang.math.Axis.XP.rotationDegrees(1.2F * snap));
        }
        RevolverHandEffects.render(sample, parts, frame.player(), event,
                motion.supportHand(), motion.supportHand(), motion.draw(), motion.inward(), true);
        pose.popPose();
        return true;
    }

    @Override public void camera(FirstPersonFrame frame, ViewportEvent.ComputeCameraAngles event) {
        var dealer = frame.minecraft().level.getEntity(page.entity());
        if (dealer == null) return;
        float t = age + frame.partialTick();
        float totalTime = tableTicks + frame.partialTick();
        Scene scene = page.scene();
        float scale = frame.effectScale();

        // Subtle target shift: look slightly down at the felt/revolver during LOAD & handling,
        // squarely at the dealer's grinning mask during shots, decisions & AWAKEN.
        double aimY = 1.31 - (scene == Scene.LOAD || scene == Scene.INSPECT || scene == Scene.EXCHANGE
                ? .09 * smooth(t / 9) * smooth((scene.ticks - t) / 7) : 0);
        if (scene == Scene.AWAKEN) {
            // Follow him from slumped chair -> peeling hands -> grinning face -> standing surge
            float lookHands = smooth((t - 44.0F) / 12.0F) * (1.0F - smooth((t - 84.0F) / 10.0F));
            float lookFace = smooth((t - 86.0F) / 14.0F);
            float standRise = smooth((t - 115.0F) / 14.0F);
            aimY = 1.38 - 0.11 * lookHands + 0.16 * lookFace + 0.42 * standRise;
        }
        var delta = dealer.position().add(0, aimY, 0).subtract(event.getCamera().getPosition());
        float focus = scene == Scene.ARRIVE ? smooth(t / 22.0F) : 1.0F;
        float baseYaw = (float) Math.toDegrees(Math.atan2(-delta.x, delta.z));
        float basePitch = (float) -Math.toDegrees(Math.atan2(delta.y, delta.horizontalDistance()));

        // Organic seated breathing sway (subtle, never nauseating).
        float breathPitch = 0.24F * Mth.sin(totalTime * 0.062F) * scale;
        float breathYaw = 0.18F * Mth.cos(totalTime * 0.047F) * scale;
        float breathRoll = 0.16F * Mth.sin(totalTime * 0.053F) * scale;

        // Interactive hover anticipation: slight tension tremor/tilt when weighing a decision.
        float hoverPitch = (-0.65F * hoverOtherBlend + 0.55F * hoverSelfBlend - 0.85F * hoverDangerBlend) * scale;
        float hoverRoll = (0.75F * hoverSelfBlend - 0.55F * hoverOtherBlend + 0.90F * hoverDangerBlend
                * Mth.sin(totalTime * 0.42F)) * scale;

        // Shot & rewind cinematic camera motion.
        float kickPitch = 0.0F;
        float kickYaw = 0.0F;
        float kickRoll = 0.0F;
        if (scene == Scene.PLAYER_OTHER && t >= FIRE) {
            float k = smooth(1.0F - (t - FIRE) / 6.5F) * scale * (page.live() ? 1.0F : 0.22F);
            kickPitch -= k * 3.8F;
            kickRoll += k * 1.6F;
        } else if (scene == Scene.HOUSE_SELF && t >= FIRE && page.live()) {
            float k = smooth(1.0F - (t - FIRE) / 6.0F) * scale;
            kickPitch -= k * 1.8F;
            kickRoll -= k * 1.1F;
        } else if (scene == Scene.REVERSE) {
            float rewindPulse = Mth.sin(Mth.PI * DealerMotion.ease(t, 8.5F, 19.5F)) * scale;
            kickRoll -= 2.2F * rewindPulse;
            kickPitch += 1.4F * rewindPulse;
        } else if (scene == Scene.BREACH) {
            float jolt = smooth(1.0F - t / 12.0F) * scale;
            kickPitch -= 4.5F * jolt;
            kickRoll += 4.2F * jolt * Mth.sin(t * 1.3F);
        } else if (scene == Scene.AWAKEN) {
            float strikeJolt = smooth(1.0F - t / 9.0F) * scale;
            kickPitch -= 3.2F * strikeJolt;
            kickRoll += 3.0F * strikeJolt * Mth.sin(t * 1.5F);
            float crackSnap = smooth((t - 40.0F) / 4.0F) * (1.0F - smooth((t - 46.0F) / 8.0F)) * scale;
            kickRoll -= 1.6F * crackSnap;
            float dutch = smooth((t - 80.0F) / 18.0F) * (1.0F - smooth((t - 118.0F) / 10.0F)) * scale;
            kickRoll += 2.8F * dutch + 0.35F * dutch * Mth.sin(totalTime * 0.72F);
        }

        // Layer RevolverSelfEffects head-whip / flinch when shooting self or being shot by the dealer.
        float inward = scene == Scene.PLAYER_SELF
                ? DealerMotion.ease(t, 6.5F, 12.8F) * (1.0F - DealerMotion.ease(t, 19.2F, 24.5F))
                : 0.0F;
        var selfSample = impact(frame, t, inward, scale * .72F);

        event.setYaw(Mth.rotLerp(focus, event.getYaw(), baseYaw) + breathYaw + kickYaw + selfSample.camYaw());
        event.setPitch(Mth.lerp(focus, event.getPitch(), basePitch) + breathPitch + hoverPitch + kickPitch + selfSample.camPitch());
        event.setRoll(event.getRoll() + breathRoll + hoverRoll + kickRoll + selfSample.camRoll());
    }

    @Override public void fov(FirstPersonFrame frame, ViewportEvent.ComputeFov event) {
        if (!event.usedConfiguredFov()) return;
        float t = age + frame.partialTick();
        Scene scene = page.scene();
        float scale = frame.effectScale();
        float focus = scene == Scene.ARRIVE ? smooth(t / 22.0F) : 1.0F;

        float zoom = 2.8F * hoverSelfBlend + 2.4F * hoverOtherBlend + 3.2F * hoverDangerBlend + 1.2F * hoverUtilityBlend;
        if (scene.shot()) {
            zoom = Mth.lerp(smooth(t / 12.0F) * smooth((26.0F - t) / 8.0F), zoom,
                    scene == Scene.PLAYER_SELF || scene == Scene.HOUSE_OTHER ? 6F : 5F);
        } else if (scene == Scene.REVERSE) {
            zoom += 4.5F * Mth.sin(Mth.PI * DealerMotion.ease(t, 8.0F, 20.0F));
        } else if (scene == Scene.AWAKEN) {
            float sitZoom = smooth((t - 18.0F) / 34.0F) * 9.0F;
            float lineZoom = smooth((t - 82.0F) / 20.0F) * 6.5F;
            float release = smooth((t - 118.0F) / 12.0F);
            zoom = Mth.lerp(release, sitZoom + lineZoom, 2.0F);
        }

        float inward = scene == Scene.PLAYER_SELF
                ? DealerMotion.ease(t, 6.5F, 12.8F) * (1.0F - DealerMotion.ease(t, 19.2F, 24.5F))
                : 0.0F;
        var selfSample = impact(frame, t, inward, scale * .65F);

        event.setFOV(Mth.lerp(focus * scale, event.getFOV(), 66.0F - zoom + selfSample.fovOffset()));
    }

    @Override public void overlay(FirstPersonFrame frame, GuiGraphics gui) {
        int w = gui.guiWidth(), h = gui.guiHeight();
        float scale = frame.effectScale();
        if (page == null) {
            // Smooth post-AWAKEN blackout curtain fade-out so the boss emerges seamlessly from shadow.
            if (awakenCurtainTicks > 0 && frame.firstPerson()) {
                float u = Mth.clamp((awakenCurtainTicks - frame.partialTick()) / 12.0F, 0.0F, 1.0F);
                float alpha = u * u * (3.0F - 2.0F * u) * 0.78F * scale;
                if (alpha > 0.005F) {
                    gui.fill(0, 0, w, h, (int) (alpha * 255) << 24 | 0x09060d);
                }
            }
            return;
        }
        float t = age + frame.partialTick();
        float totalTime = tableTicks + frame.partialTick();
        Scene scene = page.scene();

        // 1. Subtle persistent tabletop candlelit atmosphere vignette + hover danger pulse.
        if (frame.firstPerson() && scale > 0.01F) {
            float baseVignette = 0.22F + 0.16F * hoverSelfBlend + 0.22F * hoverDangerBlend
                    + (scene == Scene.HOUSE_OTHER ? 0.24F * smooth(t / 12.0F) * smooth((27.0F - t) / 8.0F) : 0.0F);
            boolean crimsonVignette = hoverDangerBlend > 0.15F || scene == Scene.HOUSE_OTHER;
            if (scene == Scene.AWAKEN) {
                float dread = smooth((t - 12.0F) / 38.0F) * 0.42F + smooth((t - 80.0F) / 18.0F) * 0.16F;
                float pulse = 0.04F * Mth.sin(totalTime * 0.26F);
                baseVignette = Mth.clamp(0.26F + dread + pulse, 0.0F, 0.85F);
                crimsonVignette = t >= 20.0F;
            }
            drawTableVignette(gui, w, h, baseVignette * scale, crimsonVignette);
        }

        // 2. Time-rewind violet-gold chrono shimmer during REVERSE.
        if (scene == Scene.REVERSE && frame.firstPerson() && scale > 0.01F) {
            float chrono = Mth.sin(Mth.PI * DealerMotion.ease(t, 7.5F, 21.0F)) * scale;
            if (chrono > 0.01F) {
                int rimA = Mth.clamp(Math.round(chrono * 92.0F), 0, 120);
                gui.fillGradient(0, 0, w, Math.round(h * 0.24F), (rimA << 24) | 0x3A2064, 0x003A2064);
                gui.fillGradient(0, Math.round(h * 0.76F), w, h, 0x003A2064, (rimA << 24) | 0x3A2064);
                int washA = Mth.clamp(Math.round(chrono * 28.0F), 0, 48);
                gui.fill(0, 0, w, h, (washA << 24) | 0xC8A4FF);
            }
        }

        // 3. Visceral RevolverSelfEffects overlay (arterial flash, blood splatter + drips, tunnel vignette)
        //    for PLAYER_SELF and HOUSE_OTHER impacts & inward aim tension.
        float inward = scene == Scene.PLAYER_SELF
                ? DealerMotion.ease(t, 6.5F, 12.8F) * (1.0F - DealerMotion.ease(t, 19.2F, 24.5F))
                : 0.0F;
        var selfSample = impact(frame, t, inward, scale * .85F);
        if (frame.firstPerson() && selfSample.hasOverlay()) {
            RevolverSelfEffects.renderOverlay(gui, w, h, selfSample, totalTime);
        }
        if (scene == Scene.PLAYER_SELF || scene == Scene.HOUSE_OTHER) {
            float elapsed = t - FIRE;
            float close = DealerMotion.ease(elapsed, 0, 1.8F) * (1 - DealerMotion.ease(elapsed, 2, page.live() ? 9 : 4))
                    * scale * (page.live() ? .86F : .15F);
            if (close > .015F) {
                gui.flush();
                RenderSystem.enableBlend();
                RenderSystem.defaultBlendFunc();
                LichGrabCinematicClient.drawCurvedEyelids(gui.pose().last().pose(), w, h, close);
                RenderSystem.disableBlend();
            }
        }

        // 4. ARRIVE / BREACH / AWAKEN blackout curtain.
        float dark = scene == Scene.ARRIVE ? smooth(t / 18.0F) * smooth((33.0F - t) / 10.0F)
                : scene == Scene.BREACH ? smooth(t / 12.0F) * smooth((31.0F - t) / 15.0F)
                : scene == Scene.AWAKEN ? smooth((t - 120.0F) / 6.0F) * 0.78F : 0.0F;
        if (dark > 0.005F && frame.firstPerson()) {
            gui.fill(0, 0, w, h, (int) (dark * 255 * scale) << 24 | 0x09060d);
        }

        // 4b. AWAKEN chilling typewriter line ("原来……你喜欢这种玩法啊。") at ticks 90..123
        if (scene == Scene.AWAKEN && t >= 90.0F && t < 123.0F) {
            String full = page.speech().getString();
            if (!full.isEmpty()) {
                int chars = Mth.clamp((int) ((t - 90.0F) * 0.74F), 1, full.length());
                String shown = full.substring(0, chars);
                float alpha = smooth((t - 90.0F) / 5.0F) * (1.0F - smooth((t - 117.0F) / 6.0F));
                if (alpha > 0.02F) {
                    var font = frame.minecraft().font;
                    int cx = w / 2;
                    int y = Math.round(h * 0.77F);
                    int half = Math.max(font.width(full), font.width(shown)) / 2 + 16;
                    int bgA = Mth.clamp(Math.round(alpha * 195.0F), 0, 210);
                    int ruleA = Mth.clamp(Math.round(alpha * 220.0F), 0, 235);
                    int txtA = Mth.clamp(Math.round(alpha * 255.0F), 4, 255);
                    gui.fill(cx - half, y - 6, cx + half, y + font.lineHeight + 6, (bgA << 24) | 0x10050A);
                    gui.fill(cx - half, y + font.lineHeight + 6, cx + half, y + font.lineHeight + 7, (ruleA << 24) | 0xB8283E);
                    gui.drawCenteredString(font, shown, cx, y, (txtA << 24) | 0xFFE3DC);
                }
            }
        }

        // 5. Distinct handling captions for INSPECT / REVERSE / EXCHANGE.
        if (scene.handling() && t >= (scene == Scene.EXCHANGE ? 16 : 12) && t < 27.0F) {
            String key = switch (scene) {
                case REVERSE -> page.live() ? "rewind_live" : "rewind_blank";
                case EXCHANGE -> page.live() ? "switch_live" : "switch_blank";
                default -> page.live() ? "live" : "blank";
            };
            caption(gui, frame, key, page.live(), .77F);
        }

        // 6. Outgoing shot flash (for shots aimed at the Dealer; player-hit shots use selfEffects above) + result ribbon.
        if (scene.shot() && t >= FIRE && t < scene.ticks) {
            if ((scene == Scene.PLAYER_OTHER || scene == Scene.HOUSE_SELF) && frame.firstPerson() && page.live()) {
                float flash = smooth(1.0F - (t - FIRE) / 3.5F) * scale;
                if (flash > 0.01F) {
                    gui.fill(0, 0, w, h, (int) (flash * 74) << 24 | 0xffd2ac);
                }
            }
            boolean player = scene == Scene.HOUSE_OTHER || scene == Scene.PLAYER_SELF;
            String blank = scene == Scene.PLAYER_SELF ? "again" : scene == Scene.HOUSE_SELF ? "house_again" : "pass";
            caption(gui, frame, !page.live() ? blank : player ? "hit_player" : "hit_house", page.live(), .86F);
        } else if (t < FIRE && (scene == Scene.HOUSE_OTHER || scene == Scene.HOUSE_SELF)) {
            caption(gui, frame, "their_turn", false, .86F);
        }
    }

    private RevolverSelfEffects.Sample impact(FirstPersonFrame frame, float t, float inward, float scale) {
        float dt = t - FIRE;
        boolean hit = (page.scene() == Scene.PLAYER_SELF || page.scene() == Scene.HOUSE_OTHER) && dt >= 0 && dt < 12;
        float side = frame.player().getMainArm() == HumanoidArm.RIGHT ? 1 : -1;
        float aim = Math.max(inward, hoverSelfBlend * .88F);
        var s = RevolverSelfEffects.evaluate(aim, hit, page.live(), dt, page.live() ? .74F : .32F,
                side, scale, tableTicks + frame.partialTick());
        if (!hit) return s;
        float fade = 1 - DealerMotion.ease(dt, page.live() ? 4 : 1, page.live() ? 12 : 5);
        return new RevolverSelfEffects.Sample(s.aimTension(), page.live() ? s.flashAlpha() * .55F : 0,
                s.flashColor(), 0, s.bloodAlpha() * fade, dt / 26, page.live() ? s.vignetteAlpha() * fade : 0,
                page.live(), s.intensity(), s.camPitch() * fade, s.camYaw() * fade, s.camRoll() * fade, s.fovOffset() * fade);
    }

    private static void drawTableVignette(GuiGraphics gui, int w, int h, float strength, boolean crimson) {
        int band = Math.round(h * 0.20F);
        int a = Mth.clamp(Math.round(strength * 185.0F), 0, 210);
        int rgb = crimson ? 0x26050C : 0x0A050E;
        gui.fillGradient(0, 0, w, band, (a << 24) | rgb, rgb);
        gui.fillGradient(0, h - band, w, h, rgb, (a << 24) | rgb);
        if (crimson && strength > 0.28F) {
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.setShaderColor(0.65F, 0.08F, 0.14F, Mth.clamp((strength - 0.25F) * 0.45F, 0.0F, 0.35F));
            gui.blit(VEIN_VIGNETTE, 0, 0, 0, 0, w, h, w, h);
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            RenderSystem.disableBlend();
        }
    }

    private static void caption(GuiGraphics gui, FirstPersonFrame frame, String key, boolean live, float pos) {
        var result = Component.translatable("dealer.twilight_wonderland." + key);
        var font = frame.minecraft().font;
        int x = gui.guiWidth() / 2, y = Math.round(gui.guiHeight() * pos);
        var lines = font.split(result, gui.guiWidth() - 36);
        int half = lines.stream().mapToInt(font::width).max().orElse(0) / 2 + 10;
        int bottom = y + 11 * lines.size() + 2;
        int ink = live ? 0xFFFF9482 : 0xFFE8CF99;
        int border = live ? 0xFFB83A4E : 0xFF8C6E42;
        gui.fill(x - half, y - 4, x + half, bottom, 0xC4180A12);
        gui.fill(x - half, bottom, x + half, bottom + 1, border);
        for (var line : lines) {
            gui.drawCenteredString(font, line, x, y, ink);
            y += 11;
        }
    }

    @Override public void reset() {
        page = null;
        revolverProp = ItemStack.EMPTY;
        watchProp = ItemStack.EMPTY;
        selfEffects.reset();
        age = 0;
        tableTicks = 0;
        awakenCurtainTicks = 0;
        awakenTypeChars = 0;
        entry = last = null;
        peek = rewind = oldSelf = oldOther = oldDanger = oldUtility = oldPeek = oldRewind = 0;
        hoveredAction = null;
        hoverSelfBlend = hoverOtherBlend = hoverDangerBlend = hoverUtilityBlend = 0.0F;
    }
}
