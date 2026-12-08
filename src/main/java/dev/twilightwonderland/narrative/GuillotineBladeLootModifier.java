package dev.twilightwonderland.narrative;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.guillotine.GuillotineContent;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.minecraftforge.common.loot.IGlobalLootModifier;
import net.minecraftforge.common.loot.LootModifier;
import twilightforest.world.registration.TFGenerationSettings;

/** Exact, opt-in boss tag; deliberately empty until the Highlands boss has been chosen. */
public final class GuillotineBladeLootModifier extends LootModifier {
    public static final TagKey<EntityType<?>> SOURCES = TagKey.create(Registries.ENTITY_TYPE,
            new ResourceLocation(TwilightWonderland.MOD_ID, "guillotine_blade_sources"));
    public static final Codec<GuillotineBladeLootModifier> CODEC = RecordCodecBuilder.create(
            instance -> codecStart(instance).apply(instance, GuillotineBladeLootModifier::new));

    public GuillotineBladeLootModifier(LootItemCondition[] conditions) {
        super(conditions);
    }

    @Override
    protected ObjectArrayList<ItemStack> doApply(ObjectArrayList<ItemStack> loot, LootContext context) {
        var entity = context.getParamOrNull(LootContextParams.THIS_ENTITY);
        // Do not inject into chests, fishing, or nested unrelated loot rolls using the same entity.
        if (entity instanceof LivingEntity living && living.getType().is(SOURCES)
                && context.getLevel().dimension().equals(TFGenerationSettings.DIMENSION_KEY)
                && context.hasParam(LootContextParams.DAMAGE_SOURCE)
                && living.getLootTable().equals(context.getQueriedLootTableId())
                && loot.stream().noneMatch(stack -> stack.is(GuillotineContent.BLADE_ITEM.get()))) {
            loot.add(new ItemStack(GuillotineContent.BLADE_ITEM.get()));
        }
        return loot;
    }

    @Override
    public Codec<? extends IGlobalLootModifier> codec() { return CODEC; }
}
