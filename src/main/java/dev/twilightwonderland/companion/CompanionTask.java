package dev.twilightwonderland.companion;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

import javax.annotation.Nullable;

/**
 * Lightweight, pluggable NPC task contract inspired by TouhouLittleMaid's IMaidTask,
 * without Brain memory-module or custom GUI bloat. Future story/quest behaviors register here.
 */
public interface CompanionTask {
    ResourceLocation id();

    String translationKey();

    default boolean seated() {
        return false;
    }

    default boolean followsOwner() {
        return !seated();
    }

    default void onActivated(WonderlandCompanion companion, @Nullable ServerPlayer owner) {
    }

    void tick(WonderlandCompanion companion, ServerPlayer owner);
}
