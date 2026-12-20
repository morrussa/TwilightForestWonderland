package dev.twilightwonderland.relic;

import dev.twilightwonderland.TwilightWonderland;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import twilightforest.item.TripleBowItem;

@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID)
public final class HeartBow extends TripleBowItem {
    private static final ThreadLocal<Volley> ACTIVE = new ThreadLocal<>();
    private static final class Volley {
        final ServerPlayer shooter;
        int next;
        Volley(ServerPlayer shooter) { this.shooter = shooter; }
    }

    HeartBow() { super(new Properties().durability(384)); }

    @Override
    public void releaseUsing(ItemStack stack, Level level, LivingEntity user, int left) {
        if (!(user instanceof ServerPlayer player) || !player.isShiftKeyDown()) {
            super.releaseUsing(stack, level, user, left);
            return;
        }
        ACTIVE.set(new Volley(player));
        try {
            super.releaseUsing(stack, level, user, left);
        } finally {
            ACTIVE.remove();
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void arrow(EntityJoinLevelEvent event) {
        if (!(event.getEntity() instanceof AbstractArrow arrow)) return;
        Volley volley = ACTIVE.get();
        if (volley == null || arrow.getOwner() != volley.shooter) return;
        int index = volley.next++;
        if ((index == 0 || index == 2) && RabbitRelics.spend(volley.shooter, 2)) {
            if (index == 0) arrow.setSecondsOnFire(100);
            else arrow.setPierceLevel((byte) 3);
        }
    }
}
