package dev.twilightwonderland.narrative;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.twilightwonderland.config.WonderlandConfig;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.minecraftforge.common.loot.IGlobalLootModifier;
import net.minecraftforge.common.loot.LootModifier;

import javax.annotation.Nonnull;
import java.util.Optional;

/**
 * Non-destructively injects torn Wonderland fairytale folios into Twilight Forest structure chests.
 */
public final class ArchiveFolioLootModifier extends LootModifier {
    public static final Codec<ArchiveFolioLootModifier> CODEC = RecordCodecBuilder.create(
            inst -> codecStart(inst).apply(inst, ArchiveFolioLootModifier::new));

    public ArchiveFolioLootModifier(LootItemCondition[] conditions) {
        super(conditions);
    }

    @Nonnull
    @Override
    protected ObjectArrayList<ItemStack> doApply(ObjectArrayList<ItemStack> generatedLoot, LootContext context) {
        if (!WonderlandConfig.NARRATIVE_ARCHIVE_LOOT.get()) {
            return generatedLoot;
        }
        ResourceLocation tableId = context.getQueriedLootTableId();
        Optional<WonderlandArchiveBooks.LootRoll> roll = WonderlandArchiveBooks.lootMapping(tableId);
        if (roll.isEmpty()) {
            return generatedLoot;
        }
        boolean alreadyPresent = generatedLoot.stream()
                .anyMatch(stack -> WonderlandArchiveBooks.identify(stack).isPresent());
        if (alreadyPresent) {
            return generatedLoot;
        }
        if (context.getRandom().nextFloat() < roll.get().chance()) {
            generatedLoot.add(WonderlandArchiveBooks.create(roll.get().folio()));
        }
        return generatedLoot;
    }

    @Override
    public Codec<? extends IGlobalLootModifier> codec() {
        return CODEC;
    }
}
