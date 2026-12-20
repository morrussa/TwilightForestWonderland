package dev.twilightwonderland.mixin;

import dev.twilightwonderland.item.AliceArmorEffects;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(Player.class)
public abstract class PlayerAliceBarrierMixin {
    // Count even completely absorbed hits. Comparing totals on tick would miss damage with other sources of absorption.
    @ModifyArg(method = "actuallyHurt", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/player/Player;setAbsorptionAmount(F)V"))
    private float twilightWonderland$trackAliceBarrier(float remaining) {
        if ((Object) this instanceof ServerPlayer player) {
            dev.twilightwonderland.charcoal.PainterCharcoalItem.absorbed(player, remaining);
            dev.twilightwonderland.companion.RuleFortyTwo.spent(player, remaining);
            if (!dev.twilightwonderland.companion.RuleFortyTwo.absent(player))
                AliceArmorEffects.onAbsorptionSpent(player, remaining);
            dev.twilightwonderland.relic.PhantomStep.broken(player, remaining);
        }
        return remaining;
    }
}
