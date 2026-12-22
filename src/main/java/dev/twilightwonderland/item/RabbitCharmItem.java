package dev.twilightwonderland.item;

import com.google.common.collect.Multimap;
import dev.twilightwonderland.companion.CompanionRecord;
import dev.twilightwonderland.companion.CompanionSync;
import dev.twilightwonderland.companion.CompanionTasks;
import dev.twilightwonderland.companion.CompanionVessel;
import dev.twilightwonderland.companion.SevenCursesWatch;
import dev.twilightwonderland.narrative.WonderlandArchiveBooks;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.util.FakePlayer;
import top.theillusivec4.curios.api.SlotContext;
import top.theillusivec4.curios.api.type.capability.ICurio;
import top.theillusivec4.curios.api.type.capability.ICurioItem;

import javax.annotation.Nullable;
import java.util.List;
import java.util.UUID;

/**
 * Cursed Soul-Vessel pocket watch ("停在零时的白兔" ⇄ "去往未来的白兔").
 * Welds itself into the Curios 'charm' slot in survival mode like Ring of the Seven Curses,
 * reverses its 6 curses as Twilight Forest milestones are conquered, and mutates into an
 * eldritch horror for 10 minutes whenever the manifested rabbit companion suffers fatal damage.
 */
public final class RabbitCharmItem extends Item implements ICurioItem {
    private static final java.util.Map<UUID, Long> LAST_UNEQUIP_REFUSAL = new java.util.WeakHashMap<>();
    private static final long UNEQUIP_REFUSAL_COOLDOWN_TICKS = 100L;

    public RabbitCharmItem() {
        super(new Properties().stacksTo(1).rarity(Rarity.RARE).fireResistant());
    }

    public static boolean isFutureState(ItemStack stack) {
        CompoundTag mirror = stack.getTagElement(CompanionVessel.CHARM_MIRROR_TAG);
        return mirror != null && mirror.getInt("RewindTicks") > 0;
    }

    public static boolean isSilent(ItemStack stack) {
        CompoundTag mirror = stack.getTagElement(CompanionVessel.CHARM_MIRROR_TAG);
        return mirror != null && mirror.getBoolean("WhiteRabbitSlain");
    }

