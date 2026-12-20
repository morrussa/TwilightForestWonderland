package dev.twilightwonderland.relic;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.companion.SevenCursesWatch;
import dev.twilightwonderland.companion.WonderlandCompanion;
import dev.twilightwonderland.item.AliceArmorEffects;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.*;
import net.minecraftforge.event.entity.player.ItemTooltipEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.*;
import twilightforest.init.TFItems;
import twilightforest.item.GlassSwordItem;
import twilightforest.util.TwilightItemTier;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;

@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID)
public final class RabbitRelics {
    public static final DeferredRegister<Item> ITEMS = DeferredRegister.create(ForgeRegistries.ITEMS, TwilightWonderland.MOD_ID);
    private static final Map<RegistryObject<? extends Item>, RegistryObject<Item>> PAIRS = new LinkedHashMap<>();

    static final RegistryObject<Item> GLASS = pair(TFItems.GLASS_SWORD, () ->
            new GlassSwordItem(TwilightItemTier.GLASS, rare().setNoRepair()) {
                @Override
                public boolean hurtEnemy(ItemStack stack, LivingEntity target, LivingEntity user) {
                    if (user instanceof ServerPlayer player && !player.isCreative() && stack.isDamageableItem()
                            && spend(player, 6)) {
                        player.playNotifySound(SoundEvents.GLASS_BREAK, player.getSoundSource(), 0.6F, 1.5F);
                        return true;
                    }
                    return super.hurtEnemy(stack, target, user);
                }
            });

    static final RegistryObject<Item> WARD = pair(TFItems.FORTIFICATION_SCEPTER, HeartWard::new);
    static final RegistryObject<Item> DRAIN = pair(TFItems.LIFEDRAIN_SCEPTER,
            () -> new twilightforest.item.LifedrainScepterItem(rare().durability(99)));
    static final RegistryObject<Item> CAKE = pair(TFItems.EXPERIMENT_115, () -> new Item(rare()
            .food(new net.minecraft.world.food.FoodProperties.Builder().nutrition(4).saturationMod(0.3F)
                    .alwaysEat().build())) {
        @Override
        public ItemStack finishUsingItem(ItemStack stack, net.minecraft.world.level.Level level, LivingEntity eater) {
            if (eater instanceof ServerPlayer p && SevenCursesWatch.isOneHpActive(p)) {
                p.getPersistentData().putLong("twilight_wonderland:extra_slice", level.getGameTime() + 600);
                p.heal(8);
            }
            return super.finishUsingItem(stack, level, eater);
        }
    });

    static final RegistryObject<Item> HELM = pair(TFItems.PHANTOM_HELMET, () -> phantom(ArmorItem.Type.HELMET));
    static final RegistryObject<Item> MAIL = pair(TFItems.PHANTOM_CHESTPLATE, () -> phantom(ArmorItem.Type.CHESTPLATE));
    static final RegistryObject<Item> BOW = pair(TFItems.TRIPLE_BOW, HeartBow::new);
    static final RegistryObject<Item> LIFE = pair(TFItems.CHARM_OF_LIFE_1, () -> windingCharm(600));
    static final RegistryObject<Item> LIFE_II = pair(TFItems.CHARM_OF_LIFE_2, () -> windingCharm(2400));

