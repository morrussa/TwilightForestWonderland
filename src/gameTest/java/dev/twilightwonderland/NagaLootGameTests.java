package dev.twilightwonderland;

import dev.twilightwonderland.combat.naga.NagaLoot;
import dev.twilightwonderland.item.WonderlandItems;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@GameTestHolder(TwilightWonderland.MOD_ID)
@PrefixGameTestTemplate(false)
public final class NagaLootGameTests {
    @GameTest(template = "empty")
    public static void severedPartsDropRegisteredSignatureItems(GameTestHelper helper) {
        Vec3 at = Vec3.atCenterOf(helper.absolutePos(new BlockPos(2, 2, 2)));
        NagaLoot.dropForPart(helper.getLevel(), at, NagaLoot.HEAD, 0);
        NagaLoot.dropForPart(helper.getLevel(), at, 4, 0);
        NagaLoot.dropForPart(helper.getLevel(), at, NagaLoot.TAIL_FAN, 0);
        Set<Item> found = helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(at, at).inflate(3)).stream()
                .map(entity -> entity.getItem().getItem()).collect(Collectors.toSet());
        helper.assertTrue(found.contains(WonderlandItems.SERPENT_HEAD_SHELL.get()), "Head must drop its shell");
        helper.assertTrue(found.contains(WonderlandItems.SERPENT_TOOTH.get()), "Head must drop teeth");
        helper.assertTrue(found.contains(WonderlandItems.NAGA_STEAK.get()), "Body must drop steak");
        helper.assertTrue(found.contains(WonderlandItems.SERPENT_TAIL.get()), "Tail fan must drop the tail");
        Map<String, Item> recipes = Map.of(
                "naga_helmet", WonderlandItems.NAGA_HELMET.get(),
                "naga_boots", WonderlandItems.NAGA_BOOTS.get(),
                "cooked_naga_steak_from_smelting", WonderlandItems.COOKED_NAGA_STEAK.get());
        for (var entry : recipes.entrySet()) {
            var holder = helper.getLevel().getRecipeManager()
                    .byKey(new ResourceLocation(TwilightWonderland.MOD_ID, entry.getKey()));
            helper.assertTrue(holder.isPresent(), "Missing recipe twilight_wonderland:" + entry.getKey());
            helper.assertTrue(holder.get().getResultItem(helper.getLevel().registryAccess()).is(entry.getValue()),
                    "Recipe result mismatch for " + entry.getKey());
        }
        helper.succeed();
    }
}
