package dev.twilightwonderland.worldgen;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.WonderlandLevels;
import dev.twilightwonderland.combat.lich.LichCombat;
import dev.twilightwonderland.combat.lich.LichEntities;
import dev.twilightwonderland.combat.lich.WonderlandLich;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import twilightforest.block.entity.spawner.LichSpawnerBlockEntity;
import twilightforest.init.TFBlocks;
import twilightforest.init.TFStructures;
import twilightforest.world.registration.TFGenerationSettings;

import java.util.HashMap;
import java.util.Map;

@GameTestHolder(TwilightWonderland.MOD_ID)
@PrefixGameTestTemplate(false)
public final class LichTowerGameTests {
    @GameTest(template = "empty", timeoutTicks = 1200)
    public static void naturalWonderlandTowerIsAJigsawAndReplacesOnlyTheWonderlandTower(GameTestHelper helper) throws Exception {
        ServerLevel level = helper.getLevel().getServer().getLevel(WonderlandLevels.KEY);
        helper.assertTrue(level != null, "The separate Wonderland dimension must exist");
        WonderlandChunkGenerator generator = WonderlandChunkGenerator.in(level);
        helper.assertTrue(generator != null, "Wonderland must use WonderlandChunkGenerator");

        var structures = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        var tower = structures.getHolderOrThrow(LichTower.KEY);
        var legacy = structures.getHolderOrThrow(TFStructures.LICH_TOWER);
        var located = generator.findNearestMapStructure(level, HolderSet.direct(tower),
                new BlockPos(0, generator.getSeaLevel(), 0), 240, false);
        helper.assertTrue(located != null && located.getSecond().is(LichTower.KEY),
                "Locating twilight_wonderland:lich_tower from the origin must find the new Jigsaw tower");
        BlockPos location = located.getFirst();
        var chunkPos = new net.minecraft.world.level.ChunkPos(location);
        ChunkAccess chunk = level.getChunkSource().getChunk(chunkPos.x, chunkPos.z, ChunkStatus.STRUCTURE_STARTS, true);
        StructureStart start = chunk.getStartForStructure(tower.value());
        helper.assertTrue(start != null && start.isValid() && !start.getPieces().isEmpty(),
                "The located chunk must hold a valid new tower start");
        StructureStart oldStart = chunk.getStartForStructure(legacy.value());
        helper.assertTrue(oldStart == null || !oldStart.isValid(),
                "Wonderland must not store the legacy LichTower start in the same chunk");
        StringBuilder pieceList = new StringBuilder();
        for (var piece : start.getPieces()) {
            if (piece instanceof PoolElementStructurePiece poolPiece) {
                pieceList.append(poolPiece.getElement()).append(" rot=").append(poolPiece.getRotation())
                        .append(" pos=").append(poolPiece.getPosition()).append(" box=").append(poolPiece.getBoundingBox()).append("; ");
            }
        }
        helper.assertTrue(start.getPieces().size() == 10,
                "The intact Jigsaw tower must have gate, three storeys, two wings per wing floor, court and spire; got "
                        + start.getPieces().size() + " :: " + pieceList);
        helper.assertTrue(start.getPieces().stream().allMatch(PoolElementStructurePiece.class::isInstance),
                "Every new tower piece must be a pool template, not the legacy hard-coded piece");
        helper.assertTrue(start.getPieces().get(0) instanceof PoolElementStructurePiece,
                "The gate template must be the start piece");
        PoolElementStructurePiece gate = (PoolElementStructurePiece) start.getPieces().get(0);

        BoundingBox bounds = start.getBoundingBox();
        loadFullChunks(level, bounds);

        helper.assertTrue(gate.getBoundingBox().minY() + 6 == location.getY(),
                "The locate result Y must be the gate floor height: " + location + " / " + gate.getBoundingBox());

        Map<Integer, BlockPos> seals = new HashMap<>();
        int[] sealCounts = new int[4];
        int jigsaws = 0;
        int signs = 0;
        for (BlockPos pos : BlockPos.betweenClosed(bounds.minX(), bounds.minY(), bounds.minZ(),
                bounds.maxX(), bounds.maxY(), bounds.maxZ())) {
            BlockState state = level.getBlockState(pos);
            if (state.is(Blocks.JIGSAW)) jigsaws++;
            if (state.getBlock() instanceof LichSealBlock) {
                int tier = state.getValue(LichSealBlock.TIER);
                sealCounts[tier]++;
                if (sealCounts[tier] == 1) seals.put(tier, pos.immutable());
            }
            if (level.getBlockEntity(pos) instanceof SignBlockEntity sign) {
                signs++;
                for (var message : sign.getFrontText().getMessages(false)) {
                    String text = message.getString();
                    helper.assertTrue(!text.isBlank() && !text.startsWith("sign."),
                            "Sign text must resolve, not leak a translation key: " + text);
                }
            }
        }
        helper.assertTrue(jigsaws == 0, "JigsawReplacementProcessor must replace every placeholder block; left " + jigsaws);
        helper.assertTrue(signs == 12, "Expected 12 readable plaques across gate, storeys and court; got " + signs);
        for (int tier = 0; tier < 4; tier++) {
            helper.assertTrue(sealCounts[tier] == 1,
                    "Expected one Scepter Seal for tier " + tier + "; got " + sealCounts[tier]);
        }
        BlockPos memory = seals.get(0), ward = seals.get(1), drain = seals.get(2), crown = seals.get(3);
        helper.assertTrue(memory.getX() == crown.getX() && memory.getZ() == crown.getZ()
                        && ward.getX() == crown.getX() && ward.getZ() == crown.getZ()
                        && drain.getX() == crown.getX() && drain.getZ() == crown.getZ(),
                "All four seals must share the crown's vertical column so LichSealBlock.severedAt can find them");
        helper.assertTrue(memory.getY() < ward.getY() && ward.getY() < drain.getY() && drain.getY() < crown.getY(),
                "Seal order must be memory < ward < drain < crown; got " + memory + ", " + ward + ", " + drain + ", " + crown);
        helper.assertTrue(crown.getY() <= bounds.minY() + 64,
                "Crown must be reachable inside the tower, not above the built bounds");
        helper.assertTrue(!level.getBlockState(crown).getValue(LichSealBlock.LIT),
                "The crown starts unlit and awake only on interaction");

        helper.assertTrue(structures.getHolderOrThrow(LichTower.KEY).value() instanceof LichTower,
                "The new structure must use the Wonderland-gated LichTower type");
        helper.assertTrue(level.getChunkSource().getGeneratorState().getPlacementsForStructure(tower).isEmpty(),
                "The new tower must not own a second structure set; it borrows TF's lich tower placement");

        // The crown is a soft switch: wake the Lich before cutting any supply link.
        Player player = helper.makeMockPlayer();
        helper.assertTrue(use(level, player, crown) && level.getBlockState(crown).is(TFBlocks.LICH_BOSS_SPAWNER.get()),
                "Using the crown without any seal must still create the Lich spawner");
        helper.assertTrue(level.getBlockEntity(crown) instanceof LichSpawnerBlockEntity,
                "The awakened crown must hold LichSpawnerBlockEntity, keeping TF's normal spawn flow");
        helper.assertTrue(LichSealBlock.severedAt(level, crown) == 0, "No supply is severed just by waking the Lich");

        // All three links can be cut in any order; each leaves a lit block on the same column.
        helper.assertTrue(use(level, player, ward) && level.getBlockState(ward).getValue(LichSealBlock.LIT),
                "A ward seal must light on first use");
        helper.assertTrue(LichSealBlock.severedAt(level, crown) == LichSealBlock.WARD,
                "The ward seal alone must register only the ward bit");
        helper.assertTrue(use(level, player, memory) && use(level, player, drain),
                "Memory and drain seals must also light independently");
        helper.assertTrue(LichSealBlock.severedAt(level, crown) == LichSealBlock.ALL,
                "All three severed links must be read from one crown column without an ordering requirement");
        helper.assertTrue(!use(level, player, ward), "Reusing a lit seal must be a no-op");
        helper.assertTrue(LichSealBlock.severedAt(level, crown) == LichSealBlock.ALL, "Reusing a seal must not add bits");

        // A Wonderland Lich born with a home at this crown must pick up the three soft penalties.
        WonderlandLich boss = LichEntities.WONDERLAND_LICH.get().create(level);
        helper.assertTrue(boss != null, "WonderlandLich must be constructible for the supply link check");
        boss.moveTo(crown.getX() + 0.5, crown.getY(), crown.getZ() + 0.5, 0, 0);
        boss.setRestrictionPoint(GlobalPos.of(level.dimension(), crown));
        boss.setShieldStrength(LichCombat.INITIAL_SHIELDS);
        float baseMaxHealth = boss.getMaxHealth();
        boss.setHealth(baseMaxHealth * 0.8F);
        boss.tickWonderlandServerAi();
        helper.assertTrue(boss.getMaxHealth() < baseMaxHealth * 0.81F && boss.getMaxHealth() > baseMaxHealth * 0.79F,
                "Breaking memory must remove 20% of maximum health: " + baseMaxHealth + " -> " + boss.getMaxHealth());
        helper.assertTrue(Math.abs(boss.getHealth() - boss.getMaxHealth() * 0.8F) < 0.05F,
                "The max-health cut must preserve the current health fraction");
        helper.assertTrue(boss.getShieldStrength() == LichCombat.INITIAL_SHIELDS - 2,
                "Breaking the ward must remove two starting shields, got " + boss.getShieldStrength());
        boss.tickWonderlandServerAi();
        helper.assertTrue(Math.abs(boss.getMaxHealth() - baseMaxHealth * 0.8F) < 0.01F
                        && boss.getShieldStrength() == LichCombat.INITIAL_SHIELDS - 2,
                "Repeated link polling must not apply health or shield penalties twice");
        var siphon = WonderlandLich.class.getDeclaredMethod("siphonHealing", float.class);
        siphon.setAccessible(true);
        helper.assertTrue(Math.abs((float) siphon.invoke(boss, 40.0F) - 10.0F) < 0.01F,
                "Breaking the drain link must leave only 25% of soul-siphon healing");
        boss.discard();

        ServerLevel nativeLevel = level.getServer().getLevel(TFGenerationSettings.DIMENSION_KEY);
        helper.assertTrue(nativeLevel != null && nativeLevel.getChunkSource().getGenerator()
                        .findNearestMapStructure(nativeLevel, HolderSet.direct(tower), BlockPos.ZERO, 80, false) == null,
                "The original Twilight Forest dimension must never locate the Wonderland tower");
        helper.succeed();
    }

    private static boolean use(ServerLevel level, Player player, BlockPos pos) {
        var before = level.getBlockState(pos);
        before.use(level, player, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(pos), net.minecraft.core.Direction.UP, pos, false));
        return level.getBlockState(pos) != before;
    }

    private static void loadFullChunks(ServerLevel level, BoundingBox bounds) {
        for (int cx = bounds.minX() >> 4; cx <= bounds.maxX() >> 4; cx++) {
            for (int cz = bounds.minZ() >> 4; cz <= bounds.maxZ() >> 4; cz++) {
                var chunk = level.getChunkSource().getChunk(cx, cz, ChunkStatus.FULL, true);
                if (!(chunk instanceof LevelChunk)) {
                    throw new IllegalStateException("Expected FULL chunk at " + cx + "," + cz);
                }
            }
        }
    }
}