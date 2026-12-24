package dev.twilightwonderland.lake;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.bond.BondScene;
import dev.twilightwonderland.bond.NpcBondManager;
import dev.twilightwonderland.bond.NpcBondRecord;
import dev.twilightwonderland.bond.BrineTearKeepsakeItem;
import dev.twilightwonderland.bond.WonderlandNpc;
import dev.twilightwonderland.client.lake.PastRabbitEmbraceTimeline;
import dev.twilightwonderland.companion.CompanionRecord;
import dev.twilightwonderland.companion.CompanionVessel;
import dev.twilightwonderland.config.WonderlandConfig;
import dev.twilightwonderland.grapple.GrappleManager;
import dev.twilightwonderland.item.WonderlandItems;
import dev.twilightwonderland.sen.PlayerSen;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;

/**
 * Server-authoritative silent-gesture bond & interaction engine for Past Rabbit ("海兔子 / 过去兔", 23:59)
 * whenever the player is NOT embodied in White Rabbit's vessel (vessel-hijack strangle stays completely intact!).
 */
public final class PastRabbitDialogue {
    public static final long COMFORT_COOLDOWN_TICKS = 900L;   // 45s gentle comfort cooldown
    public static final long GIFT_COOLDOWN_TICKS = 600L;      // 30s gift cooldown
    public static final long BLESSING_COOLDOWN_TICKS = 4800L; // 4m Salt-Lullaby cooldown
    public static final double INTERACT_RANGE_SQ = 12.0D * 12.0D;
    private static final double INTIMATE_SCENE_RANGE_SQ = 3.5D * 3.5D;

    public enum Action {
        COMFORT,
        GIVE_GIFT,
        CLAIM_WATCH,
        BLESSING,
        CLAIM_KEEPSAKE,
        INTIMATE_EMBRACE
    }

    public static void openDialogue(ServerPlayer player, PastRabbitEntity rabbit, Component initialGesture) {
        NpcBondRecord rec = NpcBondManager.get(player, WonderlandNpc.PAST_RABBIT);
        boolean firstTime = !rec.met();
        rec.markMet();
        if (firstTime) {
            rec.addBond(4);
        }
        NpcBondManager.save(player, WonderlandNpc.PAST_RABBIT, rec);

        Component line = initialGesture != null ? initialGesture : pickGreeting(rec, firstTime, isLowSen(player));
        sendState(player, rabbit, rec, line, true);
    }

    public static void handleAction(ServerPlayer player, int entityId, Action action) {
        Entity e = player.level().getEntity(entityId);
        if (!(e instanceof PastRabbitEntity rabbit) || !rabbit.isAlive() || !rabbit.belongsTo(player)
                || !player.isAlive() || player.isSpectator() || rabbit.inBondScene()
                || rabbit.isCorpse() || rabbit.dissolving() || rabbit.isStrangling()
                || rabbit.distanceToSqr(player) > INTERACT_RANGE_SQ) {
            return;
        }
        // Safety guard: never allow peaceful dialogue actions while hijacked in White Rabbit's vessel
        if (CompanionVessel.record(player).embodiedAsRabbit()) return;

        NpcBondRecord rec = NpcBondManager.get(player, WonderlandNpc.PAST_RABBIT);
        boolean lowSen = isLowSen(player);
        long now = player.level().getGameTime();

        switch (action) {
            case COMFORT -> handleComfort(player, rabbit, rec, now, lowSen);
            case GIVE_GIFT -> handleGiveGift(player, rabbit, rec, now, lowSen);
            case CLAIM_WATCH -> handleClaimWatch(player, rabbit, rec);
            case BLESSING -> handleBlessing(player, rabbit, rec, now, lowSen);
            case CLAIM_KEEPSAKE -> handleClaimKeepsake(player, rabbit, rec);
            case INTIMATE_EMBRACE -> handleIntimateEmbrace(player, rabbit, rec, lowSen);
        }
    }

