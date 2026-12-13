package dev.twilightwonderland.mixin;

import dev.twilightwonderland.WonderlandLevels;
import dev.twilightwonderland.combat.lich.LichEntities;
import dev.twilightwonderland.config.WonderlandConfig;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import twilightforest.block.entity.spawner.BossSpawnerBlockEntity;
import twilightforest.block.entity.spawner.LichSpawnerBlockEntity;

/**
 * Routes Lich Tower boss spawners inside {@code twilight_wonderland:wonderland} to spawn
 * {@link dev.twilightwonderland.combat.lich.WonderlandLich} while keeping original Twilight Forest
 * spawners untouched.
 */
@Mixin(value = BossSpawnerBlockEntity.class, remap = false)
public abstract class WonderlandLichSpawnerMixin {
    @Inject(method = "makeMyCreature", at = @At("HEAD"), cancellable = true)
    private void twilightWonderland$spawnWonderlandLich(CallbackInfoReturnable<Mob> cir) {
        BossSpawnerBlockEntity<?> self = (BossSpawnerBlockEntity<?>) (Object) this;
        if (!(self instanceof LichSpawnerBlockEntity)) {
            return;
        }
        Level level = self.getLevel();
        if (level == null || !WonderlandLevels.isWonderland(level)) {
            return;
        }
        if (!WonderlandConfig.wonderlandLichEnabled() || !LichEntities.WONDERLAND_LICH.isPresent()) {
            return;
        }
        var lich = LichEntities.WONDERLAND_LICH.get().create(level);
        if (lich != null) {
            cir.setReturnValue(lich);
        }
    }
}
