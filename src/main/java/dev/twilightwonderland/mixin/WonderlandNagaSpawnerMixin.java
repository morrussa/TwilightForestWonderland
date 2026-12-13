package dev.twilightwonderland.mixin;

import dev.twilightwonderland.WonderlandLevels;
import dev.twilightwonderland.combat.naga.NagaEntities;
import dev.twilightwonderland.config.WonderlandConfig;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import twilightforest.block.entity.spawner.BossSpawnerBlockEntity;
import twilightforest.block.entity.spawner.NagaSpawnerBlockEntity;

/**
 * Routes Naga Courtyard boss spawners inside {@code twilight_wonderland:wonderland} to spawn
 * {@link dev.twilightwonderland.combat.naga.WonderlandNaga} while keeping original Twilight Forest
 * spawners untouched.
 */
@Mixin(value = BossSpawnerBlockEntity.class, remap = false)
public abstract class WonderlandNagaSpawnerMixin {
    @Inject(method = "makeMyCreature", at = @At("HEAD"), cancellable = true)
    private void twilightWonderland$spawnWonderlandNaga(CallbackInfoReturnable<Mob> cir) {
        BossSpawnerBlockEntity<?> self = (BossSpawnerBlockEntity<?>) (Object) this;
        if (!(self instanceof NagaSpawnerBlockEntity)) return;
        Level level = self.getLevel();
        if (level == null || !WonderlandLevels.isWonderland(level)) return;
        if (!WonderlandConfig.wonderlandNagaEnabled() || !NagaEntities.WONDERLAND_NAGA.isPresent()) return;
        var naga = NagaEntities.WONDERLAND_NAGA.get().create(level);
        if (naga != null) {
            cir.setReturnValue(naga);
        }
    }
}
