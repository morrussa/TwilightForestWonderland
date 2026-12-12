package dev.twilightwonderland.lake;

import dev.twilightwonderland.combat.revolver.FirearmProfile;
import dev.twilightwonderland.combat.revolver.GunAttachment;
import dev.twilightwonderland.combat.revolver.GunAttachmentSlot;
import dev.twilightwonderland.combat.revolver.GunAttachments;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Abyssal Mercury Weight ("沉渊水银配重"):
 * Underbarrel revolver attachment recovered from the depths of the Lake of Tears.
 * Counterbalances kick (-28% recoil), accelerates cylinder cycling (-3 ticks), extends range (+8 blocks),
 * and enables hydro-cavitation shots (+15% underwater damage & wider Tracer sonar pulse).
 */
public final class DivingPearlWeightItem extends Item implements GunAttachment {
    public static final float UNDERWATER_DAMAGE_MULTIPLIER = 1.15F;
    public static final double BONUS_SONAR_RADIUS = 8.0D;

    public DivingPearlWeightItem() {
        super(new Properties().stacksTo(1).rarity(Rarity.RARE));
    }

    public static boolean isInstalled(ItemStack gun) {
        return GunAttachments.get(gun, GunAttachmentSlot.UNDERBARREL).getItem() instanceof DivingPearlWeightItem;
    }

    @Override
    public GunAttachmentSlot slot() {
        return GunAttachmentSlot.UNDERBARREL;
    }

    @Override
    public FirearmProfile.Tuning tune(FirearmProfile.Tuning base, ItemStack attachment) {
        return new FirearmProfile.Tuning(
                base.damage(),
                base.range() + 8.0D,
                Math.max(6, base.cycleTicks() - 3),
                base.recoil() * 0.72F
        );
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.twilight_wonderland.diving_pearl_weight.1").withStyle(ChatFormatting.AQUA));
        tooltip.add(Component.translatable("tooltip.twilight_wonderland.diving_pearl_weight.2").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tooltip.twilight_wonderland.diving_pearl_weight.lore").withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC));
    }
}
