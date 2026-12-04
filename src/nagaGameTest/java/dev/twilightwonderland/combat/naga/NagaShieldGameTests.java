package dev.twilightwonderland.combat.naga;

import dev.twilightwonderland.TwilightWonderland;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import twilightforest.entity.boss.Naga;
import twilightforest.init.TFEntities;

@GameTestHolder(TwilightWonderland.MOD_ID)
@PrefixGameTestTemplate(false)
public final class NagaShieldGameTests {
    @GameTest(template = "empty", timeoutTicks = 80)
    public static void actualVanillaShieldBlockInterruptsChargeAndConsumesContact(GameTestHelper helper) {
        Naga naga = TFEntities.NAGA.get().create(helper.getLevel());
        Zombie shield = EntityType.ZOMBIE.create(helper.getLevel());
        BlockPos p = helper.absolutePos(new BlockPos(3, 3, 3));
        naga.setPos(p.getX(), p.getY(), p.getZ());
        shield.setPos(p.getX(), p.getY(), p.getZ() + 3);
        naga.setNoAi(true); shield.setNoAi(true);
        naga.setNoGravity(true); shield.setNoGravity(true);
        helper.getLevel().addFreshEntity(naga); helper.getLevel().addFreshEntity(shield);
        shield.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.SHIELD));
        shield.startUsingItem(InteractionHand.OFF_HAND);
        for (int i = 0; i < 8; i++) shield.tick();
        shield.setYRot(180);
        shield.setYHeadRot(180);
        shield.yBodyRot = 180;
        helper.assertTrue(shield.isBlocking(), "Vanilla shield must have finished raising");
        helper.assertTrue(shield.isDamageSourceBlocked(new net.minecraft.world.damagesource.DamageSource(
                naga.damageSources().mobAttack(naga).typeHolder(), naga, naga, naga.position().add(0, 1, 0))),
                "The shield must face the actual attack origin");
        naga.setTarget(shield);
        NagaCombat c = ((NagaAccess) naga).twilightWonderland$combat();
        c.start(NagaAction.CHARGE);
        float health = shield.getHealth();
        c.strike(shield, 7, true, naga.position().add(0, 1, 0));
        helper.assertTrue(shield.getHealth() == health, "A real front shield block must absorb the charge");
        helper.assertTrue(c.action() == NagaAction.STAGGER, "Shield contact must interrupt the charge");
        helper.assertTrue(naga.isDazed(), "Shield counter must show dazed response");
        shield.discard(); naga.discard();
        helper.succeed();
    }
}
