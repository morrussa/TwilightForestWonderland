package dev.twilightwonderland.morrow;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.companion.*;
import dev.twilightwonderland.hallucination.HallucinationSystem;
import dev.twilightwonderland.item.WonderlandItems;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LecternBlock;
import net.minecraft.world.level.block.entity.LecternBlockEntity;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import top.theillusivec4.curios.api.CuriosApi;

import java.util.Map;
import java.util.WeakHashMap;

@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID)
public final class Handover {
    static final BlockPos DESK = new BlockPos(0, 160, 128);
    private static final Map<ServerPlayer, Long> CONFIRM = new WeakHashMap<>();
    private static final String FORMER = "twilight_wonderland:former_keeper";

    static void place(net.minecraft.world.level.WorldGenLevel level) {
        var state = level.getBlockState(DESK);
        if (!state.is(Blocks.LECTERN)) return;
        level.setBlock(DESK, state.setValue(LecternBlock.HAS_BOOK, true), 2);
        if (level.getBlockEntity(DESK) instanceof LecternBlockEntity lectern) {
            var ledger = new ItemStack(Items.WRITTEN_BOOK);
            var tag = ledger.getOrCreateTag();
            tag.putString("author", "00:01");
            tag.putString("title", "00:00 → 00:01");
            tag.putBoolean("resolved", true);
            ListTag pages = new ListTag();
            for (String key : new String[]{"ledger", "terms"})
                pages.add(StringTag.valueOf(Component.Serializer.toJson(text(key))));
            tag.put("pages", pages);
            lectern.setBook(ledger);
        }
    }

    private static Component text(String key) { return Component.translatable("handover.twilight_wonderland." + key); }

    private static boolean containsItems(Tag tag) {
        if (tag instanceof CompoundTag compound) {
            if (compound.contains("id", Tag.TAG_STRING) && compound.getInt("Count") > 0) return true;
            for (String key : compound.getAllKeys()) if (containsItems(compound.get(key))) return true;
        }
        if (tag instanceof ListTag list) for (Tag entry : list) if (containsItems(entry)) return true;
        return false;
    }

    @SubscribeEvent
    public static void desk(PlayerInteractEvent.RightClickBlock event) {
        if (!Morrow.in(event.getLevel()) || !event.getPos().equals(DESK)
                || !event.getLevel().getBlockState(DESK).is(Blocks.LECTERN)
                || event.getHand() != InteractionHand.MAIN_HAND || !event.getItemStack().isEmpty()) return;
        if (event.getEntity().isShiftKeyDown()) {
            event.setCancellationResult(InteractionResult.sidedSuccess(event.getLevel().isClientSide));
            event.setCanceled(true);
        }
        if (!(event.getEntity() instanceof ServerPlayer p) || p instanceof FakePlayer || p.isSpectator()
                || !p.isAlive() || !DESK.closerToCenterThan(p.position(), 6) || RuleFortyTwo.signedOff(p)) return;
        if (!SevenCursesWatch.isWatchActive(p) || CompanionVessel.isEmbodiedAsRabbit(p)
                || SevenCursesWatch.isPhaseInvulnerable(p)) {
            p.sendSystemMessage(text("wait"));
            return;
        }
        long now = p.level().getGameTime();
        if (!p.isShiftKeyDown() || !CONFIRM.containsKey(p) || now - CONFIRM.get(p) > 400) {
            CONFIRM.put(p, now);
            p.sendSystemMessage(text("confirm"));
            return;
        }
        if (now - CONFIRM.get(p) < 20) return;
        CONFIRM.remove(p);
        if (!sign(p)) p.sendSystemMessage(text("busy"));
    }

    static boolean sign(ServerPlayer p) {
        if (!Morrow.in(p.level()) || RuleFortyTwo.signedOff(p) || !SevenCursesWatch.isWatchActive(p)
                || CompanionVessel.isEmbodiedAsRabbit(p) || !DESK.closerToCenterThan(p.position(), 6)) return false;
        CompanionVessel.writeSnapshot(p);
        var record = CompanionVessel.record(p);
        if (!record.satchel().isEmpty() || !record.equipment().isEmpty() || containsItems(record.curiosInventory())) return false;
        var inv = CuriosApi.getCuriosInventory(p).resolve().orElse(null);
        if (inv == null) return false;
        var watches = inv.findCurios(WonderlandItems.RABBIT_CHARM.get());
        if (watches.size() != 1) return false;
        var slot = watches.get(0).slotContext();
        var handler = inv.getStacksHandler(slot.identifier()).orElse(null);
        if (handler == null || slot.cosmetic()) return false;
        var stacks = handler.getStacks();
        var old = stacks.getStackInSlot(slot.index());
        if (!old.is(WonderlandItems.RABBIT_CHARM.get())) return false;
        var npc = CompanionEntities.ALICE_COMPANION.get().create(p.serverLevel());
        if (npc == null) return false;
        npc.moveTo(0.5, 160, 126.5, 0, 0);
        npc.setNoAi(true);
        npc.setInvulnerable(true);
        npc.setPersistenceRequired();
        npc.getPersistentData().putUUID(FORMER, p.getUUID());
        if (!p.level().noCollision(npc, npc.getBoundingBox()) || !p.serverLevel().addFreshEntity(npc)) return false;
        stacks.setStackInSlot(slot.index(), ItemStack.EMPTY);
        if (SevenCursesWatch.isEquipped(p)) {
            npc.discard();
            return false;
        }
        RuleFortyTwo.signOff(p);
        CompanionVessel.recall(p, true);
        SevenCursesWatch.restoreFromOneHpMode(p, record, true);
        CompanionVessel.commitChanges(p);
        HallucinationSystem.sync(p, true);
        p.sendSystemMessage(text("done"));
        return true;
    }

    public static boolean resident(WonderlandCompanion rabbit) {
        return rabbit.getPersistentData().hasUUID(FORMER);
    }

    @SubscribeEvent
    public static void visit(PlayerInteractEvent.EntityInteract event) {
        if (!(event.getTarget() instanceof WonderlandCompanion rabbit) || !resident(rabbit)
                || !(event.getEntity() instanceof ServerPlayer p)) return;
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.CONSUME);
        p.sendSystemMessage(text(rabbit.getPersistentData().getUUID(FORMER).equals(p.getUUID()) ? "visit" : "guest"));
    }
}
