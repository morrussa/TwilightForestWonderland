package dev.twilightwonderland.hatter;

import dev.twilightwonderland.bond.BondScene;
import dev.twilightwonderland.bond.NpcBondManager;
import dev.twilightwonderland.bond.NpcBondRecord;
import dev.twilightwonderland.bond.SeatTagBroochItem;
import dev.twilightwonderland.bond.WonderlandNpc;
import dev.twilightwonderland.client.hatter.MadHatterTeaTimeline;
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

import javax.annotation.Nullable;

/**
 * Server-authoritative player-initiated dialogue, grapple handoff (ungated!), gifts,
 * Six O'Clock tea blessing, Lv.2 Seat-Tag Brooch gift, and Lv.3 Tea-for-Two intimate scene.
 */
public final class MadHatterDialogue {
    public static final long GIFT_COOLDOWN_TICKS = 600L;      // 30s soft cooldown
    public static final long TEA_COOLDOWN_TICKS = 4800L;      // 4m tea buff cooldown
    public static final double INTERACT_RANGE_SQ = 12.0D * 12.0D;
    private static final double INTIMATE_SCENE_RANGE_SQ = 3.5D * 3.5D;

    public enum Action {
        CHAT,
        ASK_GRAPPLE,
        GIVE_GIFT,
        TAKE_TEA,
        CLAIM_BROOCH,
        INTIMATE_TEA
    }

    public static void openDialogue(ServerPlayer player, MadHatterEntity hatter) {
        NpcBondRecord rec = NpcBondManager.get(player, WonderlandNpc.MAD_HATTER);
        boolean firstTime = !rec.met();
        rec.markMet();
        NpcBondManager.save(player, WonderlandNpc.MAD_HATTER, rec);

        boolean lowSen = isLowSen(player);
        Component greeting = pickGreeting(rec, firstTime, lowSen);
        sendState(player, hatter, rec, greeting, lowSen ? (byte) 2 : (byte) 0, true);
    }

    public static void handleAction(ServerPlayer player, int entityId, Action action) {
        Entity e = player.level().getEntity(entityId);
        if (!(e instanceof MadHatterEntity hatter) || !hatter.isAlive() || hatter.inBondScene()
                || !player.isAlive() || player.isSpectator() || hatter.distanceToSqr(player) > INTERACT_RANGE_SQ) {
            return;
        }
        NpcBondRecord rec = NpcBondManager.get(player, WonderlandNpc.MAD_HATTER);
        boolean lowSen = isLowSen(player);
        long now = player.level().getGameTime();

        switch (action) {
            case CHAT -> {
                rec.recordConversation();
                int idx = rec.conversations();
                NpcBondManager.save(player, WonderlandNpc.MAD_HATTER, rec);
                hatter.triggerAnimState(MadHatterEntity.ANIM_TALK, 65, player);
                Component line = pickChatLine(rec, idx, lowSen);
                sendState(player, hatter, rec, line, lowSen ? (byte) 2 : (byte) 0, false);
            }
            case ASK_GRAPPLE -> handleAskGrapple(player, hatter, rec, lowSen);
            case GIVE_GIFT -> handleGiveGift(player, hatter, rec, now, lowSen);
            case TAKE_TEA -> handleTakeTea(player, hatter, rec, now, lowSen);
            case CLAIM_BROOCH -> handleClaimBrooch(player, hatter, rec);
            case INTIMATE_TEA -> handleIntimateTea(player, hatter, rec, lowSen);
        }
    }

