package dev.twilightwonderland;

import com.mojang.authlib.GameProfile;
import dev.twilightwonderland.companion.CompanionVessel;
import dev.twilightwonderland.companion.SevenCursesWatch;
import dev.twilightwonderland.config.WonderlandConfig;
import dev.twilightwonderland.item.AliceArmorEffects;
import dev.twilightwonderland.item.AliceArmorRewards;
import dev.twilightwonderland.item.ArmorSet;
import dev.twilightwonderland.item.ArmorSetEffects;
import dev.twilightwonderland.item.WonderlandItems;
import net.minecraft.advancements.Advancement;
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
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.registries.ForgeRegistries;
import top.theillusivec4.curios.api.CuriosApi;
import twilightforest.init.TFDamageTypes;
import twilightforest.init.TFItems;
import twilightforest.world.registration.TFGenerationSettings;

import java.util.UUID;

@GameTestHolder(TwilightWonderland.MOD_ID)
@PrefixGameTestTemplate(false)
public final class ArmorSetGameTests {
    @GameTest(template = "empty")
    public static void aliceRewardsUseIndividualProgressAndCanCatchUp(GameTestHelper helper) {
        ServerLevel overworld = helper.getLevel();
        ServerLevel forest = overworld.getServer().getLevel(WonderlandLevels.KEY);
        ArmorPlayer first = new ArmorPlayer(overworld);
        ArmorPlayer second = new ArmorPlayer(overworld);
        Item ribbon = WonderlandItems.ALICE_RIBBON.get();
        Item shoes = WonderlandItems.ALICE_SHOES.get();
        Item skirt = WonderlandItems.ALICE_SKIRT.get();
        Item dress = WonderlandItems.ALICE_DRESS.get();

        AliceArmorRewards.onLogin(new PlayerEvent.PlayerLoggedInEvent(first));
        helper.assertTrue(count(first, ribbon) == 0, "An Overworld login must not grant the starter reward");
        enterForest(first, overworld.getServer().getLevel(TFGenerationSettings.DIMENSION_KEY));
        complete(helper, first, "twilightforest", "progress_naga");
        helper.assertTrue(count(first, ribbon) == 0 && count(first, shoes) == 0, "Stock Twilight Forest does not grant Wonderland rewards");
        enterForest(first, forest);
        helper.assertTrue(count(first, ribbon) == 1 && count(first, shoes) == 0, "Entry grants just the ribbon even after a stock Naga clear");
        complete(helper, first, "progress_naga");
        helper.assertTrue(count(first, shoes) == 0, "The Naga no longer grants the shoes");
        complete(helper, first, "progress_lich");
        helper.assertTrue(count(first, skirt) == 1 && count(first, shoes) == 0 && count(first, dress) == 0,
                "Lich grants the skirt");
        complete(helper, first, "progress_labyrinth");
        complete(helper, first, "progress_knights");
        complete(helper, first, "progress_yeti");
        helper.assertTrue(count(first, dress) == 0, "Later branches do not grant the reserved dress");
        AliceArmorRewards.onLogin(new PlayerEvent.PlayerLoggedInEvent(first));
        helper.assertTrue(count(first, ribbon) == 1 && count(first, shoes) == 0 && count(first, skirt) == 1
                && count(first, dress) == 0, "Login grants no duplicate rewards or dress");
        helper.assertTrue(count(second, shoes) == 0 && count(second, skirt) == 0, "Rewards are personal");

        complete(helper, second, "progress_naga");
        complete(helper, second, "progress_lich");
        complete(helper, second, "progress_knights");
        first.getInventory().clearContent();
        enterForest(first, forest);
        helper.assertTrue(count(first, ribbon) == 0 && count(first, shoes) == 0 && count(first, skirt) == 0
                && count(first, dress) == 0, "Claim markers survive reentry");
        ItemStack oldShoes = new ItemStack(shoes);
        oldShoes.setDamageValue(12);
        second.setItemSlot(EquipmentSlot.FEET, oldShoes);
        enterForest(second, forest);
        helper.assertTrue(count(second, ribbon) == 1 && count(second, shoes) == 1
                && count(second, skirt) == 1 && count(second, dress) == 0,
                "Catch up only on released pieces and keep the single pre-equipped pair of shoes");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aliceFullSetAddsLiveAbsorptionToEachEligibleHit(GameTestHelper helper) {
        ArmorPlayer player = new ArmorPlayer(helper.getLevel());
        equip(player, ArmorSet.ALICE);
        LivingEntity target = helper.spawn(EntityType.IRON_GOLEM, new BlockPos(2, 2, 2));
        player.setAbsorptionAmount(11.5F);
        hit(helper, target, player.damageSources().playerAttack(player), 13.5F);
        player.setAbsorptionAmount(3.75F);
        Arrow arrow = new Arrow(helper.getLevel(), player);
        hit(helper, target, player.damageSources().arrow(arrow, player), 5.75F);
        hit(helper, target, player.damageSources().playerAttack(player), 5.75F);
        hit(helper, target, player.damageSources().thorns(player), 2.0F);
        near(helper, player.getAbsorptionAmount(), 3.75F, "Strikes do not spend absorption");
        player.setItemSlot(EquipmentSlot.FEET, ItemStack.EMPTY);
        hit(helper, target, player.damageSources().playerAttack(player), 2.0F);
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 180)
    public static void aliceBarrierTracksAbsorbedHitsAndRegeneratesByPair(GameTestHelper helper) {
        ArmorPlayer player = new ArmorPlayer(helper.getLevel());
        player.setItemSlot(EquipmentSlot.HEAD, new ItemStack(WonderlandItems.ALICE_RIBBON.get()));
        player.setItemSlot(EquipmentSlot.FEET, new ItemStack(WonderlandItems.ALICE_SHOES.get()));
        ArmorSetEffects.tick(player);
        for (int i = 0; i < 3; i++) AliceArmorEffects.onWonderlandConsumableUsed(player);
        near(helper, player.getAbsorptionAmount(), 3.0F, "The early pair has a 3 HP barrier");
        player.setAbsorptionAmount(7.0F); // 3 from Alice, 4 from another source.
        player.acceptDamage(player.damageSources().magic(), 2.0F);
        near(helper, player.getAbsorptionAmount(), 5.0F, "A fully absorbed hit still spends the barrier");
        helper.runAfterDelay(139, () -> {
            ArmorSetEffects.tick(player);
            near(helper, player.getAbsorptionAmount(), 5.0F, "No recovery until the player is out of combat");
        });
        helper.runAfterDelay(140, () -> {
            ArmorSetEffects.tick(player);
            near(helper, player.getAbsorptionAmount(), 7.0F, "The pair restores 2 points in a pulse");
            player.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
            player.setItemSlot(EquipmentSlot.FEET, ItemStack.EMPTY);
            ArmorSetEffects.tick(player);
            near(helper, player.getAbsorptionAmount(), 4.0F, "Taking the set off leaves unrelated absorption");
            AliceArmorEffects.forgetState(player);
            helper.succeed();
        });
    }

    @GameTest(template = "empty")
    public static void aliceBarrierAndWatchConversionCoexist(GameTestHelper helper) {
        ArmorPlayer player = new ArmorPlayer(helper.getLevel());
        equip(player, ArmorSet.ALICE);
        AliceArmorEffects.onWonderlandConsumableUsed(player);
        helper.assertTrue(SevenCursesWatch.tryForceEquip(player, new ItemStack(WonderlandItems.RABBIT_CHARM.get())),
                "The Watch equips in the fixture");
        var record = CompanionVessel.record(player);
        record.setProgressMask(SevenCursesWatch.Stage.NAGA.bit());
        CompanionVessel.commitChanges(player);
        SevenCursesWatch.tick(player);
        ArmorSetEffects.tick(player);
        near(helper, player.getHealth(), 1.0F, "Watch still sets health to 1");
        near(helper, player.getAbsorptionAmount(), 20.0F, "Watch adds 19 HP to the existing Alice barrier");
        SevenCursesWatch.restoreFromOneHpMode(player, record, false);
        near(helper, player.getAbsorptionAmount(), 1.0F, "Restoring health mode removes only Watch absorption");
        AliceArmorEffects.forgetState(player);
        CompanionVessel.forgetRecord(player);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void twilightArmorBonusesAreGlobalAndConfigurable(GameTestHelper helper) {
        ServerLevel overworld = helper.getLevel();
        ArmorPlayer player = new ArmorPlayer(overworld);
        for (ArmorSet set : ArmorSet.values()) {
            equip(player, set);
            helper.assertTrue(ArmorSet.inspect(player).count(set) == set.pieces().size(), set + " registered roster");
        }
        ItemStack helmet = new ItemStack(TFItems.IRONWOOD_HELMET.get());
        player.setItemSlot(EquipmentSlot.HEAD, helmet);
        player.setItemSlot(EquipmentSlot.FEET, new ItemStack(TFItems.IRONWOOD_BOOTS.get()));
        // Naga now has four pieces; keep the Ironwood pair in head/feet so both sets are tested together.
        player.setItemSlot(EquipmentSlot.CHEST, new ItemStack(TFItems.NAGA_CHESTPLATE.get()));
        player.setItemSlot(EquipmentSlot.LEGS, new ItemStack(TFItems.NAGA_LEGGINGS.get()));
        ServerLevel wonderland = player.server.getLevel(WonderlandLevels.KEY);
        ServerLevel stock = player.server.getLevel(TFGenerationSettings.DIMENSION_KEY);

        var config = WonderlandConfig.TWILIGHT_FOREST_ARMOR_BONUSES;
        boolean previous = config.get();
        try {
            for (boolean enabled : new boolean[] {true, false}) {
                config.set(enabled);
                var item = helmet.getAttributeModifiers(EquipmentSlot.HEAD);
                helper.assertTrue(item.containsKey(Attributes.ARMOR), "The item keeps its native armor");
                helper.assertTrue(item.get(Attributes.ARMOR_TOUGHNESS).stream()
                                .anyMatch(mod -> mod.getName().startsWith("Wonderland ")) == enabled,
                        "Only the extra per-piece attributes are configurable");
                for (ServerLevel level : java.util.List.of(overworld, wonderland, stock)) {
                    enterForest(player, level);
                    ArmorSetEffects.tick(player);
                    near(helper, (float) player.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE),
                            enabled ? 0.20F : 0, "Ironwood pair in " + level.dimension().location());
                    Arrow arrow = new Arrow(level, player);
                    LivingHurtEvent hit = new LivingHurtEvent(player, player.damageSources().arrow(arrow, null), 10);
                    MinecraftForge.EVENT_BUS.post(hit);
                    near(helper, hit.getAmount(), enabled ? 8 : 10, "Naga pair in " + level.dimension().location());
                }
            }
            equip(player, ArmorSet.ALICE);
            ArmorSetEffects.tick(player);
            AliceArmorEffects.onWonderlandConsumableUsed(player);
            near(helper, player.getAbsorptionAmount(), 1, "Disabled Twilight Forest bonuses leave Alice's barrier intact");

            config.set(true);
            equip(player, ArmorSet.ARCTIC);
            DamageSource ice = TFDamageTypes.getDamageSource(player.level(), TFDamageTypes.CHILLING_BREATH);
            LivingHurtEvent frozen = new LivingHurtEvent(player, ice, 10.0F);
            MinecraftForge.EVENT_BUS.post(frozen);
            near(helper, frozen.getAmount(), 5.0F, "Arctic pair works against the Snow Queen's breath");
        } finally {
            config.set(previous);
            AliceArmorEffects.forgetState(player);
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void nagaFullSetAddsMeleeResistanceAndKnockbackResistance(GameTestHelper helper) {
        ArmorPlayer player = new ArmorPlayer(helper.getLevel());
        equip(player, ArmorSet.NAGA);
        var config = WonderlandConfig.TWILIGHT_FOREST_ARMOR_BONUSES;
        boolean previous = config.get();
        try {
            config.set(true);
            ArmorSetEffects.tick(player);
            near(helper, (float) player.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE), 0.10F,
                    "Naga four pieces grant knockback resistance");
            LivingHurtEvent melee = new LivingHurtEvent(player, player.damageSources().mobAttack(player), 10.0F);
            MinecraftForge.EVENT_BUS.post(melee);
            near(helper, melee.getAmount(), 9.0F, "Naga four pieces reduce melee damage by 10%");
            Arrow arrow = new Arrow(helper.getLevel(), player);
            LivingHurtEvent projectile = new LivingHurtEvent(player, player.damageSources().arrow(arrow, null), 10.0F);
            MinecraftForge.EVENT_BUS.post(projectile);
            near(helper, projectile.getAmount(), 8.0F, "Naga pair still reduces projectile damage by 20%");
            player.setItemSlot(EquipmentSlot.FEET, ItemStack.EMPTY);
            ArmorSetEffects.tick(player);
            near(helper, (float) player.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE), 0.0F,
                    "Removing one piece removes the four-piece bonus");
            LivingHurtEvent incomplete = new LivingHurtEvent(player, player.damageSources().mobAttack(player), 10.0F);
            MinecraftForge.EVENT_BUS.post(incomplete);
            near(helper, incomplete.getAmount(), 10.0F, "Three pieces do not grant the melee bonus");
            config.set(false);
            LivingHurtEvent disabled = new LivingHurtEvent(player, player.damageSources().arrow(arrow, null), 10.0F);
            MinecraftForge.EVENT_BUS.post(disabled);
            near(helper, disabled.getAmount(), 10.0F, "Disabled config removes Naga set bonuses");
        } finally {
            config.set(previous);
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aliceDreamCharmUsesExtraCharmSlotAndAddsOnePointFiveAbsorptionDamage(GameTestHelper helper) {
        ArmorPlayer player = new ArmorPlayer(helper.getLevel());
        var invOpt = CuriosApi.getCuriosInventory(player).resolve();
        helper.assertTrue(invOpt.isPresent(), "Curios inventory must be present");
        var handlerOpt = invOpt.get().getStacksHandler(SevenCursesWatch.SLOT_CHARM);
        helper.assertTrue(handlerOpt.isPresent() && handlerOpt.get().getSlots() >= 2,
                "Player must have at least 2 preset charm slots (White Rabbit + Alice Dream)");

        var stacks = handlerOpt.get().getStacks();
        // Verify both White Rabbit Watch and Alice Dream Charm coexist in the 2 preset charm slots.
        stacks.setStackInSlot(0, new ItemStack(WonderlandItems.RABBIT_CHARM.get()));
        stacks.setStackInSlot(1, new ItemStack(WonderlandItems.ALICE_DREAM_CHARM.get()));
        helper.assertTrue(stacks.getStackInSlot(0).is(WonderlandItems.RABBIT_CHARM.get())
                && stacks.getStackInSlot(1).is(WonderlandItems.ALICE_DREAM_CHARM.get()),
                "Both charms must equip simultaneously");

        // Test Alice Dream Charm's exact 1.5x absorption bonus cleanly without White Rabbit's +15% full-HP bonus.
        stacks.setStackInSlot(0, ItemStack.EMPTY);
        LivingEntity target = helper.spawn(EntityType.IRON_GOLEM, new BlockPos(2, 2, 2));
        player.setAbsorptionAmount(10.0F);
        // Base hit = 2.0, + 1.5 * 10.0 = 17.0
        hit(helper, target, player.damageSources().playerAttack(player), 17.0F);
        Arrow arrow = new Arrow(helper.getLevel(), player);
        hit(helper, target, player.damageSources().arrow(arrow, player), 17.0F);

        var recipe = helper.getLevel().getRecipeManager()
                .byKey(new ResourceLocation(TwilightWonderland.MOD_ID, "alice_dream_charm"));
        helper.assertTrue(recipe.isPresent()
                        && recipe.get().getResultItem(helper.getLevel().registryAccess())
                        .is(WonderlandItems.ALICE_DREAM_CHARM.get()),
                "4-piece Alice armor recipe must craft Alice Dreaming of Wonderland");
        CompanionVessel.forgetRecord(player);
        helper.succeed();
    }

    private static void hit(GameTestHelper helper, LivingEntity target, DamageSource source, float expected) {
        float before = target.getHealth();
        target.invulnerableTime = 0;
        helper.assertTrue(target.hurt(source, 2.0F), "Target accepted the hit");
        near(helper, before - target.getHealth(), expected, "Hit damage");
    }

    private static void complete(GameTestHelper helper, ServerPlayer player, String path) {
        complete(helper, player, TwilightWonderland.MOD_ID, path);
    }

    private static void complete(GameTestHelper helper, ServerPlayer player, String namespace, String path) {
        Advancement advancement = player.server.getAdvancements().getAdvancement(new ResourceLocation(namespace, path));
        helper.assertTrue(advancement != null, "Missing advancement " + namespace + ":" + path);
        for (String criterion : advancement.getCriteria().keySet()) player.getAdvancements().award(advancement, criterion);
    }

    private static void enterForest(ServerPlayer player, ServerLevel forest) {
        var from = player.level().dimension();
        player.setServerLevel(forest);
        AliceArmorRewards.onChangedDimension(new PlayerEvent.PlayerChangedDimensionEvent(player, from, forest.dimension()));
    }

    private static void equip(ServerPlayer player, ArmorSet set) {
        for (ResourceLocation id : set.pieces()) {
            ArmorItem item = (ArmorItem) ForgeRegistries.ITEMS.getValue(id);
            player.setItemSlot(item.getEquipmentSlot(), new ItemStack(item));
        }
    }

    private static int count(ServerPlayer player, Item item) {
        int count = 0;
        for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
            ItemStack stack = player.getInventory().getItem(slot);
            if (stack.is(item)) count += stack.getCount();
        }
        return count;
    }

    private static void near(GameTestHelper helper, float actual, float expected, String message) {
        helper.assertTrue(Math.abs(actual - expected) < 0.001F, message + " (expected " + expected + ", got " + actual + ")");
    }

    private static final class ArmorPlayer extends ServerPlayer {
        private ArmorPlayer(ServerLevel level) {
            super(level.getServer(), level, new GameProfile(UUID.randomUUID(), "ArmorFixture"));
            connection = new ServerGamePacketListenerImpl(level.getServer(), new Connection(PacketFlow.SERVERBOUND), this) {
                @Override public void send(Packet<?> packet) {}
                @Override public void disconnect(Component reason) {}
            };
        }

        private void acceptDamage(DamageSource source, float damage) {
            super.actuallyHurt(source, damage);
        }
    }
}
