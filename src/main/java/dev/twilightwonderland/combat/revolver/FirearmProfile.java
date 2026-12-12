package dev.twilightwonderland.combat.revolver;

import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.damagesource.DamageType;

import java.util.List;
import java.util.function.Supplier;

public record FirearmProfile(int capacity, Tuning tuning, List<GunAttachmentSlot> slots,
                             ResourceKey<DamageType> damageType, Supplier<SoundEvent> report) {
    public FirearmProfile {
        if (capacity <= 0) throw new IllegalArgumentException("A firearm needs at least one chamber");
        slots = List.copyOf(slots);
    }

    public record Tuning(float damage, double range, int cycleTicks, float recoil) {
        ShotPattern pattern(Cartridge cartridge) {
            return switch (cartridge) {
                case STANDARD, TRACER -> new ShotPattern(1, range, 0.0F, damage);
                case BRINE -> new ShotPattern(1, range + 4.0D, 0.0F, damage);
                case SCATTER -> new ShotPattern(6, range * 0.45D, 7.5F, damage * 1.35F);
                case BLANK -> new ShotPattern(0, 0.0D, 0.0F, 0.0F);
            };
        }
    }

    record ShotPattern(int samples, double range, float additionalSpread, float damage) {
        float damageForHits(int hits) {
            return samples == 0 ? 0.0F : damage * ((float) hits / samples);
        }
    }
}