    private static void handleAskGrapple(ServerPlayer player, MadHatterEntity hatter, NpcBondRecord rec, boolean lowSen) {
        // Inventory.contains compares tags, including GrappleMode. Count the item across all slots instead.
        var hookItem = WonderlandItems.HATTER_GRAPPLE_HOOK.get();
        if (player.getInventory().countItem(hookItem) == 0 && !player.containerMenu.getCarried().is(hookItem)) {
            boolean firstClaim = rec.claimRewardBit(NpcBondRecord.BIT_INTRO_GIFT);
            ItemStack hook = new ItemStack(hookItem);
            if (!player.getInventory().add(hook)) {
                player.drop(hook, false);
            }
            if (firstClaim) {
                rec.addBond(5);
            }
            NpcBondManager.save(player, WonderlandNpc.MAD_HATTER, rec);
            hatter.triggerAnimState(MadHatterEntity.ANIM_OFFER_TEA, 40, player);
            player.level().playSound(null, hatter.getX(), hatter.getY(), hatter.getZ(),
                    SoundEvents.CHAIN_PLACE, SoundSource.PLAYERS, 0.75F, 1.32F);
            Component line = Component.translatable(firstClaim
                    ? "dialogue.twilight_wonderland.mad_hatter.grapple.give"
                    : "dialogue.twilight_wonderland.mad_hatter.grapple.replace");
            sendState(player, hatter, rec, line, (byte) 1, false);
        } else {
            hatter.triggerAnimState(MadHatterEntity.ANIM_TALK, 55, player);
            Component line = Component.translatable(lowSen
                    ? "dialogue.twilight_wonderland.mad_hatter.grapple.tips_low"
                    : "dialogue.twilight_wonderland.mad_hatter.grapple.tips");
            sendState(player, hatter, rec, line, lowSen ? (byte) 2 : (byte) 0, false);
        }
    }

    private static void handleGiveGift(ServerPlayer player, MadHatterEntity hatter, NpcBondRecord rec,
                                       long now, boolean lowSen) {
        if (!rec.canGift(now, GIFT_COOLDOWN_TICKS)) {
            sendState(player, hatter, rec,
                    Component.translatable("dialogue.twilight_wonderland.mad_hatter.gift.cooldown"),
                    (byte) 0, false);
            return;
        }
        int slot = MadHatterGifts.findGiftSlot(player);
        if (slot < 0) {
            sendState(player, hatter, rec,
                    Component.translatable("dialogue.twilight_wonderland.mad_hatter.gift.none"),
                    (byte) 0, false);
            return;
        }
        ItemStack stack = player.getInventory().getItem(slot);
        int gain = MadHatterGifts.bondGain(stack);
        if (gain <= 0) return;

        boolean loved = gain >= MadHatterGifts.LOVED_BOND;
        Component itemName = stack.getHoverName().copy();
        stack.shrink(1);
        int beforeLv = rec.level();
        rec.recordGift(now, gain);
        int afterLv = rec.level();
        NpcBondManager.save(player, WonderlandNpc.MAD_HATTER, rec);

        hatter.triggerAnimState(MadHatterEntity.ANIM_HAPPY, 36, player);
        if (player.level() instanceof ServerLevel server) {
            server.sendParticles(ParticleTypes.HEART, hatter.getX(), hatter.getY() + 1.55D, hatter.getZ(),
                    loved ? 7 : 4, 0.35D, 0.25D, 0.35D, 0.02D);
        }
        player.level().playSound(null, hatter.getX(), hatter.getY(), hatter.getZ(),
                SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.65F, loved ? 1.38F : 1.12F);

        Component line;
        if (afterLv > beforeLv) {
            line = Component.translatable("dialogue.twilight_wonderland.mad_hatter.tier_up." + afterLv,
                    itemName, gain, rec.bond());
        } else if (lowSen) {
            line = Component.translatable("dialogue.twilight_wonderland.mad_hatter.gift.low_sen", itemName, gain);
        } else {
            line = Component.translatable(loved
                    ? "dialogue.twilight_wonderland.mad_hatter.gift.loved"
                    : "dialogue.twilight_wonderland.mad_hatter.gift.liked", itemName, gain);
        }
        sendState(player, hatter, rec, line, (byte) 1, false);
    }

