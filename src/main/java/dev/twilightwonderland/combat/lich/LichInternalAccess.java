package dev.twilightwonderland.combat.lich;

import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;

/** Private-field bridge on {@link twilightforest.entity.boss.Lich} used only by {@link WonderlandLich}. */
public interface LichInternalAccess {
    ServerBossEvent twilightWonderland$lichBossInfo();

    List<ServerPlayer> twilightWonderland$lichHurtBy();
}
