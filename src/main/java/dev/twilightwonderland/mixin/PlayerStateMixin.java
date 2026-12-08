package dev.twilightwonderland.mixin;

import dev.twilightwonderland.player.PlayerStateLifecycle;
import dev.twilightwonderland.player.PlayerStateAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Forge's SaveToFile event runs after writing; snapshot before ForgeData is copied instead. */
@Mixin(Entity.class)
public abstract class PlayerStateMixin implements PlayerStateAccess {
    @Unique private boolean twilightWonderland$restoringPlayerState;

    @Override
    public boolean twilightWonderland$restoringPlayerState() {
        return twilightWonderland$restoringPlayerState;
    }

    @Inject(method = "load", at = @At("HEAD"))
    private void twilightWonderland$beforePlayerLoad(CompoundTag tag, CallbackInfo ci) {
        if ((Object) this instanceof ServerPlayer player) {
            twilightWonderland$restoringPlayerState = true;
            PlayerStateLifecycle.beforeLoad(player);
        }
    }

    @Inject(method = "load", at = @At("RETURN"))
    private void twilightWonderland$afterPlayerLoad(CompoundTag tag, CallbackInfo ci) {
        twilightWonderland$restoringPlayerState = false;
    }

    @Inject(method = "saveWithoutId", at = @At("HEAD"))
    private void twilightWonderland$snapshotPlayerState(CompoundTag tag,
                                                       CallbackInfoReturnable<CompoundTag> cir) {
        if ((Object) this instanceof ServerPlayer player) PlayerStateLifecycle.beforeSave(player);
    }
}
