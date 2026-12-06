package dev.twilightwonderland.companion;

import com.google.common.collect.LinkedHashMultimap;
import com.google.common.collect.Multimap;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.item.WonderlandItems;
import net.minecraft.ChatFormatting;
import net.minecraft.advancements.Advancement;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.entity.living.LivingHealEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.AdvancementEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.SlotContext;
import top.theillusivec4.curios.api.SlotResult;
import top.theillusivec4.curios.api.type.inventory.IDynamicStackHandler;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Ring-of-Seven-Curses style binding & 6-stage Twilight Forest progression curse-to-blessing reversal
 * for "停在零时的白兔" (and its mutated form "去往未来的白兔").
 */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID)
public final class SevenCursesWatch {
    public static final String SLOT_CHARM = "charm";

    public enum Stage {
        NAGA("naga", List.of(tf("progress_naga"))),
        LICH("lich", List.of(tf("progress_lich"))),
        LABYRINTH("labyrinth", List.of(tf("progress_labyrinth"), tf("progress_hydra"))),
        UR_GHAST("ur_ghast", List.of(tf("progress_ur_ghast"), tf("progress_knights"))),
        GLACIER("glacier", List.of(tf("progress_glacier"), tf("progress_yeti"))),
        HIGHLANDS("highlands", List.of(tf("progress_troll"), tf("progress_merge")));

        private final String key;
        private final List<ResourceLocation> advancements;

        Stage(String key, List<ResourceLocation> advancements) {
            this.key = key;
            this.advancements = advancements;
        }

        public String key() {
            return key;
        }

        public int bit() {
            return 1 << ordinal();
        }

        public List<ResourceLocation> advancements() {
            return advancements;
        }

        public String curseTooltipKey() {
            return "tooltip.twilight_wonderland.watch_curse." + key;
        }

        public String blessingTooltipKey() {
            return "tooltip.twilight_wonderland.watch_blessing." + key;
        }
    }

    private static ResourceLocation tf(String path) {
        return new ResourceLocation("twilightforest", path);
    }

    public static boolean isEquipped(LivingEntity entity) {
        return CuriosApi.getCuriosInventory(entity)
                .map(inv -> inv.isEquipped(WonderlandItems.RABBIT_CHARM.get()))
                .orElse(false);
    }

    public static Optional<SlotResult> findEquipped(LivingEntity entity) {
        return CuriosApi.getCuriosInventory(entity)
                .resolve()
                .flatMap(inv -> inv.findFirstCurio(WonderlandItems.RABBIT_CHARM.get()));
    }

    /**
     * Welds a Rabbit Charm into the player's Curios 'charm' slot if they are not already wearing one.
     * If all charm slots are full of other items, safely returns slot 0's previous item to inventory/feet.
     */
    public static boolean tryForceEquip(ServerPlayer player, ItemStack sourceStack) {
        if (sourceStack.isEmpty() || !sourceStack.is(WonderlandItems.RABBIT_CHARM.get())) return false;
        if (isEquipped(player)) return false;

        return CuriosApi.getCuriosInventory(player).map(inv -> {
            if (inv.getCurios().isEmpty()) inv.reset();
            var handlerOpt = inv.getStacksHandler(SLOT_CHARM);
            if (handlerOpt.isEmpty()) return false;
            IDynamicStackHandler stacks = handlerOpt.get().getStacks();
            if (stacks.getSlots() <= 0) return false;

            int targetSlot = -1;
            for (int i = 0; i < stacks.getSlots(); i++) {
                if (stacks.getStackInSlot(i).isEmpty()) {
                    targetSlot = i;
                    break;
                }
            }

            ItemStack toEquip = sourceStack.copyWithCount(1);
            refreshProgressMask(player);
            CompanionVessel.syncCharmStack(toEquip, CompanionVessel.record(player));

            if (targetSlot >= 0) {
                stacks.setStackInSlot(targetSlot, toEquip);
            } else {
                ItemStack displaced = stacks.getStackInSlot(0).copy();
                stacks.setStackInSlot(0, toEquip);
                if (!displaced.isEmpty() && !player.getInventory().add(displaced)) {
                    ItemEntity drop = player.drop(displaced, false);
                    if (drop != null) {
                        drop.setTarget(player.getUUID());
                        drop.setNoPickUpDelay();
                    }
                }
            }

            sourceStack.shrink(1);
            player.playNotifySound(SoundEvents.CHAIN_PLACE, SoundSource.PLAYERS, 0.85F, 0.75F);
            player.playNotifySound(SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 0.7F, 0.65F);
            player.sendSystemMessage(Component.translatable("message.twilight_wonderland.watch_bound_forever")
                    .withStyle(ChatFormatting.DARK_PURPLE));
            return true;
        }).orElse(false);
    }

    public static int computeAdvancementMask(ServerPlayer player) {
        MinecraftServer server = player.server;
        int mask = 0;
        for (Stage stage : Stage.values()) {
            for (ResourceLocation id : stage.advancements()) {
                Advancement adv = server.getAdvancements().getAdvancement(id);
                if (adv != null && player.getAdvancements().getOrStartProgress(adv).isDone()) {
                    mask |= stage.bit();
                    break;
                }
            }
        }
        return mask;
    }

    /** Recomputes and persists the player's Twilight Forest progression reversal mask; returns newly unlocked bits. */
    public static int refreshProgressMask(ServerPlayer player) {
        CompanionRecord rec = CompanionVessel.record(player);
        int oldMask = rec.progressMask();
        int computed = oldMask | computeAdvancementMask(player);
        if (rec.setProgressMask(computed)) {
            CompanionVessel.saveRecord(player);
            return computed & ~oldMask;
        }
        return 0;
    }

