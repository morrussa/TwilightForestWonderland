package dev.twilightwonderland.mixin;

import dev.twilightwonderland.isolation.IsolationAccess;
import net.minecraft.world.level.chunk.storage.*;
import org.spongepowered.asm.mixin.*;

@Mixin(EntityStorage.class)
public abstract class IsolationEntityStorageMixin implements IsolationAccess.Storage {
    @Shadow @Final private IOWorker worker;
    @Override public IOWorker isolation$worker() { return worker; }
}
