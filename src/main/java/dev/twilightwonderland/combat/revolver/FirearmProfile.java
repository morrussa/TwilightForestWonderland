package dev.twilightwonderland.combat.revolver;

import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.item.Item;

import java.util.List;
import java.util.function.Supplier;

public record FirearmProfile(int capacity, Item ammunition, Tuning tuning, List<GunAttachmentSlot> slots,
                             ResourceKey<DamageType> damageType, Supplier<SoundEvent> report) {
    public FirearmProfile {
        slots = List.copyOf(slots);
    }

    public record Tuning(float damage, double range, int cycleTicks, float recoil) {}
}
