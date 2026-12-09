package dev.twilightwonderland.item;

import dev.twilightwonderland.client.companion.ClientCompanionState;
import dev.twilightwonderland.config.WonderlandConfig;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;

import javax.annotation.Nullable;
import java.util.List;

public final class RabbitPocketWatchItem extends Item {
    public static final double MAX_RANGE = 32.0;
    public static final int COOLDOWN_TICKS = 30;

    public RabbitPocketWatchItem() {
        super(new Properties().stacksTo(1).rarity(Rarity.RARE).fireResistant());
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("tooltip.twilight_wonderland.rabbit_pocket_watch.desc")
                .withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable("tooltip.twilight_wonderland.rabbit_pocket_watch.controls", Component.keybind("key.use"))
                .withStyle(ChatFormatting.AQUA));
        if (level != null && level.isClientSide) {
            Boolean unlocked = DistExecutor.unsafeCallWhenOn(Dist.CLIENT, () -> ClientCompanionState::isPocketWatchUnlocked);
            lines.add(Component.translatable(Boolean.TRUE.equals(unlocked)
                            ? "tooltip.twilight_wonderland.rabbit_pocket_watch.deploy_unlocked"
                            : "tooltip.twilight_wonderland.rabbit_pocket_watch.deploy_locked",
                    WonderlandConfig.COMPANION_TELEPORT_WATCH_BOND.get())
                    .withStyle(Boolean.TRUE.equals(unlocked) ? ChatFormatting.GOLD : ChatFormatting.DARK_GRAY));
        }
    }
}