    private static void handleComfort(ServerPlayer player, PastRabbitEntity rabbit, NpcBondRecord rec,
                                      long now, boolean lowSen) {
        rabbit.triggerSilentGesture(player, 8);
        if (!rec.canComfort(now, COMFORT_COOLDOWN_TICKS)) {
            int variant = rec.conversations() % 2;
            rec.recordConversation();
            NpcBondManager.save(player, WonderlandNpc.PAST_RABBIT, rec);
            sendState(player, rabbit, rec,
                    Component.translatable("dialogue.twilight_wonderland.past_rabbit.comfort.idle." + variant),
                    false);
            return;
        }
        int beforeLv = rec.level();
        rec.recordComfort(now, 6);
        int afterLv = rec.level();
        NpcBondManager.save(player, WonderlandNpc.PAST_RABBIT, rec);

        if (player.level() instanceof ServerLevel server) {
            server.sendParticles(ParticleTypes.HEART, rabbit.getX(), rabbit.getY() + 1.45D, rabbit.getZ(),
                    4, 0.3D, 0.25D, 0.3D, 0.02D);
        }
        player.playNotifySound(SoundEvents.BUBBLE_COLUMN_BUBBLE_POP, SoundSource.AMBIENT, 0.36F, 0.88F);
        Component line;
        if (afterLv > beforeLv) {
            line = Component.translatable("dialogue.twilight_wonderland.past_rabbit.tier_up." + afterLv, rec.bond());
        } else if (lowSen) {
            line = Component.translatable("dialogue.twilight_wonderland.past_rabbit.comfort.low_sen");
        } else {
            line = Component.translatable("dialogue.twilight_wonderland.past_rabbit.comfort.lv" + rec.level());
        }
        sendState(player, rabbit, rec, line, false);
    }

    private static void handleGiveGift(ServerPlayer player, PastRabbitEntity rabbit, NpcBondRecord rec,
                                       long now, boolean lowSen) {
        if (!rec.canGift(now, GIFT_COOLDOWN_TICKS)) {
            sendState(player, rabbit, rec,
                    Component.translatable("dialogue.twilight_wonderland.past_rabbit.gift.cooldown"), false);
            return;
        }
        int slot = PastRabbitGifts.findGiftSlot(player);
        if (slot < 0) {
            sendState(player, rabbit, rec,
                    Component.translatable("dialogue.twilight_wonderland.past_rabbit.gift.none"), false);
            return;
        }
        ItemStack stack = player.getInventory().getItem(slot);
        int gain = PastRabbitGifts.bondGain(stack);
        if (gain <= 0) return;

        boolean loved = gain >= PastRabbitGifts.LOVED_BOND;
        boolean relicShown = PastRabbitGifts.isNonConsumedRelic(stack);
        Component itemName = stack.getHoverName().copy();
        if (!relicShown) {
            stack.shrink(1);
        }

        int beforeLv = rec.level();
        rec.recordGift(now, gain);
        int afterLv = rec.level();
        NpcBondManager.save(player, WonderlandNpc.PAST_RABBIT, rec);

        rabbit.triggerSilentGesture(player, loved ? 12 : 7);
        if (player.level() instanceof ServerLevel server) {
            server.sendParticles(ParticleTypes.HEART, rabbit.getX(), rabbit.getY() + 1.50D, rabbit.getZ(),
                    loved ? 7 : 4, 0.35D, 0.25D, 0.35D, 0.02D);
        }
        player.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.AMBIENT, 0.55F, loved ? 1.28F : 1.04F);

