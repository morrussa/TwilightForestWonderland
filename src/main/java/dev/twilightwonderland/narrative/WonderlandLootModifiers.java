package dev.twilightwonderland.narrative;

import com.mojang.serialization.Codec;
import dev.twilightwonderland.TwilightWonderland;
import net.minecraftforge.common.loot.IGlobalLootModifier;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

public final class WonderlandLootModifiers {
    public static final DeferredRegister<Codec<? extends IGlobalLootModifier>> LOOT_MODIFIERS =
            DeferredRegister.create(ForgeRegistries.Keys.GLOBAL_LOOT_MODIFIER_SERIALIZERS, TwilightWonderland.MOD_ID);

    public static final RegistryObject<Codec<ArchiveFolioLootModifier>> ARCHIVE_FOLIOS =
            LOOT_MODIFIERS.register("archive_folios", () -> ArchiveFolioLootModifier.CODEC);
    public static final RegistryObject<Codec<GuillotineBladeLootModifier>> GUILLOTINE_BLADE =
            LOOT_MODIFIERS.register("guillotine_blade", () -> GuillotineBladeLootModifier.CODEC);

    private WonderlandLootModifiers() {}
}
