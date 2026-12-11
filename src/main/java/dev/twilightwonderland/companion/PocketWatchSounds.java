package dev.twilightwonderland.companion;

import dev.twilightwonderland.TwilightWonderland;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class PocketWatchSounds {
    private static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(
            ForgeRegistries.SOUND_EVENTS, TwilightWonderland.MOD_ID);
    public static final RegistryObject<SoundEvent> OPEN = sound("pocket_watch.open");
    public static final RegistryObject<SoundEvent> CLOSE = sound("pocket_watch.close");
    public static final RegistryObject<SoundEvent> TICK = sound("pocket_watch.tick");
    public static final RegistryObject<SoundEvent> LOCK = sound("pocket_watch.lock");
    public static final RegistryObject<SoundEvent> CONFIRM = sound("pocket_watch.confirm");
    public static final RegistryObject<SoundEvent> REJECT = sound("pocket_watch.reject");

    public static void register(IEventBus bus) {
        SOUNDS.register(bus);
    }

    private static RegistryObject<SoundEvent> sound(String path) {
        return SOUNDS.register(path, () -> SoundEvent.createVariableRangeEvent(
                ResourceLocation.fromNamespaceAndPath(TwilightWonderland.MOD_ID, path)));
    }

    private PocketWatchSounds() {}
}
