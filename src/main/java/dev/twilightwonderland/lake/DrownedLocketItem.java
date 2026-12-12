package dev.twilightwonderland.lake;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.scale.PlayerScaleSystem;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.SlotContext;
import top.theillusivec4.curios.api.type.capability.ICurioItem;

import javax.annotation.Nullable;
import java.util.List;

/**
 * Foam-Voice Locket ("浸泪人鱼喉饰"):
 * Necklace Curio salvaged from the deep Lake of Tears.
 * - Underwater: swift swimming, clearer vision, and cancels underwater mining slowdown.
 * - Overland & Combat: standing in water/rain or using Wonderland consumables grants up to +4.0
 *   regenerating yellow Absorption hearts, directly amplifying Alice Armor & Alice Dream Charm builds.
 */
public final class DrownedLocketItem extends Item implements ICurioItem {
    public static final float MAX_BONUS_ABSORPTION = 4.0F;
    private static final String LOCKET_POOL_KEY = "locketAbsorptionPool";

    public DrownedLocketItem() {
        super(new Properties().stacksTo(1).rarity(Rarity.RARE));
    }

    public static boolean isEquipped(@Nullable LivingEntity entity) {
        if (entity == null) return false;
        return CuriosApi.getCuriosInventory(entity)
                .map(inv -> inv.isEquipped(WonderlandLakeContent.DROWNED_LOCKET.get()))
                .orElse(false);
    }

    /** Grants +2.0 yellow absorption (up to the locket's +4.0 cap) when consuming a Wonderland item. */
    public static void onConsumableUsed(ServerPlayer player) {
        if (!player.isAlive() || !isEquipped(player)) return;
        refillLocketAbsorption(player, 2.0F);
    }

    /** Slowly refills up to +4.0 absorption when the wearer is wet (in water or rain). */
    public static void tickWetShield(ServerPlayer player) {
        if (!player.isAlive() || !isEquipped(player)) return;
        if (player.tickCount % 60 != 0) return;
        if (!player.isInWaterOrRain()) return;
        refillLocketAbsorption(player, 1.0F);
    }

    private static void refillLocketAbsorption(ServerPlayer player, float amount) {
        var root = player.getPersistentData().getCompound(TwilightWonderland.MOD_ID);
        float currentPool = Math.min(root.getFloat(LOCKET_POOL_KEY), player.getAbsorptionAmount());
        if (currentPool >= MAX_BONUS_ABSORPTION - 0.01F) {
            root.putFloat(LOCKET_POOL_KEY, MAX_BONUS_ABSORPTION);
            player.getPersistentData().put(TwilightWonderland.MOD_ID, root);
            return;
        }
        float add = Math.min(amount, MAX_BONUS_ABSORPTION - currentPool);
        if (add <= 0.01F) return;
        player.setAbsorptionAmount(player.getAbsorptionAmount() + add);
        root.putFloat(LOCKET_POOL_KEY, currentPool + add);
        player.getPersistentData().put(TwilightWonderland.MOD_ID, root);
    }

    @Override
    public boolean canEquipFromUse(SlotContext slotContext, ItemStack stack) {
        return PlayerScaleSystem.SLOT_NECKLACE.equals(slotContext.identifier());
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("tooltip.twilight_wonderland.drowned_locket.1").withStyle(ChatFormatting.AQUA));
        lines.add(Component.translatable("tooltip.twilight_wonderland.drowned_locket.2").withStyle(ChatFormatting.GOLD));
        lines.add(Component.translatable("tooltip.twilight_wonderland.drowned_locket.lore").withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC));
    }
}
