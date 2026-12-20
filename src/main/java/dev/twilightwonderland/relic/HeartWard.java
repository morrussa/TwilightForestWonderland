package dev.twilightwonderland.relic;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.companion.SevenCursesWatch;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingAttackEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import twilightforest.item.FortificationWandItem;

@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID)
public final class HeartWard extends FortificationWandItem {
    private static final String COUNT = "twilight_wonderland:sealed_hearts";
    private static final String UNTIL = COUNT + "_until";

    HeartWard() { super(new Properties().durability(9)); }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        var stack = player.getItemInHand(hand);
        if (stack.getDamageValue() >= stack.getMaxDamage() || player.getAbsorptionAmount() < 6
                || !SevenCursesWatch.isOneHpActive(player)) return InteractionResultHolder.fail(stack);
        if (player instanceof ServerPlayer p) {
            if (charges(p) > 0 || !RabbitRelics.spend(p, 6)) return InteractionResultHolder.fail(stack);
            p.getPersistentData().putInt(COUNT, 3);
            p.getPersistentData().putLong(UNTIL, level.getGameTime() + 600);
            if (!p.isCreative()) stack.hurt(1, level.random, null);
            p.getCooldowns().addCooldown(this, 200);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    private static int charges(ServerPlayer p) {
        var tag = p.getPersistentData();
        return tag.getLong(UNTIL) > p.level().getGameTime() ? tag.getInt(COUNT) : 0;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void block(LivingAttackEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || charges(player) == 0
                || event.getAmount() <= 0 || event.getSource().is(DamageTypeTags.BYPASSES_ARMOR)
                || !(event.getSource().getEntity() instanceof LivingEntity enemy) || enemy == player
                || !SevenCursesWatch.isOneHpActive(player)) return;
        player.getPersistentData().putInt(COUNT, charges(player) - 1);
        event.setCanceled(true);
        player.playNotifySound(SoundEvents.SHIELD_BREAK, player.getSoundSource(), 1, 1.6F);
        enemy.hurt(player.damageSources().thorns(player), 6);
    }

    @SubscribeEvent
    public static void orbit(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer p)
                || p.tickCount % 3 != 0 || charges(p) == 0 || !SevenCursesWatch.isOneHpActive(p)) return;
        for (int i = 0; i < charges(p); i++) {
            double angle = p.tickCount * 0.12 + i * 2.0944;
            p.serverLevel().sendParticles(ParticleTypes.END_ROD, p.getX() + Math.cos(angle),
                    p.getY() + 1, p.getZ() + Math.sin(angle), 1, 0, 0.14, 0, 0);
        }
    }
}