    private static Item windingCharm(int ticks) {
        return new Item(rare()) {
            @Override
            public net.minecraft.world.InteractionResultHolder<ItemStack> use(net.minecraft.world.level.Level level,
                    net.minecraft.world.entity.player.Player player, net.minecraft.world.InteractionHand hand) {
                var stack = player.getItemInHand(hand);
                if (player instanceof ServerPlayer p) {
                    var rec = dev.twilightwonderland.companion.CompanionVessel.record(p);
                    if (!SevenCursesWatch.isEquipped(p) || rec.rewindTicks() <= 1)
                        return net.minecraft.world.InteractionResultHolder.fail(stack);
                    rec.windBack(ticks);
                    dev.twilightwonderland.companion.CompanionVessel.commitChanges(p);
                    if (!p.isCreative()) stack.shrink(1);
                    p.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, p.getSoundSource(), 1, 1.4F);
                }
                return net.minecraft.world.InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
            }
        };
    }

    private static ArmorItem phantom(ArmorItem.Type type) {
        return new twilightforest.item.PhantomArmorItem(twilightforest.enums.TwilightArmorMaterial.ARMOR_PHANTOM,
                type, rare());
    }

    public static float capacity(ServerPlayer p) {
        float base = Math.max(0, SevenCursesWatch.computePanelMaxHealthWithoutClamp(p) - 1);
        return p.getPersistentData().getLong("twilight_wonderland:extra_slice") > p.level().getGameTime()
                ? base + 8 : base;
    }

    @SubscribeEvent(priority = net.minecraftforge.eventbus.api.EventPriority.LOWEST)
    public static void drain(net.minecraftforge.event.entity.living.LivingDamageEvent event) {
        if (!event.getSource().is(twilightforest.init.TFDamageTypes.LIFEDRAIN) || event.getAmount() <= 0
                || !(event.getSource().getEntity() instanceof ServerPlayer p) || !p.getUseItem().is(DRAIN.get())
                || !SevenCursesWatch.isOneHpActive(p)) return;
        var data = p.getPersistentData();
        var id = event.getEntity().getUUID();
        long now = p.level().getGameTime();
        String key = "twilight_wonderland:drain";
        long elapsed = now - data.getLong(key + "Time");
        if (elapsed == 0 && data.hasUUID(key)) return;
        int chain = data.hasUUID(key) && id.equals(data.getUUID(key)) && elapsed > 0 && elapsed <= 12
                ? Math.min(4, data.getInt(key + "Chain") + 1) : 0;
        data.putUUID(key, id);
        data.putLong(key + "Time", now);
        data.putInt(key + "Chain", chain);
        if (chain > 0) p.heal(chain * 0.25F);
    }

    private static Item.Properties rare() {
        return new Item.Properties().rarity(Rarity.RARE);
    }

    private static RegistryObject<Item> pair(RegistryObject<? extends Item> original, Supplier<Item> factory) {
        var altered = ITEMS.register("altered_" + original.getId().getPath(), factory);
        PAIRS.put(original, altered);
        return altered;
    }

    public static boolean spend(ServerPlayer player, float cost) {
        float total = player.getAbsorptionAmount();
        if (!(cost > 0) || !Float.isFinite(total) || total < cost || !SevenCursesWatch.isOneHpActive(player)) return false;
        AliceArmorEffects.onAbsorptionSpent(player, total - cost);
        player.setAbsorptionAmount(total - cost);
        return true;
    }

    private static void exchange(PlayerInteractEvent event, Item destination) {
        var player = event.getEntity();
        event.setCancellationResult(InteractionResult.sidedSuccess(player.level().isClientSide));
        event.setCanceled(true);
        if (!(player instanceof ServerPlayer server)) return;
        var data = event.getItemStack().save(new net.minecraft.nbt.CompoundTag());
        data.putString("id", ForgeRegistries.ITEMS.getKey(destination).toString());
        ItemStack converted = ItemStack.of(data);
        if (converted.isEmpty() || converted.getCount() > converted.getMaxStackSize()) return;
        server.setItemInHand(event.getHand(), converted);
        server.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, server.getSoundSource(), 1, 0.7F);
        server.displayClientMessage(converted.getDisplayName(), true);
    }

    @SubscribeEvent
    public static void offer(PlayerInteractEvent.EntityInteract event) {
        var player = event.getEntity();
        if (!player.isShiftKeyDown() || !(event.getTarget() instanceof WonderlandCompanion rabbit)
                || rabbit.ownerId().filter(player.getUUID()::equals).isEmpty()
                || !SevenCursesWatch.isOneHpActive(player)) return;
        for (var pair : PAIRS.entrySet()) {
            if (event.getItemStack().is(pair.getKey().get())) {
                exchange(event, pair.getValue().get());
                return;
            }
        }
    }

    @SubscribeEvent
    public static void undo(PlayerInteractEvent.RightClickBlock event) {
        if (!event.getEntity().isShiftKeyDown() || event.getEntity().isSpectator()
                || !event.getLevel().getBlockState(event.getPos()).is(twilightforest.init.TFBlocks.UNCRAFTING_TABLE.get())) return;
        for (var pair : PAIRS.entrySet()) {
            if (event.getItemStack().is(pair.getValue().get())) {
                exchange(event, pair.getKey().get());
                return;
            }
        }
    }

    @SubscribeEvent
    public static void tooltip(ItemTooltipEvent event) {
        for (var pair : PAIRS.entrySet()) {
            if (event.getItemStack().is(pair.getValue().get())) {
                event.getToolTip().add(Component.translatable("relic.twilight_wonderland." + pair.getKey().getId().getPath())
                        .withStyle(ChatFormatting.LIGHT_PURPLE));
                event.getToolTip().add(Component.translatable("relic.twilight_wonderland.undo").withStyle(ChatFormatting.GRAY));
            }
        }
    }
}
