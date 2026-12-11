package dev.twilightwonderland.combat.revolver;

import dev.twilightwonderland.TwilightWonderland;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class RevolverSounds {
    private static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(ForgeRegistries.SOUND_EVENTS, TwilightWonderland.MOD_ID);
    public static final RegistryObject<SoundEvent> FIRE = sound("revolver.fire");
    public static final RegistryObject<SoundEvent> DRY = sound("revolver.dry");
    public static final RegistryObject<SoundEvent> OPEN = sound("revolver.open");
    public static final RegistryObject<SoundEvent> SEAT = sound("revolver.seat");
    public static final RegistryObject<SoundEvent> CLOSE = sound("revolver.close");
    public static final RegistryObject<SoundEvent> SPIN = sound("revolver.spin");
    public static final RegistryObject<SoundEvent> EJECT = sound("revolver.eject");
    public static final RegistryObject<SoundEvent> COCK = sound("revolver.cock");
    public static final RegistryObject<SoundEvent> WHEEL_TICK = sound("revolver.wheel_tick");
    public static final RegistryObject<SoundEvent> HIT_BLOCK = sound("revolver.hit_block");
    public static final RegistryObject<SoundEvent> HIT_ENTITY = sound("revolver.hit_entity");

    public static void register(IEventBus bus) {
        SOUNDS.register(bus);
    }

    private static RegistryObject<SoundEvent> sound(String path) {
        return SOUNDS.register(path, () -> SoundEvent.createVariableRangeEvent(
                ResourceLocation.fromNamespaceAndPath(TwilightWonderland.MOD_ID, path)));
    }

    private RevolverSounds() {}
}
