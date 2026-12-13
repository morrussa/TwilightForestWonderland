package dev.twilightwonderland.combat.naga;

import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerPlayer;
import twilightforest.entity.ai.goal.NagaMovementPattern;
import twilightforest.entity.boss.NagaSegment;

import java.util.List;

/** Internal bridge to upstream Naga's private fields, used exclusively by {@link WonderlandNaga}. */
public interface NagaInternalAccess {
    NagaSegment[] twilightWonderland$bodySegments();
    void twilightWonderland$setCurrentSegmentCount(int count);
    void twilightWonderland$setMovementAI(NagaMovementPattern movementAI);
    void twilightWonderland$setDamageDuringCurrentStun(int damage);
    int twilightWonderland$ticksSinceDamaged();
    void twilightWonderland$setTicksSinceDamaged(int ticks);
    ServerBossEvent twilightWonderland$bossInfo();
    List<ServerPlayer> twilightWonderland$hurtBy();
}
