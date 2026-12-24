package dev.twilightwonderland.bond;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.companion.SevenCursesWatch;
import dev.twilightwonderland.config.WonderlandConfig;
import dev.twilightwonderland.item.WonderlandItems;
import dev.twilightwonderland.sen.PlayerSen;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.SlotContext;
import top.theillusivec4.curios.api.type.capability.ICurioItem;

import javax.annotation.Nullable;
import java.util.List;

/**
 * Past Rabbit (Sea Bunny) Lv.2 Bond Keepsake — "盐泪护符" (Brine-Tear Keepsake).
 * <ul>
 *   <li>Grants gentle underwater agility (Dolphin's Grace & Water Breathing refresh while submerged).</li>
 *   <li>Steadies low SEN slowly when near or in water, quieting creeping lake panic.</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID)
public final class BrineTearKeepsakeItem extends Item implements ICurioItem {
    public BrineTearKeepsakeItem() {
        super(new Properties().stacksTo(1).rarity(Rarity.RARE));
    }

    public static boolean isEquipped(LivingEntity entity) {
        if (entity == null) return false;
        return CuriosApi.getCuriosInventory(entity)
                .map(inv -> inv.isEquipped(WonderlandItems.BRINE_TEAR_KEEPSAKE.get()))
                .orElse(false);
    }

    public static boolean isActiveFor(Player player) {
        if (player == null) return false;
        if (isEquipped(player)) return true;
        return player.getInventory().contains(new ItemStack(WonderlandItems.BRINE_TEAR_KEEPSAKE.get()));
    }

    @Override
    public boolean canEquipFromUse(SlotContext slotContext, ItemStack stack) {
        return SevenCursesWatch.SLOT_CHARM.equals(slotContext.identifier());
    }

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer player)) return;
        if (player.tickCount % 40 != 0 || !player.isAlive()) return;
        if (!isActiveFor(player)) return;

        if (player.isInWaterRainOrBubble()) {
            player.addEffect(new MobEffectInstance(MobEffects.DOLPHINS_GRACE, 100, 0, true, false, true));
            player.addEffect(new MobEffectInstance(MobEffects.WATER_BREATHING, 120, 0, true, false, true));
            // Quietly steady SEN if below low-SEN threshold while in water
            if (player.tickCount % 160 == 0 && PlayerSen.get(player) < WonderlandConfig.LOW_SEN_THRESHOLD.get() + 10) {
                PlayerSen.add(player, 1);
            }
        }
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("tooltip.twilight_wonderland.brine_tear_keepsake.effect")
                .withStyle(ChatFormatting.AQUA));
        lines.add(Component.translatable("tooltip.twilight_wonderland.brine_tear_keepsake.effect2")
                .withStyle(ChatFormatting.BLUE));
        lines.add(Component.translatable("tooltip.twilight_wonderland.brine_tear_keepsake.lore")
                .withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
    }
}