    @Override
    public Component getName(ItemStack stack) {
        if (isSilent(stack)) {
            return Component.translatable("item.twilight_wonderland.rabbit_charm_silent")
                    .withStyle(ChatFormatting.DARK_GRAY);
        }
        if (isFutureState(stack)) {
            return Component.translatable("item.twilight_wonderland.rabbit_charm_future")
                    .withStyle(ChatFormatting.DARK_RED);
        }
        return super.getName(stack);
    }

    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity entity, int slotId, boolean isSelected) {
        if (level.isClientSide) return;
        if (entity instanceof ServerPlayer player
                && !(player instanceof FakePlayer)
                && !player.isCreative()
                && !player.isSpectator()
                && player.isAlive()) {
            SevenCursesWatch.tryForceEquip(player, stack);
        }
    }

    @Override
    public void curioTick(SlotContext slotContext, ItemStack stack) {
        if (slotContext.entity().level().isClientSide) return;
        if (slotContext.entity() instanceof ServerPlayer player && player.tickCount % 40 == 0) {
            int newlyUnlocked = SevenCursesWatch.refreshProgressMask(player);
            if (newlyUnlocked != 0) {
                SevenCursesWatch.announceReversals(player, newlyUnlocked);
            }
        }
    }

    @Override
    public boolean canEquip(SlotContext slotContext, ItemStack stack) {
        return !(slotContext.entity() instanceof ServerPlayer p)
                || !CompanionVessel.record(p).whiteRabbitSlain()
                && (p.isCreative() || !dev.twilightwonderland.companion.RuleFortyTwo.signedOff(p));
    }

    @Override
    public boolean canEquipFromUse(SlotContext slotContext, ItemStack stack) {
        return canEquip(slotContext, stack) && SevenCursesWatch.SLOT_CHARM.equals(slotContext.identifier());
    }

    @Override
    public boolean canUnequip(SlotContext slotContext, ItemStack stack) {
        if (slotContext.entity() instanceof ServerPlayer p ? CompanionVessel.record(p).whiteRabbitSlain() : isSilent(stack)) {
            return true;
        }
        if (slotContext.entity() instanceof Player player && player.isCreative()) {
            return true;
        }
        if (slotContext.entity() instanceof ServerPlayer serverPlayer
                && !(serverPlayer instanceof FakePlayer)
                && serverPlayer.isAlive()
                && !serverPlayer.isSpectator()) {
            long now = serverPlayer.serverLevel().getGameTime();
            long last = LAST_UNEQUIP_REFUSAL.getOrDefault(serverPlayer.getUUID(), -9999L);
            if (now - last >= UNEQUIP_REFUSAL_COOLDOWN_TICKS) {
                LAST_UNEQUIP_REFUSAL.put(serverPlayer.getUUID(), now);
                triggerParasiticRefusal(serverPlayer);
            }
        }
        return false;
    }

    private static void triggerParasiticRefusal(ServerPlayer player) {
        int sen = dev.twilightwonderland.sen.PlayerSen.get(player);
        if (sen > 10) {
            dev.twilightwonderland.sen.PlayerSen.set(player, sen - 1);
        }
        if (dev.twilightwonderland.sound.WonderlandSounds.FLESH_TUG.isPresent()) {
            player.playNotifySound(dev.twilightwonderland.sound.WonderlandSounds.FLESH_TUG.get(),
                    net.minecraft.sounds.SoundSource.PLAYERS, 0.72F, 0.88F);
        }
        if (dev.twilightwonderland.sound.WonderlandSounds.CHEST_CLOCK_PULSE.isPresent()) {
            player.playNotifySound(dev.twilightwonderland.sound.WonderlandSounds.CHEST_CLOCK_PULSE.get(),
                    net.minecraft.sounds.SoundSource.PLAYERS, 0.78F, 0.92F);
        }
        boolean lowSen = sen <= dev.twilightwonderland.config.WonderlandConfig.LOW_SEN_THRESHOLD.get();
        if (lowSen && dev.twilightwonderland.sound.WonderlandSounds.RABBIT_GIGGLE_EERIE.isPresent()) {
            player.playNotifySound(dev.twilightwonderland.sound.WonderlandSounds.RABBIT_GIGGLE_EERIE.get(),
                    net.minecraft.sounds.SoundSource.NEUTRAL, 0.44F, 0.96F);
        } else if (dev.twilightwonderland.sound.WonderlandSounds.RABBIT_BREATH.isPresent()) {
            player.playNotifySound(dev.twilightwonderland.sound.WonderlandSounds.RABBIT_BREATH.get(),
                    net.minecraft.sounds.SoundSource.NEUTRAL, 0.45F, 0.94F);
        }
        int line = player.getRandom().nextInt(3);
        player.displayClientMessage(Component.translatable("message.twilight_wonderland.watch_unequip_refuse." + line)
                .withStyle(ChatFormatting.DARK_RED, ChatFormatting.ITALIC), true);
    }

    @Override
    public ICurio.DropRule getDropRule(SlotContext slotContext, DamageSource source,
                                       int lootingLevel, boolean recentlyHit, ItemStack stack) {
        return isSilent(stack) ? ICurio.DropRule.DEFAULT : ICurio.DropRule.ALWAYS_KEEP;
    }

    @Override
    public Multimap<Attribute, AttributeModifier> getAttributeModifiers(
            SlotContext slotContext, UUID uuid, ItemStack stack) {
        return SevenCursesWatch.buildAttributeModifiers(slotContext, uuid, stack);
    }

    @Override
    public List<Component> getAttributesTooltip(List<Component> tooltips, ItemStack stack) {
        // Hide raw noisy UUID modifier numbers; we render clean localized curse/blessing lines in appendHoverText
        return List.of();
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Player player = context.getPlayer();
        if (player == null) return InteractionResult.PASS;
        if (context.getLevel().isClientSide) return InteractionResult.SUCCESS;
        if (player instanceof ServerPlayer serverPlayer) {
            if (CompanionVessel.record(serverPlayer).whiteRabbitSlain()) return InteractionResult.FAIL;
            ItemStack held = context.getItemInHand();
            if (!player.isCreative() && SevenCursesWatch.tryForceEquip(serverPlayer, held)) {
                return InteractionResult.CONSUME;
            }
            BlockPos targetPos = context.getClickedPos().relative(context.getClickedFace());
            CompanionVessel.toggleWithCharm(serverPlayer, held, Vec3.atBottomCenterOf(targetPos));
        }
        return InteractionResult.CONSUME;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide) return InteractionResultHolder.success(stack);
        if (player instanceof ServerPlayer serverPlayer) {
            if (CompanionVessel.record(serverPlayer).whiteRabbitSlain()) return InteractionResultHolder.fail(stack);
            if (!player.isCreative() && SevenCursesWatch.tryForceEquip(serverPlayer, stack)) {
                return InteractionResultHolder.consume(stack);
            }
            if (player.isShiftKeyDown() && CompanionVessel.active(serverPlayer) == null) {
                CompanionVessel.cycleTask(serverPlayer, stack);
            } else {
                CompanionVessel.toggleWithCharm(serverPlayer, stack, null);
            }
        }
        return InteractionResultHolder.consume(stack);
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        if (isFutureState(stack)) return false;
        CompoundTag mirror = stack.getTagElement(CompanionVessel.CHARM_MIRROR_TAG);
        return mirror != null && mirror.getBoolean("Manifested");
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> lines, TooltipFlag flags) {
        if (isSilent(stack)) {
            lines.add(Component.translatable("message.twilight_wonderland.white_rabbit_slain")
                    .withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC));
            return;
        }
        CompoundTag mirror = stack.getTagElement(CompanionVessel.CHARM_MIRROR_TAG);
        boolean future = isFutureState(stack);

        if (future) {
            int ticks = mirror.getInt("RewindTicks");
            int totalSec = Math.max(1, (ticks + 19) / 20);
            String clock = "%02d:%02d".formatted(totalSec / 60, totalSec % 60);
            for (String line : Component.translatable("tooltip.twilight_wonderland.rabbit_charm_future.lore").getString().split("\n")) {
                lines.add(Component.literal(line).withStyle(ChatFormatting.DARK_RED));
            }
            lines.add(Component.translatable("tooltip.twilight_wonderland.rabbit_charm.rewinding", clock)
                    .withStyle(ChatFormatting.RED));
            int sedTicks = mirror.getInt("SedationTicks");
            if (sedTicks > 0) {
                int sedSec = Math.max(1, (sedTicks + 19) / 20);
                lines.add(Component.translatable("tooltip.twilight_wonderland.rabbit_charm_future.sedated",
                        "%02d:%02d".formatted(sedSec / 60, sedSec % 60))
                        .withStyle(ChatFormatting.GRAY));
            }
            lines.add(Component.translatable("tooltip.twilight_wonderland.watch_suspended")
                    .withStyle(ChatFormatting.DARK_RED, ChatFormatting.ITALIC));
        } else {
            lines.add(Component.translatable("tooltip.twilight_wonderland.lucid").withStyle(ChatFormatting.AQUA));
            lines.add(Component.translatable("relic.twilight_wonderland.offer").withStyle(ChatFormatting.GRAY));
            lines.add(Component.translatable("tooltip.twilight_wonderland.rabbit_charm")
                    .withStyle(ChatFormatting.GRAY));
            if (mirror != null) {
                ResourceLocation taskId = ResourceLocation.tryParse(mirror.getString("Task"));
                String taskKey = CompanionTasks.byId(taskId).translationKey();
                int hp = Math.max(1, Math.round(mirror.getFloat("Health")));
                int slots = mirror.getInt("UsedSlots");
                int bond = mirror.getInt("Bond");
                int tier = CompanionRecord.covenantLevelForBond(bond);
                int archives = WonderlandArchiveBooks.countCollected(mirror.getInt("ArchiveMask"));
                lines.add(Component.translatable("tooltip.twilight_wonderland.rabbit_charm.state",
                        Component.translatable(taskKey),
                        hp, (int) CompanionRecord.MAX_HEALTH,
                        slots, CompanionRecord.SATCHEL_SLOTS).withStyle(ChatFormatting.LIGHT_PURPLE));
                lines.add(Component.translatable("tooltip.twilight_wonderland.rabbit_charm.calibration",
                        Component.translatable(CompanionSync.calibrationTitleKey(tier)),
                        bond, CompanionRecord.MAX_BOND,
                        archives, WonderlandArchiveBooks.Folio.values().length)
                        .withStyle(tier >= 3 ? ChatFormatting.LIGHT_PURPLE : ChatFormatting.GRAY));
            }

            lines.add(Component.translatable("tooltip.twilight_wonderland.watch_bound")
                    .withStyle(ChatFormatting.DARK_PURPLE));
            lines.add(Component.translatable("tooltip.twilight_wonderland.watch_shift")
                    .withStyle(ChatFormatting.DARK_GRAY));
            return;
        }

        lines.add(Component.translatable("tooltip.twilight_wonderland.watch_bound")
                .withStyle(ChatFormatting.DARK_PURPLE));
    }
}
