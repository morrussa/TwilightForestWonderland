package dev.twilightwonderland.companion;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.item.SedativeItem;
import dev.twilightwonderland.item.WonderlandItems;
import dev.twilightwonderland.messenger.MessengerEncounters;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.item.TridentItem;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.LivingEntityUseItemEvent;
import net.minecraftforge.event.entity.living.LivingEquipmentChangeEvent;
import net.minecraftforge.event.entity.player.PlayerContainerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import top.theillusivec4.curios.api.event.CurioUnequipEvent;
import top.theillusivec4.curios.api.type.ICuriosMenu;

import javax.annotation.Nullable;
import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/** Server-side observations only: no extra contract effects, item costs, or changes to combat. */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID)
public final class RabbitMemoryEvents {
    private static final String CHARCOAL = "TWCharcoalUsed";
    private static final Map<Projectile, CompoundTag> SHOTS = new WeakHashMap<>();
    private static final Set<ServerPlayer> MID_SENTENCE = Collections.newSetFromMap(new WeakHashMap<>());

    private static RabbitMemory memory(ServerPlayer player) {
        return RabbitMemory.of(player.getPersistentData());
    }

    public static void accepted(ServerPlayer player) {
        memory(player).meet(null);
    }

    public static void slain(ServerPlayer player, DamageSource damage) {
        Entity direct = damage.getDirectEntity();
        CompoundTag weapon;
        if (direct == null || direct == player) {
            weapon = describe(player.getMainHandItem());
        } else if (direct instanceof Projectile shot && SHOTS.containsKey(shot)) {
            weapon = SHOTS.get(shot);
        } else {
            // An unknown indirect attack is not the sword the player switched to after firing.
            weapon = new CompoundTag();
            weapon.putString("Id", String.valueOf(ForgeRegistries.ENTITY_TYPES.getKey(direct.getType())));
            weapon.putString("Translation", direct.getType().getDescriptionId());
        }
        memory(player).meet(weapon);
    }

    private static CompoundTag describe(ItemStack stack) {
        // Hover name lookup can sanitize malformed display NBT. Only inspect a private copy.
        stack = stack.copy();
        CompoundTag tag = new CompoundTag();
        tag.putString("Id", String.valueOf(ForgeRegistries.ITEMS.getKey(stack.getItem())));
        tag.putString("Translation", stack.isEmpty() ? RabbitMemory.PREFIX + "hands" : stack.getDescriptionId());
        if (stack.hasCustomHoverName()) tag.putString("Name", stack.getHoverName().getString(64));
        return tag;
    }