    private static void handleTakeTea(ServerPlayer player, MadHatterEntity hatter, NpcBondRecord rec,
                                      long now, boolean lowSen) {
        if (rec.level() < 1) {
            sendState(player, hatter, rec,
                    Component.translatable("dialogue.twilight_wonderland.mad_hatter.tea.locked"),
                    (byte) 0, false);
            return;
        }
        if (!rec.canBlessing(now, TEA_COOLDOWN_TICKS)) {
            sendState(player, hatter, rec,
                    Component.translatable("dialogue.twilight_wonderland.mad_hatter.tea.cooldown"),
                    (byte) 0, false);
            return;
        }
        rec.recordBlessing(now);
        rec.claimRewardBit(NpcBondRecord.BIT_LV1_CLAIMED);
        rec.addBond(2);
        NpcBondManager.save(player, WonderlandNpc.MAD_HATTER, rec);

        PlayerSen.add(player, 18);
        player.removeEffect(MobEffects.WEAKNESS);
        player.removeEffect(MobEffects.MOVEMENT_SLOWDOWN);
        player.addEffect(new MobEffectInstance(MobEffects.DIG_SPEED, 4800, 0, true, false, true));
        player.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 240, 0, true, false, true));

        hatter.triggerAnimState(MadHatterEntity.ANIM_OFFER_TEA, 40, player);
        player.level().playSound(null, hatter.getX(), hatter.getY(), hatter.getZ(),
                SoundEvents.HONEY_DRINK, SoundSource.PLAYERS, 0.72F, 1.15F);
        Component line = Component.translatable(lowSen
                ? "dialogue.twilight_wonderland.mad_hatter.tea.serve_low"
                : "dialogue.twilight_wonderland.mad_hatter.tea.serve");
        sendState(player, hatter, rec, line, (byte) 1, false);
    }

    private static void handleClaimBrooch(ServerPlayer player, MadHatterEntity hatter, NpcBondRecord rec) {
        if (rec.level() < 2) {
            sendState(player, hatter, rec,
                    Component.translatable("dialogue.twilight_wonderland.mad_hatter.brooch.locked"),
                    (byte) 0, false);
            return;
        }
        boolean first = rec.claimRewardBit(NpcBondRecord.BIT_LV2_KEEPSAKE);
        boolean alreadyHas = player.getInventory().contains(new ItemStack(WonderlandItems.SEAT_TAG_BROOCH.get()))
                || SeatTagBroochItem.isEquipped(player);
        if (first || !alreadyHas) {
            ItemStack brooch = new ItemStack(WonderlandItems.SEAT_TAG_BROOCH.get());
            if (!player.getInventory().add(brooch)) {
                player.drop(brooch, false);
            }
            NpcBondManager.save(player, WonderlandNpc.MAD_HATTER, rec);
            hatter.triggerAnimState(MadHatterEntity.ANIM_OFFER_TEA, 42, player);
            if (player.level() instanceof ServerLevel server) {
                server.sendParticles(ParticleTypes.ENCHANT, hatter.getX(), hatter.getY() + 1.4D, hatter.getZ(),
                        14, 0.35D, 0.35D, 0.35D, 0.08D);
            }
            player.level().playSound(null, hatter.getX(), hatter.getY(), hatter.getZ(),
                    SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.85F, 1.24F);
            sendState(player, hatter, rec,
                    Component.translatable("dialogue.twilight_wonderland.mad_hatter.brooch.give"),
                    (byte) 1, false);
        } else {
            sendState(player, hatter, rec,
                    Component.translatable("dialogue.twilight_wonderland.mad_hatter.brooch.already"),
                    (byte) 0, false);
        }
    }

    private static void handleIntimateTea(ServerPlayer player, MadHatterEntity hatter, NpcBondRecord rec, boolean lowSen) {
        if (rec.level() < 3) {
            sendState(player, hatter, rec,
                    Component.translatable("dialogue.twilight_wonderland.mad_hatter.intimate.locked"),
                    (byte) 0, false);
            return;
        }
        if (player.isPassenger() || player.isSleeping() || BondScene.busy(player)) return;
        if (hatter.distanceToSqr(player) > INTIMATE_SCENE_RANGE_SQ || !hatter.hasLineOfSight(player)) {
            sendState(player, hatter, rec,
                    Component.translatable("dialogue.twilight_wonderland.mad_hatter.intimate.too_far"),
                    (byte) 0, false);
            return;
        }
        // Strictly player-initiated! Detach any active grapple before starting first-person scene.
        GrappleManager.forceDetach(player, true);
        hatter.beginTea(player);
        MadHatterNetwork.sendStartTeaScene(player, hatter, lowSen, MadHatterTeaTimeline.DURATION_TICKS);
    }

    static void returnCup(ServerPlayer player) {
        NpcBondRecord rec = NpcBondManager.get(player, WonderlandNpc.MAD_HATTER);
        boolean first = rec.claimRewardBit(NpcBondRecord.BIT_LV3_SCENE_SEEN);
        if (rec.claimRewardBit(NpcBondRecord.BIT_TEACUP_RETURNED)) {
            var cup = new ItemStack(WonderlandItems.HATTER_TEACUP.get());
            if (!player.getInventory().add(cup)) player.drop(cup, false);
        }
        long now = player.level().getGameTime();
        if (first || rec.canBlessing(now, TEA_COOLDOWN_TICKS)) {
            rec.recordBlessing(now);
            PlayerSen.add(player, 20);
            player.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 300, 1, true, false, true));
            player.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 3600, 0, true, false, true));
            player.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, 3600, 1, true, false, true));
        }
        NpcBondManager.save(player, WonderlandNpc.MAD_HATTER, rec);
    }

    private static Component pickGreeting(NpcBondRecord rec, boolean firstTime, boolean lowSen) {
        if (firstTime) {
            return Component.translatable("dialogue.twilight_wonderland.mad_hatter.greeting.first");
        }
        if (lowSen) {
            return Component.translatable("dialogue.twilight_wonderland.mad_hatter.greeting.low_sen");
        }
        int lv = rec.level();
        return Component.translatable("dialogue.twilight_wonderland.mad_hatter.greeting.lv" + lv);
    }

    private static Component pickChatLine(NpcBondRecord rec, int counter, boolean lowSen) {
        if (lowSen) {
            return Component.translatable("dialogue.twilight_wonderland.mad_hatter.chat.low_sen." + (counter % 3));
        }
        int lv = rec.level();
        if (lv >= 2 && counter % 2 == 0) {
            // Warm cup-turning signature line ("这边还热。") & high-bond tea banter
            return Component.translatable("dialogue.twilight_wonderland.mad_hatter.chat.warm." + ((counter / 2) % 3));
        }
        return Component.translatable("dialogue.twilight_wonderland.mad_hatter.chat.normal." + (counter % 4));
    }

    private static boolean isLowSen(ServerPlayer player) {
        return PlayerSen.get(player) <= WonderlandConfig.LOW_SEN_THRESHOLD.get();
    }

    private static void sendState(ServerPlayer player, MadHatterEntity hatter, NpcBondRecord rec,
                                  Component speech, byte mood, boolean mayOpen) {
        long now = player.level().getGameTime();
        int giftCdSec = (int) Math.ceil(rec.remainingGiftTicks(now, GIFT_COOLDOWN_TICKS) / 20.0D);
        int teaCdSec = (int) Math.ceil(rec.remainingBlessingTicks(now, TEA_COOLDOWN_TICKS) / 20.0D);
        int giftSlot = MadHatterGifts.findGiftSlot(player);
        String giftName = giftSlot >= 0 ? player.getInventory().getItem(giftSlot).getHoverName().getString() : "";

        MadHatterNetwork.sendOpenDialogue(player, new MadHatterNetwork.OpenDialoguePacket(
                hatter.getId(),
                rec.bond(),
                rec.level(),
                rec.hasRewardBit(NpcBondRecord.BIT_INTRO_GIFT),
                rec.hasRewardBit(NpcBondRecord.BIT_LV2_KEEPSAKE),
                isLowSen(player),
                giftCdSec,
                teaCdSec,
                giftSlot >= 0,
                giftName,
                speech,
                mood,
                mayOpen
        ));
    }

    private MadHatterDialogue() {}
}
