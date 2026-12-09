package dev.twilightwonderland.combat.revolver;

import dev.twilightwonderland.TwilightWonderland;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.List;

public final class RevolverItem extends FirearmItem {
    public static final int CAPACITY = 6;
    private static final FirearmProfile PROFILE = new FirearmProfile(CAPACITY, Items.IRON_NUGGET,
            new FirearmProfile.Tuning(7.0F, 32.0, 14, 32, 1.0F), List.of(GunAttachmentSlot.UNDERBARREL),
            ResourceKey.create(Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath(TwilightWonderland.MOD_ID, "revolver")),
            SoundEvents.FIREWORK_ROCKET_BLAST);

    public RevolverItem() {
        super(PROFILE);
    }

    public static int chambers(ItemStack stack) {
        return stack.getItem() instanceof RevolverItem revolver ? revolver.loaded(stack) : 0;
    }

    public static boolean hasScalpel(ItemStack stack) {
        return GunAttachments.get(stack, GunAttachmentSlot.UNDERBARREL).getItem() instanceof ScalpelItem;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.twilight_wonderland.revolver").withStyle(ChatFormatting.GRAY));
    }
}
