package dev.twilightwonderland.decor;

import dev.twilightwonderland.bond.NpcBondManager;
import dev.twilightwonderland.bond.WonderlandNpc;
import dev.twilightwonderland.config.WonderlandConfig;
import dev.twilightwonderland.hatter.MadHatterEntity;
import dev.twilightwonderland.sen.PlayerSen;
import dev.twilightwonderland.town.Capfolk;
import dev.twilightwonderland.town.TownAddress;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.phys.AABB;

/** A host, a chair and a table suffice, even if the tower has been rebuilt. */
final class TeaParty {
    private static final int SAT_DOWN = 1 << 5;

    static void visit(ServerPlayer player, BlockPos chair, boolean late) {
        var level = player.serverLevel();
        var face = level.getBlockState(chair).getValue(HorizontalDirectionalBlock.FACING);
        var table = chair.relative(face);
        if (!level.hasChunkAt(table) || !level.getBlockState(table).is(WonderlandDecorContent.TEA_TABLE.get())) return;
        var hosts = level.getEntitiesOfClass(MadHatterEntity.class, new AABB(chair).inflate(10, 3, 10),
                h -> h.isAlive() && !h.inBondScene() && h.hasLineOfSight(player));
        if (hosts.isEmpty()) return;
        var town = NpcBondManager.get(player, WonderlandNpc.SIX_OCLOCK_TOWN);
        var host = hosts.get(0);
        var at = table.above();
        var tea = level.getBlockEntity(at) instanceof TeaSetting s && s.getBlockState().getBlock() instanceof TeaServiceBlock b
                && b.isCup() ? s : null;
        if (late) {
            if (PlayerSen.get(player) > WonderlandConfig.LOW_SEN_THRESHOLD.get() || tea == null
                    || !tea.getBlockState().is(WonderlandDecorContent.CHIPPED_CUP.get())) return;
            host.getLookControl().setLookAt(at.getX() + .5, at.getY() + .2, at.getZ() + .5);
            player.displayClientMessage(Component.translatable("tea.twilight_wonderland.returned"), true);
            return;
        }
        boolean first = town.claimRewardBit(SAT_DOWN);
        if (first) {
            town.markMet();
            town.addBond(2);
            NpcBondManager.save(player, WonderlandNpc.SIX_OCLOCK_TOWN, town);
            // The eighth place is bare in a new tower. Offer one real cup, never refill
            // an empty space on repeat visits or replace a visitor's own table setting.
            if (tea == null && level.isEmptyBlock(at) && player.mayBuild() && level.mayInteract(player, at)) {
                var cup = WonderlandDecorContent.TEACUP.get().defaultBlockState()
                        .setValue(HorizontalDirectionalBlock.FACING, face.getOpposite());
                if (cup.canSurvive(level, at) && level.setBlock(at, cup, Block.UPDATE_ALL)
                        && level.getBlockEntity(at) instanceof TeaSetting served) tea = served;
            }
        }
        if (tea != null && tea.servings() == 0) {
            tea.fill(1);
            level.playSound(null, at, SoundEvents.BOTTLE_FILL, SoundSource.BLOCKS, .48F, 1.2F);
        }
        host.triggerAnimState(MadHatterEntity.ANIM_OFFER_TEA, 36, player);
        player.displayClientMessage(Component.translatable(first ? "tea.twilight_wonderland.first" :
                "tea.twilight_wonderland.again"), true);
    }

    /** Work only on tea furniture. Never restore a missing block or replace a player's potted plants. */
    static void arrive(Capfolk guest, BlockPos seat) {
        var job = guest.address();
        if (job != TownAddress.BAKER && job != TownAddress.TAILOR && job != TownAddress.FLORIST) return;
        var level = guest.level();
        for (var p : BlockPos.withinManhattan(seat, 5, 0, 6)) {
            if (!level.hasChunkAt(p)) continue;
            var state = level.getBlockState(p);
            if (!state.is(WonderlandDecorContent.TEA_CHAIR.get()) || !state.getValue(TeaChairBlock.GUEST)) continue;
            var table = p.relative(state.getValue(HorizontalDirectionalBlock.FACING));
            if (!level.hasChunkAt(table) || !level.getBlockState(table).is(WonderlandDecorContent.TEA_TABLE.get())) continue;
            if (job == TownAddress.TAILOR) {
                if (!state.getValue(TeaChairBlock.CUSHION)) level.setBlockAndUpdate(p.immutable(), state.setValue(TeaChairBlock.CUSHION, true));
            } else if (job == TownAddress.FLORIST && level.getBlockEntity(p) instanceof TeaSetting chair) {
                chair.fill(1 + (chair.servings() % 3));
            } else if (job == TownAddress.BAKER) {
                for (var tray : BlockPos.withinManhattan(table.above(), 2, 0, 3)) {
                    if (level.hasChunkAt(tray) && level.getBlockState(tray).is(WonderlandDecorContent.CAKE_STAND.get())
                            && level.getBlockEntity(tray) instanceof TeaSetting stand && stand.tier(0).isEmpty()) {
                        stand.offer(new ItemStack(Items.COOKIE));
                        break;
                    }
                }
            }
            break;
        }
    }

    private TeaParty() {}
}