    public static Multimap<Attribute, AttributeModifier> buildAttributeModifiers(
            SlotContext slotContext, UUID slotUuid, ItemStack stack) {
        Multimap<Attribute, AttributeModifier> map = LinkedHashMultimap.create();
        if (!SLOT_CHARM.equals(slotContext.identifier())) return map;

        int mask = getMaskFromStack(stack);

        // Stage I (Naga): Movement Speed -12% -> +12%
        boolean s1 = (mask & Stage.NAGA.bit()) != 0;
        map.put(Attributes.MOVEMENT_SPEED, new AttributeModifier(
                modifierId(slotUuid, "naga_speed", s1),
                "Zero-Hour Watch Speed",
                s1 ? 0.12D : -0.12D,
                AttributeModifier.Operation.MULTIPLY_TOTAL));

        // Stage II (Lich): Max Health -20% -> +25%
        boolean s2 = (mask & Stage.LICH.bit()) != 0;
        map.put(Attributes.MAX_HEALTH, new AttributeModifier(
                modifierId(slotUuid, "lich_health", s2),
                "Zero-Hour Watch Vitality",
                s2 ? 0.25D : -0.20D,
                AttributeModifier.Operation.MULTIPLY_TOTAL));

        // Stage III (Labyrinth / Hydra): Attack Damage & Attack Speed -15% -> +15%
        boolean s3 = (mask & Stage.LABYRINTH.bit()) != 0;
        map.put(Attributes.ATTACK_DAMAGE, new AttributeModifier(
                modifierId(slotUuid, "labyrinth_damage", s3),
                "Zero-Hour Watch Might",
                s3 ? 0.15D : -0.15D,
                AttributeModifier.Operation.MULTIPLY_TOTAL));
        map.put(Attributes.ATTACK_SPEED, new AttributeModifier(
                modifierId(slotUuid, "labyrinth_haste", s3),
                "Zero-Hour Watch Tempo",
                s3 ? 0.15D : -0.15D,
                AttributeModifier.Operation.MULTIPLY_TOTAL));

        // Stage VI (Highlands / Troll): Armor Toughness -2 -> Armor +4 & Toughness +2
        boolean s6 = (mask & Stage.HIGHLANDS.bit()) != 0;
        if (s6) {
            map.put(Attributes.ARMOR, new AttributeModifier(
                    modifierId(slotUuid, "highlands_armor", true),
                    "Zero-Hour Watch Aegis",
                    4.0D,
                    AttributeModifier.Operation.ADDITION));
        }
        map.put(Attributes.ARMOR_TOUGHNESS, new AttributeModifier(
                modifierId(slotUuid, "highlands_toughness", s6),
                "Zero-Hour Watch Resilience",
                s6 ? 2.0D : -2.0D,
                AttributeModifier.Operation.ADDITION));

        return map;
    }

    public static float adjustIncomingDamage(float baseDamage, int progressMask) {
        boolean reversed = (progressMask & Stage.UR_GHAST.bit()) != 0;
        return baseDamage * (reversed ? 0.80F : 1.25F);
    }

    public static float adjustHealing(float baseHeal, int progressMask) {
        boolean reversed = (progressMask & Stage.GLACIER.bit()) != 0;
        return baseHeal * (reversed ? 1.50F : 0.65F);
    }

    public static int getMaskFromStack(ItemStack stack) {
        CompoundTag mirror = stack.getTagElement(CompanionVessel.CHARM_MIRROR_TAG);
        return mirror == null ? 0 : (mirror.getInt("ProgMask") & 0x3F);
    }

    private static UUID modifierId(UUID slotUuid, String salt, boolean unlocked) {
        String key = slotUuid + ":" + TwilightWonderland.MOD_ID + ":" + salt + ":" + (unlocked ? "blessed" : "cursed");
        return UUID.nameUUIDFromBytes(key.getBytes(StandardCharsets.UTF_8));
    }

    @SubscribeEvent
    public static void onLivingHurt(LivingHurtEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !isEquipped(player)) return;
        int mask = CompanionVessel.record(player).progressMask();
        event.setAmount(adjustIncomingDamage(event.getAmount(), mask));
    }

    @SubscribeEvent
    public static void onLivingHeal(LivingHealEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !isEquipped(player)) return;
        int mask = CompanionVessel.record(player).progressMask();
        event.setAmount(adjustHealing(event.getAmount(), mask));
    }

    @SubscribeEvent
    public static void onAdvancementEarned(AdvancementEvent.AdvancementEarnEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || !isEquipped(player)) return;
        int newlyUnlocked = refreshProgressMask(player);
        if (newlyUnlocked != 0) {
            announceReversals(player, newlyUnlocked);
        }
    }

    public static void announceReversals(ServerPlayer player, int newlyUnlockedBits) {
        CompanionRecord rec = CompanionVessel.record(player);
        WonderlandCompanion active = CompanionVessel.active(player);
        int highestTier = -1;
        for (Stage stage : Stage.values()) {
            if ((newlyUnlockedBits & stage.bit()) != 0) {
                int reached = rec.addBond(6);
                if (reached > highestTier) highestTier = reached;

                player.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.8F, 1.55F);
                player.sendSystemMessage(Component.translatable(
                        "message.twilight_wonderland.watch_curse_reversed",
                        Component.translatable(stage.blessingTooltipKey()))
                        .withStyle(ChatFormatting.LIGHT_PURPLE));
                CompanionIntimacy.sendRabbitLine(player, Component.translatable(
                        "dialogue.twilight_wonderland.companion.reversal." + stage.key())
                        .withStyle(ChatFormatting.WHITE));
            }
        }
        CompanionVessel.saveRecord(player);
        if (highestTier > 0) {
            CompanionIntimacy.announceCovenantRankUp(player, active, highestTier);
        }
    }

    private SevenCursesWatch() {}
}
