package dev.twilightwonderland.mixin;

import dev.twilightwonderland.combat.lich.LichInternalAccess;
import dev.twilightwonderland.combat.lich.WonderlandLich;
import dev.twilightwonderland.WonderlandLevels;
import dev.twilightwonderland.worldgen.LichTower;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import twilightforest.entity.boss.Lich;
import twilightforest.util.LandmarkUtil;

import java.util.List;

/**
 * Minimal private-field and AI-step bridge so {@link WonderlandLich} can own its server AI and
 * boss bar while leaving upstream {@code twilightforest:lich} completely untouched.
 */
@Mixin(Lich.class)
public abstract class LichMixin extends Monster implements LichInternalAccess {
    @Shadow(remap = false) @Final private ServerBossEvent bossInfo;
    @Shadow(remap = false) @Final private List<ServerPlayer> hurtBy;

    protected LichMixin(EntityType<? extends Monster> type, Level level) {
        super(type, level);
    }

    @Override
    public ServerBossEvent twilightWonderland$lichBossInfo() {
        return bossInfo;
    }

    @Override
    public List<ServerPlayer> twilightWonderland$lichHurtBy() {
        return hurtBy;
    }

    // TF's die() only marks its own structure key. Also cover the vanilla boss config in a new tower.
    @Inject(method = "die", at = @At("TAIL"))
    private void twilightWonderland$conquerTower(CallbackInfo ci) {
        Lich lich = (Lich) (Object) this;
        if (level() instanceof ServerLevel level && WonderlandLevels.isWonderland(level) && !lich.isShadowClone()) {
            LandmarkUtil.markStructureConquered(level, lich, LichTower.KEY, true);
        }
    }

    @Inject(method = "customServerAiStep", at = @At("HEAD"), cancellable = true)
    private void twilightWonderland$lichServerAi(CallbackInfo ci) {
        if ((Object) this instanceof WonderlandLich wl) {
            super.customServerAiStep();
            wl.tickWonderlandServerAi();
            ci.cancel();
        }
    }
}
