package dev.twilightwonderland.mixin;

import dev.twilightwonderland.config.NagaStartupConfig;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.util.List;
import java.util.Set;

/** Skip the full overhaul at transformation time, before TF creates its global attribute supplier. */
public final class NagaMixinPlugin implements IMixinConfigPlugin {
    private static final Set<String> OVERHAUL_MIXINS = Set.of(
            "dev.twilightwonderland.mixin.NagaMixin",
            "dev.twilightwonderland.mixin.NagaSegmentMixin",
            "dev.twilightwonderland.mixin.EntityNagaImpactMixin",
            "dev.twilightwonderland.mixin.ProjectileUtilNagaMixin",
            "dev.twilightwonderland.mixin.PlayerNagaReachMixin"
    );

    @Override public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        return !OVERHAUL_MIXINS.contains(mixinClassName) || NagaStartupConfig.enabled();
    }

    @Override public void onLoad(String mixinPackage) {}
    @Override public String getRefMapperConfig() { return null; }
    @Override public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {}
    @Override public List<String> getMixins() { return null; }
    @Override public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}
    @Override public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {}
}
