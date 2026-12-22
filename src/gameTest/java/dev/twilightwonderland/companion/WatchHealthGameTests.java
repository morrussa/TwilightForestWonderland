package dev.twilightwonderland.companion;

import com.mojang.authlib.GameProfile;
import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.item.AliceArmorEffects;
import dev.twilightwonderland.item.ArmorSetEffects;
import dev.twilightwonderland.item.WonderlandItems;
import dev.twilightwonderland.lake.DrownedLocketItem;
import dev.twilightwonderland.lake.WonderlandLakeContent;
import dev.twilightwonderland.relic.RabbitRelics;
import dev.twilightwonderland.scale.PlayerScaleSystem;
import dev.twilightwonderland.sen.PlayerSen;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingHealEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import top.theillusivec4.curios.api.CuriosApi;

import java.util.UUID;

@GameTestHolder(TwilightWonderland.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WatchHealthGameTests {
    private static final class Wearer extends ServerPlayer implements AutoCloseable {
        private final GameTestHelper helper;

        Wearer(GameTestHelper helper) {
            super(helper.getLevel().getServer(), helper.getLevel(), new GameProfile(UUID.randomUUID(), "WatchHealth"));
            this.helper = helper;
            connection = new ServerGamePacketListenerImpl(server, new Connection(PacketFlow.SERVERBOUND), this) {
                @Override public void send(Packet<?> packet) {}
                @Override public void disconnect(Component reason) {}
            };
        }

        void equip(String slot, ItemStack stack) {
            CuriosApi.getCuriosInventory(this).resolve().orElseThrow()
                    .getStacksHandler(slot).orElseThrow().getStacks().setStackInSlot(0, stack);
        }

        void activate() {
            equip("charm", WonderlandItems.RABBIT_CHARM.get().getDefaultInstance());
            CompanionVessel.record(this).setProgressMask(SevenCursesWatch.Stage.NAGA.bit());
            SevenCursesWatch.tick(this);
        }

        void hit(float amount) {
            // Skip only the fresh ServerPlayer's spawn protection, not Forge's damage pipeline.
            super.actuallyHurt(damageSources().magic(), amount);
        }

        void check(float actual, float expected, String where) {
            helper.assertTrue(Math.abs(actual - expected) < 0.001F,
                    where + ": expected " + expected + ", got " + actual);
        }

        void balances(float violet, float temporary) {
            check(getHealth(), 1, "red");
            check(SevenCursesWatch.basePool(this), violet, "violet");
            check(SevenCursesWatch.temporaryAbsorptionPool(this), temporary, "temporary");
            check(getAbsorptionAmount(), violet + temporary, "vanilla total");
        }

        @Override public void close() {
            AliceArmorEffects.forgetState(this);
            CompanionVessel.forgetRecord(this);
            discard();
        }
    }

    @GameTest(template = "empty", batch = "watch_health")
    public static void senChangesDamageNotCapacityOrHealing(GameTestHelper helper) {
        try (Wearer p = new Wearer(helper)) {
            p.activate();
            p.balances(19, 0);
            int[] sen = {100, 75, 50, 25};
            int[] loss = {9, 7, 4, 1};
            for (int i = 0; i < sen.length; i++) {
                PlayerSen.set(p, sen[i]);
                p.hit(10);
                p.balances(19 - loss[i], 0);
                p.heal(loss[i]);
                p.balances(19, 0);
            }
            p.setAbsorptionAmount(21);
            p.hit(30); // SEN 25: 3 damage, first 2 from yellow then 1 from violet.
            p.balances(18, 0);
            p.setAbsorptionAmount(0);
            p.setAbsorptionAmount(6);
            p.balances(0, 6);
            helper.assertFalse(RabbitRelics.spend(p, 2), "External absorption cannot pay a violet-only cost");
            p.heal(2);
            p.balances(2, 6);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "watch_health")
    public static void rabbitBodyKeepsOneReserveAndNoEmergencyLoan(GameTestHelper helper) {
        try (Wearer p = new Wearer(helper)) {
            p.activate();
            var tick = new TickEvent.PlayerTickEvent(TickEvent.Phase.END, p);
            RuleFortyTwo.tick(tick);
            CompanionVessel.record(p).setEmbodiedAsRabbit(true);
            p.equip("charm", ItemStack.EMPTY);
            PlayerSen.set(p, 25);
            p.hit(10);
            for (int i = 0; i < 12; i++) {
                SevenCursesWatch.tick(p);
                RuleFortyTwo.tick(tick);
            }
            p.balances(18, 0);
            p.equip("charm", WonderlandItems.RABBIT_CHARM.get().getDefaultInstance());
            SevenCursesWatch.tick(p);
            p.hit(10);
            p.balances(17, 0);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "watch_health")
    public static void woundedConversionRespectsPanelScaleSliceAndShatter(GameTestHelper helper) {
        try (Wearer p = new Wearer(helper)) {
            var max = p.getAttribute(Attributes.MAX_HEALTH);
            max.addTransientModifier(new AttributeModifier("Other mod", 4, AttributeModifier.Operation.ADDITION));
            p.setHealth(13.5F);
            p.setAbsorptionAmount(3);
            p.activate();
            p.balances(12.5F, 3);
            max.addTransientModifier(new AttributeModifier(SevenCursesWatch.WATCH_ONE_HP_MOD_ID,
                    "Curios clamp", -1, AttributeModifier.Operation.MULTIPLY_TOTAL));
            PlayerScaleSystem.applyScaleAndAttributes(p, 1);
            p.heal(100);
            p.balances(35, 3); // (20 + 4) x 1.5 - 1
            PlayerScaleSystem.applyScaleAndAttributes(p, 0);
            SevenCursesWatch.tick(p);
            p.balances(23, 3);
            String slice = "twilight_wonderland:extra_slice";
            p.getPersistentData().putLong(slice, p.level().getGameTime() + 600);
            SevenCursesWatch.refillWatch(p, 8);
            p.balances(31, 3);
            p.getPersistentData().remove(slice);
            SevenCursesWatch.tick(p);
            p.balances(23, 3);
            helper.assertTrue(RabbitRelics.spend(p, 6), "Expected 6 violet HP");
            CompanionVessel.shatterWatchIntoFuture(p, false);
            p.check(p.getMaxHealth(), 24, "external attribute survived shatter");
            p.check(p.getHealth(), 18, "red restored after clamp removal");
            p.check(p.getAbsorptionAmount(), 3, "external hearts survived shatter");
            p.hit(4);
            p.check(p.getHealth(), 17, "rewind suspends SEN reduction");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "watch_health")
    public static void armorLocketAndGoldenAppleHaveIndependentBalances(GameTestHelper helper) {
        try (Wearer p = new Wearer(helper)) {
            p.activate();
            PlayerSen.set(p, 25);
            p.setItemSlot(EquipmentSlot.HEAD, WonderlandItems.ALICE_RIBBON.get().getDefaultInstance());
            p.equip(PlayerScaleSystem.SLOT_NECKLACE, WonderlandLakeContent.DROWNED_LOCKET.get().getDefaultInstance());
            AliceArmorEffects.onWonderlandConsumableUsed(p);
            DrownedLocketItem.onConsumableUsed(p);
            DrownedLocketItem.onConsumableUsed(p);
            p.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, 400));
            p.setAbsorptionAmount(p.getAbsorptionAmount() + 5);
            p.balances(19, 14);
            p.hit(30);
            p.balances(19, 11);
            DrownedLocketItem.onConsumableUsed(p);
            p.balances(19, 13); // External hearts cannot hide a spent locket.
            p.hit(60); // 4 locket + 2 apple
            p.removeEffect(MobEffects.ABSORPTION);
            p.balances(19, 5);
            p.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, 400));
            p.hit(40);
            p.removeEffect(MobEffects.ABSORPTION);
            p.balances(19, 5);
            p.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, 200));
            p.hit(20);
            p.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, 400, 1));
            p.balances(19, 13);
            p.removeEffect(MobEffects.ABSORPTION);
            p.balances(19, 5);
            AliceArmorEffects.onWonderlandConsumableUsed(p);
            p.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
            ArmorSetEffects.tick(p);
            p.balances(19, 5);
        }
        helper.succeed();
    }

    public static final class HealProbe {
        private final ServerPlayer owner;
        private int calls;

        HealProbe(ServerPlayer owner) { this.owner = owner; }

        @SubscribeEvent
        public void heal(LivingHealEvent event) {
            if (event.getEntity() != owner) return;
            if (++calls == 1) event.setCanceled(true);
            else event.setAmount(event.getAmount() * 0.5F);
        }
    }

    @GameTest(template = "empty", batch = "watch_health")
    public static void forgeHealingAndFoodUseOneVanillaTimer(GameTestHelper helper) {
        try (Wearer p = new Wearer(helper)) {
            p.activate();
            SevenCursesWatch.spendBasePool(p, 5);
            p.setHealth(0.5F);
            var probe = new HealProbe(p);
            MinecraftForge.EVENT_BUS.register(probe);
            try {
                p.heal(4);
                p.check(p.getHealth(), 0.5F, "canceled red heal");
                p.check(SevenCursesWatch.basePool(p), 14, "canceled violet heal");
                p.heal(4);
                p.balances(15.5F, 0); // Accepted 2: 0.5 red, 1.5 violet.
            } finally {
                MinecraftForge.EVENT_BUS.unregister(probe);
            }
            p.getFoodData().setFoodLevel(20);
            p.getFoodData().setSaturation(6);
            for (int i = 0; i < 10; i++) {
                p.getFoodData().tick(p);
                SevenCursesWatch.tick(p);
            }
            p.balances(16.5F, 0);
            p.check(p.getFoodData().getExhaustionLevel(), 6, "single vanilla regen charge");
            p.heal(99);
            helper.assertFalse(p.isHurt(), "Full watch must stop natural regen");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "watch_health")
    public static void savedVioletHeartsAreNeverGrantedTwice(GameTestHelper helper) {
        try (Wearer p = new Wearer(helper); Wearer loaded = new Wearer(helper);
             Wearer end = new Wearer(helper); Wearer respawn = new Wearer(helper)) {
            p.activate();
            SevenCursesWatch.spendBasePool(p, 7.5F);
            p.setAbsorptionAmount(14.5F);
            var saved = p.saveWithoutId(new CompoundTag());
            var vessel = saved.getCompound("ForgeData").getCompound(TwilightWonderland.MOD_ID)
                    .getCompound(CompanionVessel.VESSEL_TAG);
            vessel.putFloat("WatchTempHp", vessel.getFloat("WatchBaseHp"));
            vessel.remove("WatchBaseHp");
            loaded.load(saved);
            SevenCursesWatch.tick(loaded);
            loaded.balances(11.5F, 3);

            end.setHealth(1);
            MinecraftForge.EVENT_BUS.post(new PlayerEvent.Clone(end, loaded, false));
            SevenCursesWatch.onRespawn(new PlayerEvent.PlayerRespawnEvent(end, true));
            end.activate();
            end.balances(11.5F, 3);
            MinecraftForge.EVENT_BUS.post(new PlayerEvent.Clone(respawn, end, true));
            SevenCursesWatch.onRespawn(new PlayerEvent.PlayerRespawnEvent(respawn, false));
            respawn.activate();
            respawn.balances(19, 0);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "watch_health")
    public static void ruleLoanDoesNotPayForUnequippingOrExpiry(GameTestHelper helper) {
        try (Wearer p = new Wearer(helper)) {
            p.activate();
            var tick = new TickEvent.PlayerTickEvent(TickEvent.Phase.END, p);
            RuleFortyTwo.tick(tick);
            p.equip("charm", ItemStack.EMPTY);
            SevenCursesWatch.tick(p);
            p.check(p.getHealth(), 20, "unequipped red HP");
            p.setAbsorptionAmount(5);
            p.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, 400));
            for (int t = 0; t < 10; t++) RuleFortyTwo.tick(tick);
            p.hit(7);
            p.check(RuleFortyTwo.ordinary(p), 9, "loan absorbs ordinary damage");
            p.removeEffect(MobEffects.ABSORPTION);
            p.check(RuleFortyTwo.ordinary(p), 5, "expiry removes apple, not loan");
            p.equip("charm", WonderlandItems.RABBIT_CHARM.get().getDefaultInstance());
            RuleFortyTwo.tick(tick);
            SevenCursesWatch.tick(p);
            p.balances(19, 5);
        }
        helper.succeed();
    }
}
