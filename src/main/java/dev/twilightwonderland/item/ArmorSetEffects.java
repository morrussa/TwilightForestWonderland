package dev.twilightwonderland.item;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.charcoal.CharcoalDamage;
import dev.twilightwonderland.companion.SevenCursesWatch;
import dev.twilightwonderland.config.WonderlandConfig;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageEffects;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.ItemAttributeModifierEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import twilightforest.init.TFMobEffects;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;

import static net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADDITION;
import static net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.MULTIPLY_BASE;
import static net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.MULTIPLY_TOTAL;

@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID)
public final class ArmorSetEffects {
    private record PieceBuff(Attribute attribute, double amount, AttributeModifier.Operation operation) {
        // Armor is equipped and displayed through the same Forge item attribute event.
        private void addTo(ItemAttributeModifierEvent event, ArmorSet set) {
            event.addModifier(attribute, new AttributeModifier(uuid(set.name() + "_" + event.getSlotType().getName()),
                    "Wonderland " + set.name() + " armor", amount, operation));
        }
    }

    private static final Map<ArmorSet, PieceBuff> PIECE_BUFFS = Map.of(
            ArmorSet.NAGA, new PieceBuff(Attributes.MOVEMENT_SPEED, 0.03, MULTIPLY_BASE),
            ArmorSet.IRONWOOD, new PieceBuff(Attributes.ARMOR_TOUGHNESS, 0.5, ADDITION),
            ArmorSet.STEELEAF, new PieceBuff(Attributes.ATTACK_SPEED, 0.03, MULTIPLY_BASE),
            ArmorSet.KNIGHTMETAL, new PieceBuff(Attributes.KNOCKBACK_RESISTANCE, 0.05, ADDITION),
            ArmorSet.PHANTOM, new PieceBuff(Attributes.ARMOR, 1, ADDITION),
            ArmorSet.FIERY, new PieceBuff(Attributes.ARMOR_TOUGHNESS, 0.5, ADDITION),
            ArmorSet.ARCTIC, new PieceBuff(Attributes.ARMOR, 1, ADDITION),
            ArmorSet.YETI, new PieceBuff(Attributes.ARMOR_TOUGHNESS, 0.5, ADDITION));

    private static final AttributeModifier IRONWOOD_BRACE = new AttributeModifier(
            uuid("ironwood_brace"), "Ironwood set knockback resistance", 0.20, ADDITION);
    private static final AttributeModifier NAGA_COIL = new AttributeModifier(
            uuid("naga_coil"), "Naga set knockback resistance", 0.10, ADDITION);
    private static final AttributeModifier YETI_BRACE = new AttributeModifier(
            uuid("yeti_brace"), "Yeti set knockback resistance", 0.30, ADDITION);
    private static final AttributeModifier ARCTIC_STRIDE = new AttributeModifier(
            uuid("arctic_stride"), "Arctic set snow and ice speed", 0.12, MULTIPLY_TOTAL);

    private static final EquipmentSlot[] ARMOR_SLOTS = {
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET
    };

    @SubscribeEvent
    public static void onItemAttributes(ItemAttributeModifierEvent event) {
        if (!WonderlandConfig.twilightForestArmorBonuses()) return;
        ArmorSet set = ArmorSet.inSlot(event.getItemStack(), event.getSlotType());
        if (set == null) return;
        PieceBuff buff = PIECE_BUFFS.get(set);
        if (buff != null) buff.addTo(event, set);
    }

