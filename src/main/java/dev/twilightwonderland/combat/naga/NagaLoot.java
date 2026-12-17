package dev.twilightwonderland.combat.naga;

import dev.twilightwonderland.TwilightWonderland;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.List;

/**
 * Part-aware loot for the segmented Wonderland Naga. Part 0 is the head, parts 1-8 are the
 * thick body sections, parts 9-11 are the tapering tail and part 12 carries the tail fan.
 * The same table is used for every severed segment, every remnant kill and the intact corpse.
 */
public final class NagaLoot {
    public static final int HEAD = 0;
    public static final int BODY_START = 1;
    public static final int BODY_END = 8;
    public static final int TAIL_START = 9;
    public static final int TAIL_FAN = 12;

    public static final ResourceLocation NAGA_STEAK = id("naga_steak");
    public static final ResourceLocation GIANT_BONE = id("giant_bone");
    public static final ResourceLocation SERPENT_TOOTH = id("serpent_tooth");
    public static final ResourceLocation SERPENT_HEAD_SHELL = id("serpent_head_shell");
    public static final ResourceLocation SERPENT_TAIL = id("serpent_tail");

    public record Drop(ResourceLocation item, int count) {}

    private static ResourceLocation id(String path) {
        return new ResourceLocation(TwilightWonderland.MOD_ID, path);
    }

    public static int looting(DamageSource source) {
        if (source != null && source.getEntity() instanceof LivingEntity killer) {
            return Math.max(0, Math.min(3, EnchantmentHelper.getMobLooting(killer)));
        }
        return 0;
    }

    public static boolean isHead(int part) {
        return part == HEAD;
    }

    public static boolean isBody(int part) {
        return part >= BODY_START && part <= BODY_END;
    }

    public static boolean isTail(int part) {
        return part >= TAIL_START && part <= TAIL_FAN;
    }

    /** Pure roll table so segment yields can be verified without a running server. */
    public static List<Drop> roll(int part, RandomSource random, int looting) {
        int luck = Math.max(0, Math.min(3, looting));
        List<Drop> drops = new ArrayList<>(3);
        if (part == HEAD) {
            drops.add(new Drop(SERPENT_HEAD_SHELL, 1));
            int teeth = 1 + random.nextInt(3) + (luck > 0 ? random.nextInt(luck + 1) : 0);
            drops.add(new Drop(SERPENT_TOOTH, teeth));
        } else if (isBody(part)) {
            int steaks = 1 + (random.nextFloat() < 0.35F + 0.05F * luck ? 1 : 0);
            drops.add(new Drop(NAGA_STEAK, steaks));
            if (random.nextFloat() < Math.min(0.85F, 0.45F + 0.10F * luck)) {
                drops.add(new Drop(GIANT_BONE, 1));
            }
        } else if (part == TAIL_FAN) {
            drops.add(new Drop(SERPENT_TAIL, 1));
            drops.add(new Drop(NAGA_STEAK, 1));
        } else if (isTail(part)) {
            drops.add(new Drop(NAGA_STEAK, 1));
            if (random.nextFloat() < Math.min(0.75F, 0.25F + 0.10F * luck)) {
                drops.add(new Drop(GIANT_BONE, 1));
            }
        }
        return drops;
    }

    public static void dropForPart(ServerLevel level, Vec3 at, int part, int looting) {
        for (Drop drop : roll(part, level.random, looting)) {
            Item item = ForgeRegistries.ITEMS.getValue(drop.item());
            if (item == null || drop.count() <= 0) continue;
            spawn(level, at, new ItemStack(item, drop.count()));
        }
    }

    public static void dropForPart(ServerLevel level, Vec3 at, int part, DamageSource source) {
        dropForPart(level, at, part, looting(source));
    }

    private static void spawn(ServerLevel level, Vec3 at, ItemStack stack) {
        double dx = (level.random.nextDouble() - 0.5) * 0.5;
        double dz = (level.random.nextDouble() - 0.5) * 0.5;
        ItemEntity entity = new ItemEntity(level, at.x + dx, at.y + 0.35, at.z + dz, stack);
        entity.setDefaultPickUpDelay();
        level.addFreshEntity(entity);
    }

    private NagaLoot() {}
}
