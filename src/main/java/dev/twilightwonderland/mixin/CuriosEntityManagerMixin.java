package dev.twilightwonderland.mixin;

import com.google.common.collect.ImmutableMap;
import dev.twilightwonderland.companion.CompanionEntities;
import net.minecraft.world.entity.EntityType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import top.theillusivec4.curios.api.type.ISlotType;
import top.theillusivec4.curios.common.data.CuriosEntityManager;

import java.util.Map;

/**
 * Mirrors all registered Player Curios slots (from Curios itself and every installed mod)
 * onto the White Rabbit companion entity on both server and client.
 */
@Mixin(value = CuriosEntityManager.class, remap = false)
public abstract class CuriosEntityManagerMixin {
    @Shadow
    private Map<EntityType<?>, Map<String, ISlotType>> entitySlots;

    @Inject(method = "getEntitySlots", at = @At("HEAD"), cancellable = true)
    private void wonderland$mirrorPlayerSlotsToCompanion(
            EntityType<?> type, CallbackInfoReturnable<Map<String, ISlotType>> cir) {
        if (CompanionEntities.ALICE_COMPANION.isPresent() && type == CompanionEntities.ALICE_COMPANION.get()) {
            Map<String, ISlotType> playerSlots = this.entitySlots.get(EntityType.PLAYER);
            cir.setReturnValue(playerSlots != null ? playerSlots : ImmutableMap.of());
        }
    }
}
