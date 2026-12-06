package dev.twilightwonderland.mixin;

import dev.twilightwonderland.isolation.IsolationAccess;
import it.unimi.dsi.fastutil.longs.*;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import net.minecraft.world.level.levelgen.structure.*;
import org.spongepowered.asm.mixin.*;
import java.util.Map;

@Mixin(StructureCheck.class)
public abstract class IsolationStructureCheckMixin implements IsolationAccess.StructureCache {
    @Shadow @Final private Long2ObjectMap<Object2IntMap<Structure>> loadedChunks;
    @Shadow @Final private Map<Structure, Long2BooleanMap> featureChecks;
    @Override public void isolation$clear() { loadedChunks.clear(); featureChecks.clear(); }
}
