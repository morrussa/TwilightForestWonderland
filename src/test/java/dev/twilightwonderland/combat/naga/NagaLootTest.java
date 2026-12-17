package dev.twilightwonderland.combat.naga;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class NagaLootTest {
    private static Map<ResourceLocation, Integer> totals(List<NagaLoot.Drop> drops) {
        Map<ResourceLocation, Integer> map = new HashMap<>();
        for (NagaLoot.Drop drop : drops) map.merge(drop.item(), drop.count(), Integer::sum);
        return map;
    }

    @Test
    void headAlwaysYieldsOneShellAndTeethWithinLootingBounds() {
        for (int seed = 0; seed < 200; seed++) {
            for (int looting = 0; looting <= 3; looting++) {
                var totals = totals(NagaLoot.roll(NagaLoot.HEAD, RandomSource.create(seed), looting));
                assertEquals(1, totals.get(NagaLoot.SERPENT_HEAD_SHELL));
                int teeth = totals.getOrDefault(NagaLoot.SERPENT_TOOTH, 0);
                assertTrue(teeth >= 1 && teeth <= 3 + looting, "Teeth out of bounds: " + teeth);
                assertEquals(2, totals.size(), "Head only yields shell and teeth");
            }
        }
    }

    @Test
    void bodySectionsYieldSteakAndSometimesABone() {
        int bonesWithoutLooting = 0;
        int bonesWithLooting = 0;
        for (int seed = 0; seed < 500; seed++) {
            for (int part = NagaLoot.BODY_START; part <= NagaLoot.BODY_END; part++) {
                var plain = totals(NagaLoot.roll(part, RandomSource.create(seed), 0));
                int steaks = plain.getOrDefault(NagaLoot.NAGA_STEAK, 0);
                assertTrue(steaks == 1 || steaks == 2, "Body steak count: " + steaks);
                int plainBones = plain.getOrDefault(NagaLoot.GIANT_BONE, 0);
                assertTrue(plainBones == 0 || plainBones == 1);
                bonesWithoutLooting += plainBones;

                var lucky = totals(NagaLoot.roll(part, RandomSource.create(seed), 3));
                int luckySteaks = lucky.getOrDefault(NagaLoot.NAGA_STEAK, 0);
                assertTrue(luckySteaks >= 1 && luckySteaks <= 2);
                int luckyBones = lucky.getOrDefault(NagaLoot.GIANT_BONE, 0);
                bonesWithLooting += luckyBones;
                assertTrue(luckyBones >= plainBones, "Looting never removes a bone");
            }
        }
        assertTrue(bonesWithoutLooting > 0 && bonesWithoutLooting < 500 * 8, "Bones are neither guaranteed nor impossible");
        assertTrue(bonesWithLooting > bonesWithoutLooting, "Looting should raise bone frequency");
    }

    @Test
    void tailFanAlwaysDropsTheTailAndTailSectionsAreMeatierThanBody() {
        for (int seed = 0; seed < 50; seed++) {
            var fan = totals(NagaLoot.roll(NagaLoot.TAIL_FAN, RandomSource.create(seed), 0));
            assertEquals(1, fan.get(NagaLoot.SERPENT_TAIL));
            assertEquals(1, fan.get(NagaLoot.NAGA_STEAK));
            assertEquals(2, fan.size());

            for (int part = NagaLoot.TAIL_START; part < NagaLoot.TAIL_FAN; part++) {
                var tail = totals(NagaLoot.roll(part, RandomSource.create(seed), 0));
                assertEquals(1, tail.get(NagaLoot.NAGA_STEAK));
                assertTrue(tail.getOrDefault(NagaLoot.GIANT_BONE, 0) <= 1);
                assertFalse(tail.containsKey(NagaLoot.SERPENT_TAIL), "Only the tail fan yields serpent_tail");
                assertFalse(tail.containsKey(NagaLoot.SERPENT_HEAD_SHELL));
            }
        }
    }

    @Test
    void fullNagaYieldCoversEveryCraftingMaterialAndUnknownPartsDropNothing() {
        Map<ResourceLocation, Integer> full = new HashMap<>();
        for (int part = 0; part <= NagaLoot.TAIL_FAN; part++) {
            totals(NagaLoot.roll(part, RandomSource.create(part + 17), 0)).forEach((k, v) -> full.merge(k, v, Integer::sum));
        }
        assertTrue(full.getOrDefault(NagaLoot.SERPENT_HEAD_SHELL, 0) >= 1);
        assertTrue(full.getOrDefault(NagaLoot.SERPENT_TOOTH, 0) >= 1);
        assertTrue(full.getOrDefault(NagaLoot.SERPENT_TAIL, 0) >= 1);
        assertTrue(full.getOrDefault(NagaLoot.GIANT_BONE, 0) >= 1);
        assertTrue(full.getOrDefault(NagaLoot.NAGA_STEAK, 0) >= 9);
        assertTrue(NagaLoot.roll(-1, RandomSource.create(1), 0).isEmpty());
        assertTrue(NagaLoot.roll(NagaLoot.TAIL_FAN + 1, RandomSource.create(1), 0).isEmpty());
    }

    @Test
    void partClassificationMatchesTheSegmentLayout() {
        assertTrue(NagaLoot.isHead(0));
        for (int part = 1; part <= 8; part++) {
            assertTrue(NagaLoot.isBody(part), "Body part " + part);
            assertFalse(NagaLoot.isTail(part));
        }
        for (int part = 9; part <= 12; part++) assertTrue(NagaLoot.isTail(part), "Tail part " + part);
        assertFalse(NagaLoot.isBody(0));
        assertFalse(NagaLoot.isTail(0));
        assertFalse(NagaLoot.isTail(13));
    }
}
