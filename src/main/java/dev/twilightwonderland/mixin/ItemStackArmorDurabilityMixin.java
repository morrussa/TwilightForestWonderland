package dev.twilightwonderland.mixin;

import dev.twilightwonderland.companion.SevenCursesWatch;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import javax.annotation.Nullable;

/**
 * Halves durability loss (-50%) on equipped armor pieces when Stage IV (Ur-Ghast) of the
 * Zero-Hour Watch is reversed, using an exact per-player parity accumulator so 1-point hits halve cleanly.
 */
@Mixin(ItemStack.class)
public abstract class ItemStackArmorDurabilityMixin {
    @Unique
    private static final ThreadLocal<Boolean> TWILIGHT_WONDERLAND_HALVING = ThreadLocal.withInitial(() -> Boolean.FALSE);

    @Inject(method = "hurt", at = @At("HEAD"), cancellable = true)
    private void twilightWonderland$halveArmorDurability(int amount, RandomSource random,
                                                         @Nullable ServerPlayer user,
                                                         CallbackInfoReturnable<Boolean> cir) {
        if (TWILIGHT_WONDERLAND_HALVING.get() || amount <= 0 || user == null) return;
        ItemStack self = (ItemStack) (Object) this;
        if (!SevenCursesWatch.isArmorStackOfPlayer(self, user) || !SevenCursesWatch.isArmorDurabilityHalved(user)) {
            return;
        }
        int reduced = SevenCursesWatch.halveArmorDurabilityLoss(user, amount);
        if (reduced <= 0) {
            cir.setReturnValue(false);
            return;
        }
        if (reduced != amount) {
            TWILIGHT_WONDERLAND_HALVING.set(Boolean.TRUE);
            try {
                cir.setReturnValue(self.hurt(reduced, random, user));
            } finally {
                TWILIGHT_WONDERLAND_HALVING.set(Boolean.FALSE);
            }
        }
    }
}
