package dev.twilightwonderland.mixin;

import net.minecraft.world.entity.projectile.AbstractArrow;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(AbstractArrow.class)
public interface ArrowInGroundAccessor {
    @Accessor("inGround")
    void twilightWonderland$setInGround(boolean inGround);
}
