package dev.twilightwonderland.grapple;

import com.mojang.authlib.GameProfile;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.item.WonderlandItems;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.List;
import java.util.UUID;

import static dev.twilightwonderland.grapple.GrappleManager.Phase.*;
import static net.minecraft.world.InteractionHand.MAIN_HAND;

@GameTestHolder(TwilightWonderland.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MovingPinGameTests {
    private static final List<String> SAMPLE = List.of("minecraft:wither", "twilightforest:lich", "twilightforest:naga",
            "twilightforest:hydra", "twilight_wonderland:wonderland_naga", "twilight_wonderland:wonderland_lich",
            "twilight_wonderland:dealer_boss", "cataclysm:ender_guardian", "cataclysm:ignis", "cataclysm:the_leviathan",
            "cataclysm:the_harbinger", "cataclysm:ancient_remnant", "cataclysm:maledictus", "irons_spellbooks:dead_king",
            "goety:apostle", "goety:ender_keeper", "goety:vizier", "alexscaves:forsaken", "eeeabsmobs:nameless_guardian",
            "eeeabsmobs:realm_warden", "traveloptics:the_nightwarden", "traveloptics:zaevorath");
    private static final List<String> CONTROLS = List.of("minecraft:villager", "minecraft:cow",
            "twilight_wonderland:mad_hatter", "minecraft:ender_dragon", "alexscaves:atlatitan");

    @GameTest(template = "empty", batch = "pursuit", timeoutTicks = 1000)
    public static void movingTargets(GameTestHelper h) {
        var level = h.getLevel();
        var player = new ServerPlayer(level.getServer(), level, new GameProfile(UUID.randomUUID(), "PinProbe"));
        player.connection = new ServerGamePacketListenerImpl(level.getServer(), new Connection(PacketFlow.SERVERBOUND), player);
        var hook = new ItemStack(WonderlandItems.HATTER_GRAPPLE_HOOK.get());
        HatterGrappleHookItem.setMode(hook, GrappleMode.SEAT_ANCHOR);
        player.setItemInHand(MAIN_HAND, hook);
        var origin = h.absolutePos(new BlockPos(4, 4, 4));
        var p = new Vec3(origin.getX() + .5, 248, origin.getZ() + .5);
        var keys = java.util.stream.Stream.concat(SAMPLE.stream(), CONTROLS.stream())
                .filter(key -> ModList.get().isLoaded(key.split(":")[0])).toList();
        class Trial {
            int n;
            Mob target;
            String key;
            Vec3 start;
            boolean latched;
            boolean done;
            void run(int tick) {
                if (tick == 0) {
                    key = keys.get(n++);
                    var id = ResourceLocation.parse(key);
                    var type = ForgeRegistries.ENTITY_TYPES.getValue(id);
                    h.assertTrue(type != null && id.equals(ForgeRegistries.ENTITY_TYPES.getKey(type)), key);
                    target = (Mob)type.create(level);
                    target.moveTo(p.x, p.y, p.z, 180, 0);
                    target.setNoGravity(true);
                    target.setNoAi(true);
                    h.assertTrue(level.addFreshEntity(target), key + " spawn");
                    start = p.add(0, 0, -15);
                    player.moveTo(start.x, start.y, start.z, 0, 0);
                    player.setDeltaMovement(Vec3.ZERO);
                    latched = done = false;
                    return;
                }
                var state = GrappleManager.stateFor(player.getUUID());
                if (tick == 5) {
                    var eye = player.getEyePosition();
                    var diff = target.getBoundingBox().getCenter().subtract(eye);
                    player.setXRot((float)-Math.toDegrees(Math.atan2(diff.y, diff.horizontalDistance())));
                    var hp = target.getHealth();
                    var vel = target.getDeltaMovement();
                    var block = BlockPos.containing(eye.add(diff.scale(.27)));
                    level.setBlockAndUpdate(block, Blocks.STONE.defaultBlockState());
                    GrappleManager.handleFireOrInteract(player, MAIN_HAND, false, false);
                    h.assertFalse(state.phase.boss(), key + " through wall");
                    GrappleManager.forceDetach(player, true);
                    level.removeBlock(block, false);
                    GrappleManager.handleFireOrInteract(player, MAIN_HAND, false, false);
                    latched = state.phase == BOSS_PINNED;
                    h.assertTrue(hp == target.getHealth() && vel.equals(target.getDeltaMovement()), key + " affected target");
                    if (CONTROLS.contains(key)) h.assertFalse(latched, key + " not eligible");
                    else h.assertTrue(latched, key + " not latched");
                }
                if (latched && !done && tick >= 6 && tick < 32) {
                    target.move(MoverType.SELF, new Vec3(.13, 0, 0));
                    if (tick == 10) {
                        h.assertTrue(state.phase == BOSS_PINNED && player.getDeltaMovement().equals(Vec3.ZERO),
                                key + " automatic chase");
                        GrappleManager.handleFireOrInteract(player, MAIN_HAND, false, false, 1);
                    }
                    GrappleManager.tick(player);
                    if (state.phase == BOSS_CHASING) {
                        var velocity = player.getDeltaMovement();
                        h.assertTrue(velocity.length() <= 1.161, key + " unbounded chase");
                        player.move(MoverType.SELF, velocity);
                    }
                    if (state.phase == IDLE) done = true;
                }
                if (tick == 32) {
                    System.out.println("TEA_PIN " + key + " attached=" + latched + " ended=" + done +
                            " travel=" + player.position().subtract(start) + " moved=" + target.position().subtract(p).length());
                    if (latched && !target.isMultipartEntity()) {
                        h.assertTrue(done && player.position().distanceTo(start) > 5, key + " failed pursuit");
                        h.assertFalse(player.getBoundingBox().intersects(target.getBoundingBox()), key + " overlap");
                    }
                    target.discard();
                    GrappleManager.onLogout(new PlayerEvent.PlayerLoggedOutEvent(player));
                }
            }
        }
        var trial = new Trial();
        for (int i = 0; i < keys.size() * 33; i++) {
            int age = i % 33;
            h.runAfterDelay(i + 1, () -> trial.run(age));
        }
        h.runAfterDelay(keys.size() * 33 + 2, h::succeed);
    }
}
