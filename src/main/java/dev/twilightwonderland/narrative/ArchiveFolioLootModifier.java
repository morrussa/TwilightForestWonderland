package dev.twilightwonderland.narrative;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.twilightwonderland.config.WonderlandConfig;
import dev.twilightwonderland.item.WonderlandItems;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.minecraftforge.common.loot.IGlobalLootModifier;
import net.minecraftforge.common.loot.LootModifier;

import javax.annotation.Nonnull;
import java.util.Optional;
import java.util.Set;

/**
 * Non-destructively injects torn Wonderland fairytale folios into Twilight Forest structure chests.
 */
public final class ArchiveFolioLootModifier extends LootModifier {
    public static final Codec<ArchiveFolioLootModifier> CODEC = RecordCodecBuilder.create(
            inst -> codecStart(inst).apply(inst, ArchiveFolioLootModifier::new));

    private static final Set<ResourceLocation> MUSHROOM_CHARM_CHESTS = Set.of(
            new ResourceLocation("twilightforest", "chests/hedge_maze"),
            new ResourceLocation("twilightforest", "chests/well"),
            new ResourceLocation("twilightforest", "chests/fancy_well"),
            new ResourceLocation("twilightforest", "chests/hill_1"),
            new ResourceLocation("twilightforest", "chests/hill_2"),
            new ResourceLocation("twilightforest", "chests/tree_cache")
    );

    private static final Set<ResourceLocation> SYRINGE_CHESTS = Set.of(
            new ResourceLocation("twilightforest", "chests/graveyard"),
            new ResourceLocation("twilightforest", "chests/basement"),
            new ResourceLocation("twilightforest", "chests/foundation_basement"),
            new ResourceLocation("twilightforest", "chests/tower_library"),
            new ResourceLocation("twilightforest", "chests/darktower_cache"),
            new ResourceLocation("twilightforest", "chests/aurora_cache")
    );

    private static final ResourceLocation NAGA_LOOT = new ResourceLocation("twilightforest", "entities/naga");
    private static final ResourceLocation LICH_LOOT = new ResourceLocation("twilightforest", "entities/lich");
    private static final Set<ResourceLocation> DRESS_BOSS_LOOTS = Set.of(
            new ResourceLocation("twilightforest", "entities/minoshroom"),
            new ResourceLocation("twilightforest", "chests/stronghold_boss"),
            new ResourceLocation("twilightforest", "entities/alpha_yeti")
    );

    public ArchiveFolioLootModifier(LootItemCondition[] conditions) {
        super(conditions);
    }

    @Nonnull
    @Override
    protected ObjectArrayList<ItemStack> doApply(ObjectArrayList<ItemStack> generatedLoot, LootContext context) {
        ResourceLocation tableId = context.getQueriedLootTableId();
        if (tableId != null) {
            if (NAGA_LOOT.equals(tableId)
                    && generatedLoot.stream().noneMatch(s -> s.is(WonderlandItems.ALICE_SHOES.get()))) {
                generatedLoot.add(new ItemStack(WonderlandItems.ALICE_SHOES.get()));
            }
            if (LICH_LOOT.equals(tableId)
                    && generatedLoot.stream().noneMatch(s -> s.is(WonderlandItems.ALICE_SKIRT.get()))) {
                generatedLoot.add(new ItemStack(WonderlandItems.ALICE_SKIRT.get()));
            }
            if (DRESS_BOSS_LOOTS.contains(tableId)
                    && generatedLoot.stream().noneMatch(s -> s.is(WonderlandItems.ALICE_DRESS.get()))) {
                generatedLoot.add(new ItemStack(WonderlandItems.ALICE_DRESS.get()));
            }
            if (MUSHROOM_CHARM_CHESTS.contains(tableId)
                    && generatedLoot.stream().noneMatch(s -> s.is(WonderlandItems.MUSHROOM_CHARM.get()))
                    && context.getRandom().nextFloat() < 0.16F) {
                generatedLoot.add(new ItemStack(WonderlandItems.MUSHROOM_CHARM.get()));
            }
            if (SYRINGE_CHESTS.contains(tableId)
                    && generatedLoot.stream().noneMatch(s -> s.is(WonderlandItems.SEDATIVE_SYRINGE.get()))
                    && context.getRandom().nextFloat() < 0.28F) {
                generatedLoot.add(new ItemStack(WonderlandItems.SEDATIVE_SYRINGE.get(),
                        1 + context.getRandom().nextInt(2)));
            }
        }
        if (!WonderlandConfig.NARRATIVE_ARCHIVE_LOOT.get()) {
            return generatedLoot;
        }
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
