package dev.twilightwonderland.mixin;

import dev.twilightwonderland.combat.naga.WonderlandNaga;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import twilightforest.entity.boss.NagaSegment;

/** Delegates segment hooks to {@link WonderlandNaga} only; original Twilight Forest Nagas stay untouched. */
@Mixin(NagaSegment.class)
public abstract class NagaSegmentMixin {
    @Inject(method = "collideWithEntity", at = @At("HEAD"), cancellable = true, remap = false)
    private void twilightWonderland$noContact(Entity other, CallbackInfo ci) {
        NagaSegment part = (NagaSegment) (Object) this;
        if (part.getParent() instanceof WonderlandNaga) {
            ci.cancel();
        }
    }

    @Inject(method = "hurt", at = @At("HEAD"), cancellable = true)
    private void twilightWonderland$partDamage(DamageSource source, float amount, CallbackInfoReturnable<Boolean> cir) {
        NagaSegment part = (NagaSegment) (Object) this;
        if (!(part.getParent() instanceof WonderlandNaga wn)) return;
        var parts = wn.getParts();
        if (parts != null) {
            for (int i = 0; i < parts.length; i++) {
                if (parts[i] == part) {
                    cir.setReturnValue(wn.twilightWonderland$combat().hurtPart(source, amount, i));
                    return;
                }
            }
        }
        cir.setReturnValue(false);
    }

    @Inject(method = "renderer", at = @At("HEAD"), cancellable = true, remap = false)
    private void twilightWonderland$drawWithParent(CallbackInfoReturnable<ResourceLocation> cir) {
        NagaSegment part = (NagaSegment) (Object) this;
        if (part.getParent() instanceof WonderlandNaga) {
            cir.setReturnValue(new ResourceLocation("twilightforest", "noop"));
        }
    }
}
