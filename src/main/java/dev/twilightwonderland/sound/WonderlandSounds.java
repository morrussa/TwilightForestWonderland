package dev.twilightwonderland.sound;

import dev.twilightwonderland.TwilightWonderland;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

/**
 * Custom White Rabbit non-verbal vocalizations and bespoke visceral/psychological horror audio.
 */
public final class WonderlandSounds {
    private static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(
            ForgeRegistries.SOUND_EVENTS, TwilightWonderland.MOD_ID);

    // White Rabbit non-verbal young-girl vocalizations
    public static final RegistryObject<SoundEvent> RABBIT_GASP = sound("rabbit.gasp");
    public static final RegistryObject<SoundEvent> RABBIT_GIGGLE = sound("rabbit.giggle");
    public static final RegistryObject<SoundEvent> RABBIT_GIGGLE_EERIE = sound("rabbit.giggle_eerie");
    public static final RegistryObject<SoundEvent> RABBIT_BREATH = sound("rabbit.breath");
    public static final RegistryObject<SoundEvent> RABBIT_HURT = sound("rabbit.hurt");

    // Flesh, body horror & parasitic foley
    public static final RegistryObject<SoundEvent> FLESH_SQUIRM = sound("horror.flesh_squirm");
    public static final RegistryObject<SoundEvent> FLESH_RIP = sound("horror.flesh_rip");
    public static final RegistryObject<SoundEvent> FLESH_TUG = sound("horror.flesh_tug");
    public static final RegistryObject<SoundEvent> WET_SQUELCH = sound("horror.wet_squelch");
    public static final RegistryObject<SoundEvent> SYRINGE_PIERCE = sound("horror.syringe_pierce");

    // Psychological & atmospheric horror cues
    public static final RegistryObject<SoundEvent> HEARTBEAT_CLOSE = sound("horror.heartbeat_close");
    public static final RegistryObject<SoundEvent> CHEST_CLOCK_PULSE = sound("horror.chest_clock_pulse");
    public static final RegistryObject<SoundEvent> REAR_BREATH = sound("horror.rear_breath");
    public static final RegistryObject<SoundEvent> MUSIC_BOX_BROKEN = sound("horror.music_box_broken");
    public static final RegistryObject<SoundEvent> GLASS_KNOCK = sound("horror.glass_knock");
    public static final RegistryObject<SoundEvent> TINNITUS_RING = sound("horror.tinnitus_ring");
    public static final RegistryObject<SoundEvent> VOID_HUM = sound("horror.void_hum");
    public static final RegistryObject<SoundEvent> CHARCOAL_STROKE = sound("charcoal.stroke");
    public static final RegistryObject<SoundEvent> CHARCOAL_CUFF = sound("charcoal.cuff");
    public static final RegistryObject<SoundEvent> CHARCOAL_TEAR = sound("charcoal.tear");

    public static void register(IEventBus bus) {
        SOUNDS.register(bus);
    }

    private static RegistryObject<SoundEvent> sound(String path) {
        return SOUNDS.register(path, () -> SoundEvent.createVariableRangeEvent(
                ResourceLocation.fromNamespaceAndPath(TwilightWonderland.MOD_ID, path)));
    }

    private WonderlandSounds() {}
}
