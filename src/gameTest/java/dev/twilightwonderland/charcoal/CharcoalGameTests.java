package dev.twilightwonderland.charcoal;

import com.mojang.authlib.GameProfile;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.companion.CompanionVessel;
import dev.twilightwonderland.companion.SevenCursesWatch;
import dev.twilightwonderland.item.AliceArmorEffects;
import dev.twilightwonderland.item.AliceArmorRewards;
import dev.twilightwonderland.item.WonderlandItems;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import top.theillusivec4.curios.api.CuriosApi;

import java.util.UUID;

@GameTestHolder(TwilightWonderland.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CharcoalGameTests {
    private static final class Artist extends ServerPlayer implements AutoCloseable {
        Artist(ServerLevel level) {
            super(level.getServer(), level, new GameProfile(UUID.randomUUID(), "CharcoalTest"));
            connection = new ServerGamePacketListenerImpl(level.getServer(), new Connection(PacketFlow.SERVERBOUND), this) {
                @Override public void send(Packet<?> packet) {}
                @Override public void disconnect(Component reason) {}
            };
        }

        void watch(boolean present) {
            var slots = CuriosApi.getCuriosInventory(this).resolve().orElseThrow()
                    .getStacksHandler(SevenCursesWatch.SLOT_CHARM).orElseThrow().getStacks();
            slots.setStackInSlot(0, present ? new ItemStack(WonderlandItems.RABBIT_CHARM.get()) : ItemStack.EMPTY);
            slots.setStackInSlot(1, new ItemStack(WonderlandItems.ALICE_DREAM_CHARM.get()));
            CompanionVessel.record(this).setProgressMask(0x3F);
        }

        void takeHit() {
            // A freshly constructed ServerPlayer has spawn protection before Player.actuallyHurt.
            super.actuallyHurt(damageSources().generic(), 1);
        }

        IronGolem setup(GameTestHelper helper) {
            Vec3 start = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(2, 3, 1)));
            moveTo(start.x, start.y, start.z, 0, 0);
            setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(WonderlandItems.PAINTER_CHARCOAL.get()));
            getAttribute(Attributes.MAX_HEALTH).setBaseValue(21);
            setHealth(9);
            watch(true);
            SevenCursesWatch.tick(this);
            var target = EntityType.IRON_GOLEM.create(level());
            target.setNoAi(true);
            target.setPos(start.add(0, 0, 4));
            serverLevel().addFreshEntity(target);
            return target;
        }

        boolean draw() {
            return getMainHandItem().use(level(), this, InteractionHand.MAIN_HAND).getResult().consumesAction();
        }

        void release(int ticks) {
            for (int i = 0; i < ticks && isUsingItem(); i++) updateUsingItem(getUseItem());
            releaseUsingItem();
        }

        @Override public void close() {
            stopUsingItem();
            AliceArmorEffects.forgetState(this);
            CompanionVessel.forgetRecord(this);
        }
    }

    @GameTest(template = "empty", batch = "charcoal")
    public static void lockUsesReleasePoolAndSkipsOnlyAlice(GameTestHelper helper) {
        try (Artist player = new Artist(helper.getLevel())) {
            var target = player.setup(helper);
            player.setItemSlot(EquipmentSlot.HEAD, new ItemStack(WonderlandItems.ALICE_RIBBON.get()));
            player.setItemSlot(EquipmentSlot.CHEST, new ItemStack(WonderlandItems.ALICE_DRESS.get()));
            player.setItemSlot(EquipmentSlot.LEGS, new ItemStack(WonderlandItems.ALICE_SKIRT.get()));
            player.setItemSlot(EquipmentSlot.FEET, new ItemStack(WonderlandItems.ALICE_SHOES.get()));
            helper.assertTrue(player.draw(), "Expected an unobstructed lock");
            player.setYRot(180);
            SevenCursesWatch.refillWatch(player, 12);
            player.setAbsorptionAmount(24); // 20 violet + 4 unrelated yellow; only violet pays.
            target.setPos(target.position().add(1, 0, 0));
            player.release(30);
            helper.assertTrue(target.getHealth() == 80 && SevenCursesWatch.basePool(player) == 17
                            && player.getAbsorptionAmount() == 21,
                    "Deal 20 once, pay 15% of violet only and keep all four yellow hearts");
            helper.assertTrue(player.getPersistentData().getBoolean("TWCharcoalUsed"), "Missing memory signal");
            target.invulnerableTime = 0;
            target.hurt(player.damageSources().playerAttack(player), 2);
            helper.assertTrue(target.getHealth() == 46.5F, "Ordinary attack still uses all 21 ordinary HP at 1.5x");
            target.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "charcoal")
    public static void invalidReleaseIsFreeButDefenseIsNot(GameTestHelper helper) {
        try (Artist player = new Artist(helper.getLevel())) {
            var target = player.setup(helper);
            player.watch(false);
            helper.assertFalse(player.draw(), "Emergency absorption alone cannot authorize use");
            player.watch(true);
            helper.assertTrue(player.draw(), "Can start");
            player.release(9);
            helper.assertTrue(player.draw(), "Can restart after short draw");
            player.watch(false);
            player.release(10);
            player.watch(true);
            helper.assertTrue(player.draw(), "Re-equipped");
            Vec3 start = target.position();
            target.setPos(player.position().add(0, 0, 25));
            player.release(10);
            target.setPos(start);
            helper.assertTrue(player.draw(), "Back in range");
            var wall = player.blockPosition().offset(0, 2, 2);
            var level = helper.getLevel();
            var previous = level.getBlockState(wall);
            try {
                level.setBlockAndUpdate(wall, Blocks.STONE.defaultBlockState());
                player.release(10);
                helper.assertFalse(player.draw(), "Cannot lock through cover");
            } finally {
                level.setBlockAndUpdate(wall, previous);
            }
            helper.assertTrue(player.getAbsorptionAmount() == 8 && target.getHealth() == 100
                    && !player.getPersistentData().getBoolean("TWCharcoalUsed"), "Invalid releases must not commit");
            target.setInvulnerable(true);
            helper.assertTrue(player.draw(), "Invulnerability is a defense, not a targeting exclusion");
            player.release(10);
            helper.assertTrue(player.getAbsorptionAmount() == 4 && target.getHealth() == 100
                    && player.getPersistentData().getBoolean("TWCharcoalUsed"), "Refused hit still costs half");
            target.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "charcoal")
    public static void onlyActualDamageBreaksTheLine(GameTestHelper helper) {
        try (Artist player = new Artist(helper.getLevel())) {
            var target = player.setup(helper);
            helper.assertTrue(player.draw(), "Expected lock");
            float health = player.getHealth();
            player.setInvulnerable(true);
            player.hurt(player.damageSources().generic(), 1);
            helper.assertTrue(player.isUsingItem(), "Refused hit cannot interrupt");
            player.setInvulnerable(false);
            player.takeHit();
            helper.assertTrue(!player.isUsingItem() && player.getAbsorptionAmount() < 8 && player.getHealth() == health,
                    "Fully absorbed damage interrupts; using=" + player.isUsingItem() + ", absorption="
                            + player.getAbsorptionAmount() + ", health=" + player.getHealth() + " vs " + health);
            player.release(30);
            helper.assertTrue(target.getHealth() == 100 && !player.getPersistentData().getBoolean("TWCharcoalUsed"),
                    "Late release must not revive an interrupted lock");
            target.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "charcoal")
    public static void discoveryAndMilestoneShareOnePersonalClaim(GameTestHelper helper) {
        var level = helper.getLevel();
        var milestone = level.getServer().getAdvancements().getAdvancement(
                ResourceLocation.fromNamespaceAndPath(TwilightWonderland.MOD_ID, "progress_lich"));
        try (Artist early = new Artist(level); Artist late = new Artist(level)) {
            var item = WonderlandItems.PAINTER_CHARCOAL.get();
            helper.assertTrue(CharcoalReward.grant(early, true) && early.getInventory().countItem(item) == 1,
                    "First visitor can learn early");
            early.getInventory().clearContent();
            for (var player : new Artist[]{early, late}) {
                player.getAdvancements().award(milestone, "defeated");
                AliceArmorRewards.onLogin(new PlayerEvent.PlayerLoggedInEvent(player));
                helper.assertFalse(CharcoalReward.grant(player, true), "Revisiting cannot duplicate a claim");
            }
            helper.assertTrue(early.getInventory().countItem(item) == 0 && late.getInventory().countItem(item) == 1,
                    "Only the player who missed the study receives a copy");
        }
        helper.succeed();
    }
}
