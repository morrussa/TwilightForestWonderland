package dev.twilightwonderland.charcoal;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;

/** Keep vanilla player_attack tags, attribution, position and defenses. Mark only this hit,
 * even if it is deferred, not every attack made while holding the charcoal. */
public final class CharcoalDamage extends DamageSource {
    CharcoalDamage(ServerPlayer player) {
        super(player.damageSources().playerAttack(player).typeHolder(), player);
    }
}
