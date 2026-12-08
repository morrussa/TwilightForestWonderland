package dev.twilightwonderland.item;

import dev.twilightwonderland.client.armor.AliceArmorRenderer;
import net.minecraft.ChatFormatting;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;
import software.bernie.geckolib.animatable.GeoItem;
import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.util.GeckoLibUtil;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.util.List;
import java.util.function.Consumer;

/**
 * Progressive 4-piece Alice attire rendered via GeckoLib so the 3D hair ribbon bow
 * sits cleanly above the player's vanilla head/hat layer without clipping into the skin.
 */
public final class AliceArmorItem extends ArmorItem implements GeoItem {
    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
    private final String pieceKey;

    public AliceArmorItem(Type type, String pieceKey) {
        super(AliceArmorMaterial.ALICE, type, new Properties().rarity(Rarity.UNCOMMON));
        this.pieceKey = pieceKey;
    }

    public String pieceKey() {
        return pieceKey;
    }

    @Override
    public void initializeClient(Consumer<IClientItemExtensions> consumer) {
        consumer.accept(new IClientItemExtensions() {
            private AliceArmorRenderer renderer;

            @Override
            public @Nonnull HumanoidModel<?> getHumanoidArmorModel(
                    LivingEntity livingEntity,
                    ItemStack itemStack,
                    EquipmentSlot equipmentSlot,
                    HumanoidModel<?> original) {
                if (this.renderer == null) {
                    this.renderer = new AliceArmorRenderer();
                }
                this.renderer.prepForRender(livingEntity, itemStack, equipmentSlot, original);
                return this.renderer;
            }
        });
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        // Static vanilla-style silhouette; bone transforms follow the player HumanoidModel.
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return cache;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("tooltip.twilight_wonderland.alice_armor." + pieceKey + ".effect")
                .withStyle(ChatFormatting.GOLD));
        lines.add(Component.translatable("tooltip.twilight_wonderland.alice_armor." + pieceKey + ".trait")
                .withStyle(ChatFormatting.AQUA));
        lines.add(Component.translatable("tooltip.twilight_wonderland.alice_armor.set_2")
                .withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable("tooltip.twilight_wonderland.alice_armor.set_4")
                .withStyle(ChatFormatting.GRAY));
    }
}