        Component line;
        if (afterLv > beforeLv) {
            line = Component.translatable("dialogue.twilight_wonderland.past_rabbit.tier_up." + afterLv, rec.bond());
        } else if (relicShown) {
            line = Component.translatable("dialogue.twilight_wonderland.past_rabbit.gift.relic", itemName, gain);
        } else if (lowSen) {
            line = Component.translatable("dialogue.twilight_wonderland.past_rabbit.gift.low_sen", itemName, gain);
        } else {
            line = Component.translatable(loved
                    ? "dialogue.twilight_wonderland.past_rabbit.gift.loved"
                    : "dialogue.twilight_wonderland.past_rabbit.gift.liked", itemName, gain);
        }
        sendState(player, rabbit, rec, line, false);
    }

    private static void handleClaimWatch(ServerPlayer player, PastRabbitEntity rabbit, NpcBondRecord rec) {
        CompanionRecord cr = CompanionVessel.record(player);
        if (cr.pastWatchClaimed()) {
            sendState(player, rabbit, rec,
                    Component.translatable("message.twilight_wonderland.past_rabbit.after_grant"), false);
            return;
        }
        boolean canViaProof = canClaimWatchViaProof(player);
        boolean canViaBond = rec.level() >= 2;
        if (!canViaProof && !canViaBond) {
            sendState(player, rabbit, rec,
                    Component.translatable("dialogue.twilight_wonderland.past_rabbit.watch.locked"), false);
            return;
        }
        rabbit.grantPastWatchKeepsake(player);
        rec.addBond(5);
        NpcBondManager.save(player, WonderlandNpc.PAST_RABBIT, rec);
        sendState(player, rabbit, rec,
                Component.translatable("message.twilight_wonderland.past_rabbit.grant_keepsake"), false);
    }

    private static void handleBlessing(ServerPlayer player, PastRabbitEntity rabbit, NpcBondRecord rec,
                                       long now, boolean lowSen) {
        if (rec.level() < 1) {
            sendState(player, rabbit, rec,
                    Component.translatable("dialogue.twilight_wonderland.past_rabbit.blessing.locked"), false);
            return;
        }
        if (!rec.canBlessing(now, BLESSING_COOLDOWN_TICKS)) {
            sendState(player, rabbit, rec,
                    Component.translatable("dialogue.twilight_wonderland.past_rabbit.blessing.cooldown"), false);
            return;
        }
        rec.recordBlessing(now);
        rec.claimRewardBit(NpcBondRecord.BIT_LV1_CLAIMED);
        rec.addBond(2);
        NpcBondManager.save(player, WonderlandNpc.PAST_RABBIT, rec);

        PlayerSen.add(player, 20);
        player.removeEffect(MobEffects.DIG_SLOWDOWN);
        player.removeEffect(MobEffects.BLINDNESS);
        player.removeEffect(MobEffects.DARKNESS);
        player.addEffect(new MobEffectInstance(MobEffects.WATER_BREATHING, 4800, 0, true, false, true));
        player.addEffect(new MobEffectInstance(MobEffects.DOLPHINS_GRACE, 4800, 0, true, false, true));

        rabbit.triggerSilentGesture(player, 14);
        player.playNotifySound(SoundEvents.CONDUIT_ACTIVATE, SoundSource.AMBIENT, 0.45F, 1.35F);
        sendState(player, rabbit, rec,
                Component.translatable(lowSen
                        ? "dialogue.twilight_wonderland.past_rabbit.blessing.serve_low"
                        : "dialogue.twilight_wonderland.past_rabbit.blessing.serve"),
                false);
    }

    private static void handleClaimKeepsake(ServerPlayer player, PastRabbitEntity rabbit, NpcBondRecord rec) {
        if (rec.level() < 2) {
            sendState(player, rabbit, rec,
                    Component.translatable("dialogue.twilight_wonderland.past_rabbit.keepsake.locked"), false);
            return;
        }
        boolean first = rec.claimRewardBit(NpcBondRecord.BIT_LV2_KEEPSAKE);
        boolean alreadyHas = player.getInventory().contains(new ItemStack(WonderlandItems.BRINE_TEAR_KEEPSAKE.get()))
                || BrineTearKeepsakeItem.isEquipped(player);
        if (first || !alreadyHas) {
            ItemStack item = new ItemStack(WonderlandItems.BRINE_TEAR_KEEPSAKE.get());
            if (!player.getInventory().add(item)) {
                player.drop(item, false);
            }
            NpcBondManager.save(player, WonderlandNpc.PAST_RABBIT, rec);
            rabbit.triggerSilentGesture(player, 16);
            if (player.level() instanceof ServerLevel server) {
                server.sendParticles(ParticleTypes.GLOW, rabbit.getX(), rabbit.getY() + 1.4D, rabbit.getZ(),
                        12, 0.35D, 0.35D, 0.35D, 0.04D);
            }
            player.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.AMBIENT, 0.72F, 1.18F);
            sendState(player, rabbit, rec,
                    Component.translatable("dialogue.twilight_wonderland.past_rabbit.keepsake.give"), false);
        } else {
            sendState(player, rabbit, rec,
                    Component.translatable("dialogue.twilight_wonderland.past_rabbit.keepsake.already"), false);
        }
    }

    private static void handleIntimateEmbrace(ServerPlayer player, PastRabbitEntity rabbit, NpcBondRecord rec,
                                              boolean lowSen) {
        if (rec.level() < 3) {
            sendState(player, rabbit, rec,
                    Component.translatable("dialogue.twilight_wonderland.past_rabbit.embrace.locked"), false);
            return;
        }
        if (player.isPassenger() || player.isSleeping() || BondScene.busy(player)) return;
        if (rabbit.distanceToSqr(player) > INTIMATE_SCENE_RANGE_SQ || !rabbit.hasLineOfSight(player)) {
            sendState(player, rabbit, rec,
                    Component.translatable("dialogue.twilight_wonderland.past_rabbit.embrace.too_far"), false);
            return;
        }
        // Strictly player-initiated! Detach active grapple cleanly before starting first-person embrace.
        GrappleManager.forceDetach(player, true);
        int dur = PastRabbitEmbraceTimeline.DURATION_TICKS;
        rabbit.beginListening(player);
        PastRabbitNetwork.sendStartEmbrace(player, rabbit.getId(), rabbit.position(), lowSen, dur);

        long now = player.level().getGameTime();
        if (!rec.claimRewardBit(NpcBondRecord.BIT_LV3_SCENE_SEEN)
                && !rec.canBlessing(now, BLESSING_COOLDOWN_TICKS)) return;
        rec.recordBlessing(now);
        NpcBondManager.save(player, WonderlandNpc.PAST_RABBIT, rec);
        PlayerSen.add(player, 25);
        player.setAirSupply(player.getMaxAirSupply());
        player.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 320, 1, true, false, true));
        player.addEffect(new MobEffectInstance(MobEffects.WATER_BREATHING, 6000, 0, true, false, true));
        player.addEffect(new MobEffectInstance(MobEffects.DOLPHINS_GRACE, 6000, 0, true, false, true));
        player.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, 4800, 1, true, false, true));

    }

    public static boolean canClaimWatchViaProof(ServerPlayer player) {
        boolean hasLocket = DrownedLocketItem.isEquipped(player)
                || player.getMainHandItem().is(WonderlandLakeContent.DROWNED_LOCKET.get())
                || player.getOffhandItem().is(WonderlandLakeContent.DROWNED_LOCKET.get());
        int lakeNotes = Integer.bitCount(player.getPersistentData()
                .getCompound(TwilightWonderland.MOD_ID).getInt("lakeNoteMask"));
        return hasLocket || lakeNotes >= 2;
    }

    private static Component pickGreeting(NpcBondRecord rec, boolean firstTime, boolean lowSen) {
        if (firstTime) {
            return Component.translatable("message.twilight_wonderland.past_rabbit.trace_time");
        }
        if (lowSen) {
            return Component.translatable("dialogue.twilight_wonderland.past_rabbit.greeting.low_sen");
        }
        return Component.translatable("dialogue.twilight_wonderland.past_rabbit.greeting.lv" + rec.level());
    }

    private static boolean isLowSen(ServerPlayer player) {
        return PlayerSen.get(player) <= WonderlandConfig.LOW_SEN_THRESHOLD.get();
    }

    private static void sendState(ServerPlayer player, PastRabbitEntity rabbit, NpcBondRecord rec,
                                  Component gestureText, boolean mayOpen) {
        long now = player.level().getGameTime();
        CompanionRecord cr = CompanionVessel.record(player);
        int comfortCd = (int) Math.ceil(rec.remainingComfortTicks(now, COMFORT_COOLDOWN_TICKS) / 20.0D);
        int giftCd = (int) Math.ceil(rec.remainingGiftTicks(now, GIFT_COOLDOWN_TICKS) / 20.0D);
        int blessCd = (int) Math.ceil(rec.remainingBlessingTicks(now, BLESSING_COOLDOWN_TICKS) / 20.0D);
        int giftSlot = PastRabbitGifts.findGiftSlot(player);
        String giftName = giftSlot >= 0 ? player.getInventory().getItem(giftSlot).getHoverName().getString() : "";
        boolean watchAvailable = !cr.pastWatchClaimed() && (canClaimWatchViaProof(player) || rec.level() >= 2);

        PastRabbitNetwork.sendOpenDialogue(player, new PastRabbitNetwork.OpenPastDialoguePacket(
                rabbit.getId(),
                rec.bond(),
                rec.level(),
                cr.pastWatchClaimed(),
                watchAvailable,
                rec.hasRewardBit(NpcBondRecord.BIT_LV2_KEEPSAKE),
                isLowSen(player),
                comfortCd,
                giftCd,
                blessCd,
                giftSlot >= 0,
                giftName,
                gestureText,
                mayOpen
        ));
    }

    private PastRabbitDialogue() {}
}
