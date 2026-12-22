package dev.twilightwonderland.companion;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.LivingEntity;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

/**
 * The Rabbit's body is the watch's living vessel while the player's consciousness inhabits it.
 * This deliberately exposes only the capability source; it does not copy or mutate Curios data.
 */
public final class RabbitBodyWatchBridge {
    private static final UUID BODY_ARMOR_MODIFIER = UUID.nameUUIDFromBytes(
            "twilight_wonderland:rabbit_body_watch_armor".getBytes(StandardCharsets.UTF_8));

    public static boolean providesWatch(LivingEntity entity) {
        return entity instanceof ServerPlayer player && CompanionVessel.isEmbodiedAsRabbit(player);
    }

    /**
     * Mirrors the Curios-provided armor passive. The fixed UUID makes this safe to call from
     * lifecycle ticks and prevents stacking with itself.
     */
    public static void refresh(ServerPlayer player) {
        var armor = player.getAttribute(Attributes.ARMOR);
        if (armor == null) return;

        CompanionRecord record = CompanionVessel.record(player);
        boolean shouldApply = record.embodiedAsRabbit() && !record.rewinding()
                && (record.progressMask() & SevenCursesWatch.Stage.LABYRINTH.bit()) != 0;
        AttributeModifier current = armor.getModifier(BODY_ARMOR_MODIFIER);
        boolean alreadyProvidedByCharm = armor.getModifiers().stream()
                .anyMatch(modifier -> "Zero-Hour Watch Double Shell Armor".equals(modifier.getName()));
        if (shouldApply && !alreadyProvidedByCharm && current == null) {
            armor.addTransientModifier(new AttributeModifier(
                    BODY_ARMOR_MODIFIER, "Rabbit body watch armor", 1.0D,
                    AttributeModifier.Operation.MULTIPLY_TOTAL));
        } else if ((!shouldApply || alreadyProvidedByCharm) && current != null) {
            armor.removeModifier(BODY_ARMOR_MODIFIER);
        }
    }

    private RabbitBodyWatchBridge() {
    }
}
