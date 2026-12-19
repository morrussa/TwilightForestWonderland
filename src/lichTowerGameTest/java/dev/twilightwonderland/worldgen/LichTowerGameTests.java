package dev.twilightwonderland.worldgen;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.WonderlandLevels;
import dev.twilightwonderland.combat.lich.LichAction;
import dev.twilightwonderland.combat.lich.LichCombat;
import dev.twilightwonderland.combat.lich.LichCrownOrb;
import dev.twilightwonderland.combat.lich.LichEntities;
import dev.twilightwonderland.combat.lich.LichInternalAccess;
import dev.twilightwonderland.combat.lich.WonderlandLich;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkStatus;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import twilightforest.block.entity.spawner.LichSpawnerBlockEntity;
import twilightforest.entity.monster.LichMinion;
import twilightforest.init.TFBlocks;
import twilightforest.init.TFStructures;
import twilightforest.world.registration.TFGenerationSettings;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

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
        helper.assertTrue(start.getPieces().size() == 12,
                "The intact Jigsaw tower must have gate, 3 storeys, 6 staggered hanging wings/turrets, court and spire (12 pieces); got "
                        + start.getPieces().size() + " :: " + pieceList);
        helper.assertTrue(start.getPieces().stream().allMatch(PoolElementStructurePiece.class::isInstance),
                "Every new tower piece must be a pool template, not the legacy hard-coded piece");
        PoolElementStructurePiece gate = (PoolElementStructurePiece) start.getPieces().get(0);

        BoundingBox bounds = start.getBoundingBox();
        loadFullChunks(level, bounds);

        helper.assertTrue(gate.getBoundingBox().minY() + 6 == location.getY(),
                "The locate result Y must be the gate floor height: " + location + " / " + gate.getBoundingBox());

        Map<Integer, BlockPos> seals = new HashMap<>();
        int[] sealCounts = new int[4];
        BlockPos studioAnchor = null;
        BlockPos studioEasel = null;
        BlockPos studioStool = null;
        BlockPos studioSword = null;
        List<BlockPos> truthEasels = new ArrayList<>();
        List<BlockPos> fakeEasels = new ArrayList<>();
        List<BlockPos> wardPrisms = new ArrayList<>();
        List<BlockPos> wardEmitters = new ArrayList<>();
        BlockPos alembicValve = null;
        BlockPos tetherValve = null;
        List<BlockPos> coupledValves = new ArrayList<>();
        int jigsaws = 0;
        int signs = 0;
        int customAshlar = 0;

        for (BlockPos pos : BlockPos.betweenClosed(bounds.minX(), bounds.minY(), bounds.minZ(),
                bounds.maxX(), bounds.maxY(), bounds.maxZ())) {
            BlockState state = level.getBlockState(pos);
            if (state.is(Blocks.JIGSAW)) jigsaws++;
            if (state.getBlock() instanceof TowerAshlarBlock) customAshlar++;
            if (state.getBlock() instanceof LichSealBlock) {
                int tier = state.getValue(LichSealBlock.TIER);
                sealCounts[tier]++;
                if (sealCounts[tier] == 1) seals.put(tier, pos.immutable());
            } else if (state.getBlock() instanceof LichStudioAnchorBlock) {
                studioAnchor = pos.immutable();
            } else if (state.getBlock() instanceof LichStudioEaselBlock) {
                studioEasel = pos.immutable();
            } else if (state.getBlock() instanceof LichStudioStoolBlock) {
                studioStool = pos.immutable();
            } else if (state.getBlock() instanceof LichStudioSwordBlock) {
                studioSword = pos.immutable();
            } else if (state.getBlock() instanceof MemoryEaselBlock && !state.getValue(MemoryEaselBlock.WALL)) {
                if (state.getValue(MemoryEaselBlock.ART) == MemoryEaselBlock.ART_CROWNED_TRUTH) {
                    truthEasels.add(pos.immutable());
                } else {
                    fakeEasels.add(pos.immutable());
                }
            } else if (state.getBlock() instanceof WardPrismBlock) {
                wardPrisms.add(pos.immutable());
            } else if (state.getBlock() instanceof ScepterEmitterBlock) {
                wardEmitters.add(pos.immutable());
            } else if (state.getBlock() instanceof SoulValveBlock) {
                int kind = state.getValue(SoulValveBlock.KIND);
                if (kind == SoulValveBlock.KIND_ALEMBIC) alembicValve = pos.immutable();
                else if (kind == SoulValveBlock.KIND_TETHER) tetherValve = pos.immutable();
                else if (kind == SoulValveBlock.KIND_COUPLED) coupledValves.add(pos.immutable());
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
        helper.assertTrue(customAshlar > 1000, "Redesigned tower must be built from custom tower ashlar; got " + customAshlar);
        helper.assertTrue(signs == 4, "Expected 4 concise poetic plaques (gate + 3 storeys); got " + signs);
        helper.assertTrue(truthEasels.size() == 3 && fakeEasels.size() == 6,
                "Expected 3 true crowned easels and 6 false drafts across library & scriptorium; got "
                        + truthEasels.size() + " / " + fakeEasels.size());
        helper.assertTrue(wardPrisms.size() >= 4 && wardEmitters.size() == 2,
                "Expected 4+ ward prisms and 2 emitters (gallery + observatory); got "
                        + wardPrisms.size() + " / " + wardEmitters.size());
        helper.assertTrue(alembicValve != null && tetherValve != null && coupledValves.size() == 3,
                "Expected apothecary alembic, sanctuary tether, and 3 coupled choir valves");

        for (int tier = 0; tier < 3; tier++) {
            helper.assertTrue(sealCounts[tier] == 1,
                    "Expected one Scepter Seal for tier " + tier + "; got " + sealCounts[tier]);
        }
        helper.assertTrue(sealCounts[3] == 0,
                "Top-floor manual tier-3 crown seal must be replaced by the Painter Studio anchor");
        helper.assertTrue(studioAnchor != null && studioEasel != null && studioStool != null && studioSword != null,
                "Expected top-floor Painter Studio props (anchor/easel/stool/sword)");
        BlockPos memory = seals.get(0), ward = seals.get(1), drain = seals.get(2), crown = studioAnchor;
        helper.assertTrue(memory.getX() == crown.getX() && memory.getZ() == crown.getZ()
                        && ward.getX() == crown.getX() && ward.getZ() == crown.getZ()
                        && drain.getX() == crown.getX() && drain.getZ() == crown.getZ(),
                "All three seals must share the studio anchor's vertical column so LichSealBlock.severedAt can find them");
        helper.assertTrue(memory.getY() < ward.getY() && ward.getY() < drain.getY() && drain.getY() < crown.getY(),
                "Seal order must be memory < ward < drain < studio; got " + memory + ", " + ward + ", " + drain + ", " + crown);
        helper.assertTrue(crown.getY() <= bounds.minY() + 64,
                "Studio court must be reachable inside the tower, not above the built bounds: crownY=" + crown.getY() + " minY=" + bounds.minY());

        BlockPos threshold = location.offset(new BlockPos(0, 1, 15).rotate(gate.getRotation()));
        Set<BlockPos> walk = walkableFloor(level, threshold, bounds, crown.getY());
        for (var group : List.of(truthEasels, fakeEasels, wardPrisms, wardEmitters, coupledValves,
                List.of(memory, ward, drain, crown, alembicValve, tetherValve))) {
            for (BlockPos target : group) {
                helper.assertTrue(Direction.Plane.HORIZONTAL.stream().anyMatch(d -> walk.contains(target.relative(d))),
                        "No walk from the gate to a clear tile beside " + level.getBlockState(target) + " at " + target);
            }
        }

        // Top-floor Painter Studio staging: spawns dormant Painter, transforms on awaken, and reveals painting on death.
        Player player = helper.makeMockPlayer();
        helper.assertTrue(level.getBlockEntity(crown) instanceof LichStudioAnchorBlockEntity,
                "Top-floor center must hold LichStudioAnchorBlockEntity");
        LichStudioAnchorBlockEntity studioBe = (LichStudioAnchorBlockEntity) level.getBlockEntity(crown);
        WonderlandLich painter = studioBe.spawnDormantPainter(level);
        helper.assertTrue(painter != null && painter.twilightWonderland$combat().action() == dev.twilightwonderland.combat.lich.LichAction.DORMANT_PAINTER,
                "Studio anchor must stage WonderlandLich in DORMANT_PAINTER");
        helper.assertTrue(LichSealBlock.severedAt(level, crown) == 0, "No supply is severed before solving trials");

        // Trigger blackout transformation: glance -> blackout (knocks stool, topples easel, removes sword) -> draw sword -> combat
        helper.assertTrue(painter.twilightWonderland$combat().beginStudioAwaken(player),
                "Dormant Painter must transition into AWAKEN_GLANCE when triggered");
        for (int i = 0; i < 70; i++) {
            painter.tickWonderlandServerAi();
        }
        helper.assertTrue(!painter.twilightWonderland$combat().isStudioIntro(),
                "Lich must finish awakening sequence and enter combat");
        helper.assertTrue(level.getBlockState(studioStool).getValue(LichStudioStoolBlock.KNOCKED),
                "Studio stool must be knocked over after blackout");
        helper.assertTrue(level.getBlockState(studioEasel).getValue(LichStudioEaselBlock.STAGE) == LichStudioEaselBlock.Stage.TOPPLED,
                "Studio easel must be toppled after blackout");
        helper.assertTrue(level.getBlockState(studioSword).isAir(),
                "Leaning greatsword prop must be removed once the Lich draws it");

        // Exercise the real entity lifecycle, including TF's death clock and final removal.
        painter.hurt(level.damageSources().genericKill(), Float.MAX_VALUE);
        var death = painter.twilightWonderland$combat();
        helper.assertTrue(death.action() == LichAction.DEATH, "Lethal damage must start the death clip");
        helper.assertTrue(!((LichInternalAccess) painter).twilightWonderland$lichBossInfo().isVisible(),
                "The combat bar must disappear on the lethal hit");
        int deathSequence = death.sequence();
        for (int tick = 1; tick <= LichCombat.DEATH_PAINTING_REVEAL_TICK; tick++) {
            painter.tick();
            death.tickServer();
            helper.assertTrue(painter.deathTime == tick && death.actionTick() == tick && death.sequence() == deathSequence,
                    "Death must advance once per entity tick without restarting at " + tick);
            if (tick < LichCombat.DEATH_PAINTING_REVEAL_TICK) {
                helper.assertTrue(level.getBlockState(studioEasel).getValue(LichStudioEaselBlock.STAGE) == LichStudioEaselBlock.Stage.TOPPLED,
                        "Painting revealed too early at " + tick);
            }
        }
        helper.assertTrue(level.getBlockState(studioEasel).getValue(LichStudioEaselBlock.STAGE) == LichStudioEaselBlock.Stage.REVEALED,
                "Studio easel must stand REVEALED after the death clip and fade");
        for (int tick = painter.deathTime; tick < 180 && !painter.isRemoved(); tick++) {
            painter.tick();
        }
        helper.assertTrue(painter.isRemoved() && painter.deathTime == 175, "TF must finish its own death sequence");

        // --- Trial 1 (Violet Memory): fake easel does nothing; 3 crowned truth easels sever Memory Seal ---
        helper.assertTrue(!use(level, player, memory), "Clicking locked Memory Seal directly must not sever it");
        use(level, player, fakeEasels.get(0));
        helper.assertTrue(level.getBlockState(memory).getValue(LichSealBlock.CHARGES) == 3,
                "Clicking a crownless fake portrait must not advance the Memory Seal");
        for (BlockPos truth : truthEasels) {
            helper.assertTrue(use(level, player, truth), "Clicking crowned truth easel must solve it: " + truth);
        }
        helper.assertTrue(level.getBlockState(memory).getValue(LichSealBlock.LIT),
                "Solving all 3 crowned truth portraits must sever the Memory Seal");
        helper.assertTrue(LichSealBlock.severedAt(level, crown) == LichSealBlock.MEMORY,
                "Severed bits must register only MEMORY after Trial 1");

        // --- Trial 2 (Cyan Ward): combat-deflected or prism-routed puzzle orbs shatter 3 ward plates ---
        helper.assertTrue(!use(level, player, ward), "Clicking shielded Ward Seal directly must not sever it");
        for (int hit = 0; hit < 3; hit++) {
            Vec3 spawn = Vec3.atCenterOf(ward).add(3.0, 0.3, 0.0);
            LichCrownOrb orb = LichCrownOrb.spawnPuzzleOrb(level, spawn, new Vec3(-1, 0, 0));
            level.addFreshEntity(orb);
            for (int tick = 0; tick < 20 && orb.isAlive(); tick++) {
                orb.tick();
            }
        }
        helper.assertTrue(level.getBlockState(ward).getValue(LichSealBlock.LIT),
                "Three puzzle orb strikes must shatter all 3 ward plates and sever the Ward Seal");
        helper.assertTrue(LichSealBlock.severedAt(level, crown) == (LichSealBlock.MEMORY | LichSealBlock.WARD),
                "Severed bits must now contain MEMORY | WARD");

        // --- Trial 3 (Crimson Drain): alembic quench + tether minion clear + 3-vessel Lights-Out ---
        helper.assertTrue(!use(level, player, drain), "Clicking brimming Drain Seal directly must not sever it");
        // Feed 1: Apothecary Alembic
        helper.assertTrue(use(level, player, alembicValve) && level.getBlockState(alembicValve).getValue(SoulValveBlock.DONE),
                "Quenching the Apothecary Alembic must sever Feed 1");
        helper.assertTrue(level.getBlockState(drain).getValue(LichSealBlock.CHARGES) == 2,
                "Drain Seal must drop from 3 to 2 after Apothecary Alembic");
        // Feed 2: Sanctuary Tether Minions
        use(level, player, tetherValve);
        List<LichMinion> minions = level.getEntitiesOfClass(LichMinion.class, new AABB(tetherValve).inflate(14.0));
        helper.assertTrue(minions.size() >= 2, "Activating tether valve must summon 2 LichMinions; got " + minions.size());
        use(level, player, tetherValve);
        helper.assertTrue(!level.getBlockState(tetherValve).getValue(SoulValveBlock.DONE),
                "Tether valve must stay locked while tethered minions are still alive");
        for (LichMinion m : minions) m.discard();
        helper.assertTrue(use(level, player, tetherValve) && level.getBlockState(tetherValve).getValue(SoulValveBlock.DONE),
                "Tether valve must drain once its minions are slain");
        helper.assertTrue(level.getBlockState(drain).getValue(LichSealBlock.CHARGES) == 1,
                "Drain Seal must drop from 2 to 1 after Tether feed");
        // Feed 3: Coupled 3-Vessel Lights-Out (starting 0,2,0 -> clicking all 3 once empties all 3!)
        for (BlockPos v : coupledValves) {
            use(level, player, v);
        }
        helper.assertTrue(level.getBlockState(drain).getValue(LichSealBlock.LIT),
                "Emptying all 3 coupled choir vessels must sever the Crimson Drain Seal");
        helper.assertTrue(LichSealBlock.severedAt(level, crown) == LichSealBlock.ALL,
                "All three severed trials must register LichSealBlock.ALL from the crown column");

        // Verify WonderlandLich picks up all three penalties cleanly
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
        helper.assertTrue(boss.getShieldStrength() == LichCombat.INITIAL_SHIELDS - 2,
                "Breaking the ward must remove two starting shields, got " + boss.getShieldStrength());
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

    // Only flat moves and stair transitions: no jumping onto furniture, mining or flying.
    private static Set<BlockPos> walkableFloor(ServerLevel level, BlockPos start, BoundingBox bounds, int top) {
        Set<BlockPos> floor = new HashSet<>();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        queue.add(start);
        while (!queue.isEmpty()) {
            BlockPos p = queue.removeFirst();
            if (p.getY() < start.getY() || p.getY() > top || !bounds.isInside(p) || floor.contains(p)) continue;
            if (!level.isEmptyBlock(p) || !level.isEmptyBlock(p.above())) continue;
            BlockState base = level.getBlockState(p.below());
            if (!(base.getBlock() instanceof StairBlock) && !base.isFaceSturdy(level, p.below(), Direction.UP)) continue;
            floor.add(p);
            for (Direction direction : Direction.Plane.HORIZONTAL) {
                BlockPos next = p.relative(direction);
                queue.add(next);
                if (level.getBlockState(next).getBlock() instanceof StairBlock && level.isEmptyBlock(p.above(2))) {
                    queue.add(next.above());
                }
                if (base.getBlock() instanceof StairBlock && level.isEmptyBlock(next.above())) queue.add(next.below());
            }
        }
        return floor;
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