    public static void tick(ServerPlayer player) {
        ArmorSet.Worn worn = ArmorSet.inspect(player);
        AliceArmorEffects.tick(player, worn);
        boolean extra = WonderlandConfig.twilightForestArmorBonuses();
        AttributeInstance knockback = player.getAttribute(Attributes.KNOCKBACK_RESISTANCE);
        sync(knockback, IRONWOOD_BRACE, extra && worn.hasPair(ArmorSet.IRONWOOD));
        sync(knockback, NAGA_COIL, extra && worn.hasFour(ArmorSet.NAGA));
        sync(knockback, YETI_BRACE, extra && worn.hasPair(ArmorSet.YETI));
        sync(player.getAttribute(Attributes.MOVEMENT_SPEED), ARCTIC_STRIDE,
                extra && worn.hasFour(ArmorSet.ARCTIC) && onSnowOrIce(player));
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onHurt(LivingHurtEvent event) {
        DamageSource source = event.getSource();
        LivingEntity target = event.getEntity();
        float damage = event.getAmount();
        if (target.level().isClientSide || damage <= 0.0F || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return;

        boolean extra = WonderlandConfig.twilightForestArmorBonuses();
        boolean melee = isMelee(source);
        boolean projectile = source.is(DamageTypeTags.IS_PROJECTILE);
        if ((melee || projectile && source.getDirectEntity() instanceof Projectile)
                && source.getEntity() instanceof ServerPlayer attacker
                && !(attacker instanceof FakePlayer) && attacker != target) {
            damage = outgoing(damage, melee, attacker, target, extra, source);
        }

        if (target instanceof ServerPlayer player && !(player instanceof FakePlayer)) {
            ArmorSet.Worn worn = ArmorSet.inspect(player);
            if (extra) {
                if (projectile && worn.hasPair(ArmorSet.NAGA)) damage *= 0.80F;
                if (melee && worn.hasFour(ArmorSet.NAGA)) damage *= 0.90F;
                if (melee && worn.hasFour(ArmorSet.IRONWOOD)) damage *= 0.90F;
                if (melee && worn.hasPair(ArmorSet.KNIGHTMETAL)) damage *= 0.88F;
                if (worn.hasPair(ArmorSet.FIERY) && (source.is(DamageTypeTags.IS_FIRE)
                        || source.type().effects() == DamageEffects.BURNING)) damage *= 0.60F;
                if (worn.hasPair(ArmorSet.ARCTIC) && (source.is(DamageTypeTags.IS_FREEZING)
                        || source.type().effects() == DamageEffects.FREEZING)) damage *= 0.50F;
                if (worn.hasPair(ArmorSet.PHANTOM) && isLowHealthForPhantom(player)) damage *= 0.82F;
            }
            damage = AliceArmorEffects.onHurt(player, worn, source, damage);
        }
        event.setAmount(damage);
    }

    private static float outgoing(float damage, boolean melee, ServerPlayer attacker, LivingEntity target, boolean extra,
                                  DamageSource source) {
        ArmorSet.Worn worn = ArmorSet.inspect(attacker);
        if (extra) {
            if (melee && worn.hasPair(ArmorSet.STEELEAF)) damage *= 1.08F;
            if (melee && worn.hasFour(ArmorSet.KNIGHTMETAL) && target.getArmorValue() > 0) damage *= 1.15F;
            if (worn.hasFour(ArmorSet.FIERY) && target.isOnFire()) damage *= 1.15F;
            if (worn.hasFour(ArmorSet.YETI) && (target.hasEffect(TFMobEffects.FROSTY.get())
                    || target.hasEffect(MobEffects.MOVEMENT_SLOWDOWN))) damage *= 1.18F;
        }
        if (source instanceof CharcoalDamage) return damage;
        // Add to the accepted hit so armor, blocking and other damage handling still apply once.
        float ordinary = dev.twilightwonderland.companion.RuleFortyTwo.ordinary(attacker);
        if (AliceDreamCharmItem.isEquipped(attacker)) {
            damage += AliceDreamCharmItem.bonusDamage(ordinary);
        } else if (worn.hasFour(ArmorSet.ALICE)) {
            damage += ordinary;
        }
        return damage;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onKill(LivingDeathEvent event) {
        if (!WonderlandConfig.twilightForestArmorBonuses()) return;
        if (event.getEntity() instanceof Enemy && event.getSource().getEntity() instanceof ServerPlayer player
                && !(player instanceof FakePlayer) && ArmorSet.inspect(player).hasFour(ArmorSet.STEELEAF)) {
            for (EquipmentSlot slot : ARMOR_SLOTS) {
                ItemStack stack = player.getItemBySlot(slot);
                if (stack.isDamaged()) stack.setDamageValue(Math.max(0, stack.getDamageValue() - 2));
            }
        }
    }

    private static boolean isLowHealthForPhantom(ServerPlayer player) {
        if (SevenCursesWatch.isOneHpActive(player)) {
            float panelMax = SevenCursesWatch.computePanelMaxHealthWithoutClamp(player);
            return (player.getHealth() + player.getAbsorptionAmount()) <= panelMax * 0.40F;
        }
        return player.getHealth() <= player.getMaxHealth() * 0.40F;
    }

    private static boolean isMelee(DamageSource source) {
        return source.is(DamageTypes.PLAYER_ATTACK) || source.is(DamageTypes.MOB_ATTACK)
                || source.is(DamageTypes.MOB_ATTACK_NO_AGGRO);
    }

    private static boolean onSnowOrIce(ServerPlayer player) {
        BlockState feet = player.getFeetBlockState();
        BlockState ground = player.level().getBlockState(player.getOnPos());
        return feet.is(BlockTags.SNOW) || feet.is(BlockTags.ICE) || ground.is(BlockTags.SNOW) || ground.is(BlockTags.ICE);
    }

    private static void sync(AttributeInstance attribute, AttributeModifier modifier, boolean active) {
        if (attribute == null || attribute.hasModifier(modifier) == active) return;
        if (active) attribute.addTransientModifier(modifier);
        else attribute.removeModifier(modifier);
    }

    private static UUID uuid(String id) {
        return UUID.nameUUIDFromBytes((TwilightWonderland.MOD_ID + ":armor_set/" + id).getBytes(StandardCharsets.UTF_8));
    }

    private ArmorSetEffects() {}
}