    @SubscribeEvent
    public static void launched(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() || event.loadedFromDisk()
                || !(event.getEntity() instanceof Projectile shot)
                || !(shot instanceof AbstractArrow || shot instanceof FireworkRocketEntity)
                || !(shot.getOwner() instanceof ServerPlayer player) || player instanceof FakePlayer
                || MessengerEncounters.delivered(player)) return;
        boolean trident = shot instanceof ThrownTrident;
        boolean crossbow = shot instanceof FireworkRocketEntity
                || shot instanceof AbstractArrow arrow && arrow.shotFromCrossbow();
        ItemStack weapon = player.getUseItem();
        if (!matches(weapon, trident, crossbow)) weapon = player.getMainHandItem();
        if (!matches(weapon, trident, crossbow)) weapon = player.getOffhandItem();
        if (matches(weapon, trident, crossbow)) SHOTS.put(shot, describe(weapon));
        else if (trident) SHOTS.put(shot, describe(new ItemStack(Items.TRIDENT)));
    }

    private static boolean matches(ItemStack stack, boolean trident, boolean crossbow) {
        if (trident) return stack.getItem() instanceof TridentItem;
        return stack.getItem() instanceof ProjectileWeaponItem && (stack.getItem() instanceof CrossbowItem) == crossbow;
    }

    private static CompoundTag fingerprint(ItemStack armor) {
        return RabbitMemory.fingerprint(String.valueOf(ForgeRegistries.ITEMS.getKey(armor.getItem())), armor.getTag());
    }

    @SubscribeEvent
    public static void armor(LivingEquipmentChangeEvent event) {
        if (!event.getSlot().isArmor() || event.getEntity().level().isClientSide()) return;
        if (event.getEntity() instanceof ServerPlayer player && !(player instanceof FakePlayer)) {
            // Include same-type swaps. Forge's outgoing snapshot has the last observed wear value.
            ItemStack worn = event.getFrom();
            if (worn.isEmpty() || worn.getMaxStackSize() != 1) return;
            memory(player).wore(fingerprint(worn));
        } else if (event.getEntity() instanceof WonderlandCompanion rabbit) {
            ItemStack armor = event.getTo();
            if (armor.isEmpty() || armor.getMaxStackSize() != 1) return;
            ServerPlayer owner = rabbit.resolveOwner();
            if (owner == null || owner instanceof FakePlayer || rabbit != CompanionVessel.active(owner)) return;
            RabbitMemory memory = memory(owner);
            CompoundTag signature = fingerprint(armor);
            if (memory.recognizes(signature)) memory.handDown(signature, describe(armor));
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void attemptedRemoval(CurioUnequipEvent event) {
        // Curios also probes extraction during automation. Only count a player's open equipment menu.
        if (event.getEntity() instanceof ServerPlayer player && !(player instanceof FakePlayer)
                && !player.isCreative() && !player.isSpectator() && player.isAlive()
                && player.containerMenu instanceof ICuriosMenu && !event.getSlotContext().cosmetic()
                && event.getStack().is(WonderlandItems.RABBIT_CHARM.get())) {
            memory(player).refused(player.serverLevel().getGameTime());
        }
    }

    @SubscribeEvent
    public static void opened(PlayerContainerEvent.Open event) {
        if (!(event.getContainer() instanceof ICuriosMenu) || !(event.getEntity() instanceof ServerPlayer player)
                || player instanceof FakePlayer || player.isCreative() || !SevenCursesWatch.isEquipped(player)
                || muted(player, CompanionVessel.record(player))) return;
        RabbitMemory memory = memory(player);
        if (memory.coverReady()) whisper(player, memory, "cover");
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void using(LivingEntityUseItemEvent.Tick event) {
        // Let the player settle into the 36/40-tick use animation before the single roll.
        if (event.getDuration() != 28 || !(event.getItem().getItem() instanceof SedativeItem)
                || !(event.getEntity() instanceof ServerPlayer player) || player instanceof FakePlayer
                || !SevenCursesWatch.isEquipped(player)
                || muted(player, CompanionVessel.record(player)) || !memory(player).canInterrupt()
                || player.getRandom().nextInt(3) != 0) return;
        if (CompanionNetwork.sendRabbitWhisper(player, CompanionNetwork.DialogueSpeaker.WHITE_RABBIT,
                Component.translatable(RabbitMemory.PREFIX + "begin").withStyle(ChatFormatting.ITALIC))) {
            memory(player).beganSentence();
            MID_SENTENCE.add(player);
        }
    }

    @SubscribeEvent
    public static void stopped(LivingEntityUseItemEvent.Stop event) {
        if (event.getEntity() instanceof ServerPlayer player) MID_SENTENCE.remove(player);
    }

    @SubscribeEvent
    public static void finished(LivingEntityUseItemEvent.Finish event) {
        if (event.getEntity() instanceof ServerPlayer player && !(player instanceof FakePlayer)
                && event.getItem().getItem() instanceof SedativeItem) {
            memory(player).dose(MID_SENTENCE.remove(player));
        }
    }

    private static boolean muted(ServerPlayer player, CompanionRecord rec) {
        return !player.isAlive() || player.isSleeping() || player.isSpectator()
                || RabbitMemory.silentDimension(player.level().dimension().location())
                || rec.sedated() || rec.pastWatchSilencing() || rec.embodiedAsRabbit() || rec.rewinding();
    }

    @Nullable
    static CompanionDialogue.Reply conversation(ServerPlayer player, CompanionRecord rec, boolean greeting) {
        if (muted(player, rec) || player instanceof FakePlayer || player.connection == null
                || !player.connection.connection.isConnected()) return null;
        RabbitMemory memory = memory(player);
        Component line;
        if (greeting) {
            if (!rec.manifested()) return null;
            memory.returned();
            if (!"reunion".equals(memory.pending())) return null;
            line = memory.line("reunion");
            memory.delivered("reunion");
        } else {
            String key = memory.conversation(rec.covenantLevel());
            if (key == null) return null;
            memory.talked(key);
            line = Component.translatable(RabbitMemory.PREFIX + key);
        }
        boolean low = CompanionDialogue.isLowSen(player);
        return new CompanionDialogue.Reply(line.copy().withStyle(low ? ChatFormatting.DARK_PURPLE : ChatFormatting.WHITE),
                low ? CompanionDialogue.Mood.UNCANNY : memory.meeting().equals("gift")
                        ? CompanionDialogue.Mood.BLUSH : CompanionDialogue.Mood.FLUSTERED);
    }

    private static void whisper(ServerPlayer player, RabbitMemory memory, String cue) {
        ChatFormatting tone = CompanionDialogue.isLowSen(player) ? ChatFormatting.DARK_PURPLE
                : memory.meeting().equals("gift") ? ChatFormatting.LIGHT_PURPLE : ChatFormatting.GRAY;
        if (CompanionNetwork.sendRabbitWhisper(player, CompanionNetwork.DialogueSpeaker.WHITE_RABBIT,
                memory.line(cue).copy().withStyle(tone, ChatFormatting.ITALIC))) memory.delivered(cue);
    }

    private static boolean fighting(ServerPlayer player) {
        int lastHit = Math.max(player.getLastHurtMobTimestamp(), player.getLastHurtByMobTimestamp());
        if (player.hurtTime > 0 || lastHit > 0 && player.tickCount - lastHit < 20) return true;
        WonderlandCompanion rabbit = CompanionVessel.active(player);
        if (rabbit != null && rabbit.getTarget() != null && rabbit.getTarget().isAlive()) return true;
        return !player.level().getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(32),
                mob -> mob.isAlive() && mob.getTarget() == player).isEmpty();
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void tick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player)
                || player instanceof FakePlayer || player.tickCount % RabbitMemory.STEP != 0) return;
        CompanionRecord rec = CompanionVessel.record(player);
        boolean used = player.getPersistentData().getBoolean(CHARCOAL);
        if (!(player.getUseItem().getItem() instanceof SedativeItem)) MID_SENTENCE.remove(player);
        boolean present = rec.manifested() || SevenCursesWatch.isEquipped(player);
        if (!present && !used && !rec.rewinding()) return;
        RabbitMemory memory = memory(player);
        memory.observeCharcoal(used);
        memory.observeRewind(rec.rewinding(), rec.phaseInvulnerable());
        if (!present || !player.isAlive() || player.isSpectator()) {
            memory.listen(false);
            return;
        }
        boolean available = !rec.rewinding() && !rec.embodiedAsRabbit();
        memory.advance(available && !rec.manifested(),
                rec.manifested() && CompanionVessel.active(player) != null, rec.sedated());
        if (memory.pending() == null) return;
        boolean quiet = !muted(player, rec) && player.containerMenu == player.inventoryMenu
                && !MID_SENTENCE.contains(player) && !fighting(player);
        String cue = memory.listen(quiet);
        if (cue != null) whisper(player, memory, cue);
    }

    private RabbitMemoryEvents() {}
}
