package dev.twilightwonderland.scale;

import dev.twilightwonderland.TwilightWonderland;
import dev.twilightwonderland.config.WonderlandConfig;
import dev.twilightwonderland.item.WonderlandItems;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.common.ForgeMod;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.type.inventory.IDynamicStackHandler;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Server-authoritative Mushroom Scale Curio controller:
 * Right-clicking red mushroom grows the wearer (raising max HP by scale delta),
 * right-clicking brown/white/mushgloom mushroom shrinks the wearer (lowering max HP by scale delta),
 * with duration limit, cooldown limit, headroom check, and clean multiplayer sync.
 */
@Mod.EventBusSubscriber(modid = TwilightWonderland.MOD_ID)
public final class PlayerScaleSystem {
    public static final String SLOT_NECKLACE = "necklace";
    public static final String SCALE_TAG = "mushroomScale";
    public static final String CHARM_MIRROR_TAG = "MushroomScaleMirror";

    private static final ResourceLocation TF_MUSHGLOOM = new ResourceLocation("twilightforest", "mushgloom");

    private static final UUID HEALTH_MOD_ID = UUID.nameUUIDFromBytes("twilight_wonderland:mushroom_scale_hp".getBytes(StandardCharsets.UTF_8));
    private static final UUID SPEED_MOD_ID = UUID.nameUUIDFromBytes("twilight_wonderland:mushroom_scale_speed".getBytes(StandardCharsets.UTF_8));
    private static final UUID KB_MOD_ID = UUID.nameUUIDFromBytes("twilight_wonderland:mushroom_scale_kb".getBytes(StandardCharsets.UTF_8));
    private static final UUID STEP_MOD_ID = UUID.nameUUIDFromBytes("twilight_wonderland:mushroom_scale_step".getBytes(StandardCharsets.UTF_8));

    private static final Map<UUID, ScaleData> CACHE = new HashMap<>();

    public static final class ScaleData {
        public int tier;
        public int peakAbsTier;
        public int remainingTicks;
        public int cooldownTicks;

        public CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putInt("Tier", tier);
            tag.putInt("PeakAbs", peakAbsTier);
            tag.putInt("Remaining", remainingTicks);
            tag.putInt("Cooldown", cooldownTicks);
            return tag;
        }

        public static ScaleData load(CompoundTag tag) {
            ScaleData d = new ScaleData();
            if (tag == null || tag.isEmpty()) return d;
            d.tier = Math.max(PlayerScaleState.MIN_TIER, Math.min(PlayerScaleState.MAX_TIER, tag.getInt("Tier")));
            d.peakAbsTier = Math.max(Math.abs(d.tier), Math.min(2, tag.getInt("PeakAbs")));
            d.remainingTicks = Math.max(0, tag.getInt("Remaining"));
            d.cooldownTicks = Math.max(0, tag.getInt("Cooldown"));
            if (d.tier != 0 && d.remainingTicks <= 0) {
                d.tier = 0;
                d.peakAbsTier = 0;
            }
            return d;
        }
    }

    public static ScaleData data(ServerPlayer player) {
        return CACHE.computeIfAbsent(player.getUUID(), id -> {
            CompoundTag root = player.getPersistentData().getCompound(TwilightWonderland.MOD_ID);
            return ScaleData.load(root.getCompound(SCALE_TAG));
        });
    }

    private static void save(ServerPlayer player) {
        ScaleData d = CACHE.get(player.getUUID());
        if (d == null) return;
        CompoundTag root = player.getPersistentData().getCompound(TwilightWonderland.MOD_ID);
        root.put(SCALE_TAG, d.save());
        player.getPersistentData().put(TwilightWonderland.MOD_ID, root);
        syncCharmTooltip(player, d);
    }

    public static boolean isCharmEquipped(LivingEntity entity) {
        return CuriosApi.getCuriosInventory(entity)
                .map(inv -> inv.isEquipped(WonderlandItems.MUSHROOM_CHARM.get()))
                .orElse(false);
    }

    public static int mushroomDirection(ItemStack stack) {
        if (stack.isEmpty()) return 0;
        if (stack.is(Items.RED_MUSHROOM)) return 1;
        if (stack.is(Items.BROWN_MUSHROOM)) return -1;
        ResourceLocation id = ForgeRegistries.ITEMS.getKey(stack.getItem());
        if (TF_MUSHGLOOM.equals(id)) return -1;
        return 0;
    }

    public static int mushroomBlockDirection(Block block) {
        if (block == Blocks.RED_MUSHROOM) return 1;
        if (block == Blocks.BROWN_MUSHROOM) return -1;
        ResourceLocation id = ForgeRegistries.BLOCKS.getKey(block);
        if (TF_MUSHGLOOM.equals(id)) return -1;
        return 0;
    }

    @SubscribeEvent
    public static void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
        if (event.getHand() != InteractionHand.MAIN_HAND) return;
        if (!(event.getEntity() instanceof ServerPlayer player) || player instanceof FakePlayer) return;
        if (player.isShiftKeyDown() || !isCharmEquipped(player)) return;

        ItemStack stack = event.getItemStack();
        int dir = mushroomDirection(stack);
        if (dir == 0) return;

        if (tryApplyMushroom(player, dir, () -> {
            if (!player.getAbilities().instabuild) stack.shrink(1);
        })) {
            event.setCanceled(true);
            event.setCancellationResult(InteractionResult.CONSUME);
        }
    }

    @SubscribeEvent
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (event.getHand() != InteractionHand.MAIN_HAND) return;
        if (!(event.getEntity() instanceof ServerPlayer player) || player instanceof FakePlayer) return;
        if (player.isShiftKeyDown() || !isCharmEquipped(player)) return;

        ItemStack stack = event.getItemStack();
        int heldDir = mushroomDirection(stack);
        if (heldDir != 0) {
            if (tryApplyMushroom(player, heldDir, () -> {
                if (!player.getAbilities().instabuild) stack.shrink(1);
            })) {
                event.setCanceled(true);
                event.setCancellationResult(InteractionResult.CONSUME);
            }
            return;
        }

        // Empty-handed right-click on a planted red / brown / mushgloom mushroom also works
        if (stack.isEmpty()) {
            BlockPos pos = event.getPos();
            Block block = event.getLevel().getBlockState(pos).getBlock();
            int blockDir = mushroomBlockDirection(block);
            if (blockDir != 0) {
                if (tryApplyMushroom(player, blockDir, () -> {
                    if (!player.getAbilities().instabuild) {
                        event.getLevel().destroyBlock(pos, false, player);
                    }
                })) {
                    event.setCanceled(true);
                    event.setCancellationResult(InteractionResult.CONSUME);
                }
            }
        }
    }

    private static boolean tryApplyMushroom(ServerPlayer player, int dir, Runnable consumeAction) {
        ScaleData d = data(player);
        if (d.tier == 0 && d.cooldownTicks > 0 && !player.getAbilities().instabuild) {
            int sec = Math.max(1, (d.cooldownTicks + 19) / 20);
            player.displayClientMessage(Component.translatable("message.twilight_wonderland.mushroom_cooldown", sec)
                    .withStyle(ChatFormatting.GRAY), true);
            return true;
        }

        int nextTier;
        if (d.tier == 0) {
            nextTier = dir;
        } else if ((d.tier > 0 && dir < 0) || (d.tier < 0 && dir > 0)) {
            // Opposite mushroom neutralizes back to normal size and starts cooldown
            if (d.tier < 0 && !hasHeadroomForScale(player, 1.0F)) {
                player.displayClientMessage(Component.translatable("message.twilight_wonderland.mushroom_no_space"), true);
                return true;
            }
            consumeAction.run();
            int cd = PlayerScaleState.cooldownForMaxTier(WonderlandConfig.MUSHROOM_SCALE_COOLDOWN.get(), d.peakAbsTier);
            resetToNormal(player, d, cd, true);
            return true;
        } else {
            // Same direction: step up from tier 1 -> tier 2 (already at +/-2 rejects without wasting)
            nextTier = d.tier + dir;
            if (nextTier > PlayerScaleState.MAX_TIER || nextTier < PlayerScaleState.MIN_TIER) {
                player.displayClientMessage(Component.translatable("message.twilight_wonderland.mushroom_max_tier")
                        .withStyle(ChatFormatting.GRAY), true);
                return true;
            }
        }

        // Headroom check before growing larger
        float targetScale = PlayerScaleState.scaleForTier(nextTier);
        if (targetScale > PlayerScaleState.scaleForTier(d.tier) && !hasHeadroomForScale(player, targetScale)) {
            player.displayClientMessage(Component.translatable("message.twilight_wonderland.mushroom_no_space")
                    .withStyle(ChatFormatting.RED), true);
            return true;
        }

        consumeAction.run();
        if (d.tier == 0) {
            d.remainingTicks = WonderlandConfig.MUSHROOM_SCALE_DURATION.get();
            d.peakAbsTier = Math.abs(nextTier);
        } else {
            d.peakAbsTier = Math.max(d.peakAbsTier, Math.abs(nextTier));
        }
        d.tier = nextTier;
        applyScaleAndAttributes(player, d.tier);
        save(player);

        float pitch = nextTier > 0 ? (0.72F - (nextTier - 1) * 0.12F) : (1.38F + (-nextTier - 1) * 0.18F);
        player.playNotifySound(SoundEvents.GENERIC_EAT, SoundSource.PLAYERS, 0.7F, 1.0F);
        player.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.65F, pitch);
        if (player.level() instanceof ServerLevel server) {
            server.sendParticles(ParticleTypes.POOF,
                    player.getX(), player.getY() + player.getBbHeight() * 0.5, player.getZ(),
                    14, 0.35, 0.4, 0.35, 0.03);
        }

        int remSec = Math.max(1, (d.remainingTicks + 19) / 20);
        String msgKey = nextTier > 0
                ? "message.twilight_wonderland.mushroom_grow"
                : "message.twilight_wonderland.mushroom_shrink";
        int pct = Math.round(targetScale * 100.0F);
        player.displayClientMessage(Component.translatable(msgKey, pct, remSec)
                .withStyle(nextTier > 0 ? ChatFormatting.RED : ChatFormatting.AQUA), true);
        return true;
    }

    private static boolean hasHeadroomForScale(ServerPlayer player, float targetScale) {
        EntityDimensions current = player.getDimensions(Pose.STANDING);
        EntityDimensions grown = current.scale(targetScale / Math.max(0.05F, WonderlandScale.get(player)));
        double halfW = grown.width * 0.5;
        AABB box = new AABB(
                player.getX() - halfW, player.getY() + 0.05, player.getZ() - halfW,
                player.getX() + halfW, player.getY() + grown.height, player.getZ() + halfW);
        return player.serverLevel().noCollision(player, box);
    }

    public static void onCharmUnequipped(ServerPlayer player) {
        ScaleData d = data(player);
        if (d.tier != 0) {
            int cd = PlayerScaleState.cooldownForMaxTier(WonderlandConfig.MUSHROOM_SCALE_COOLDOWN.get(), d.peakAbsTier);
            resetToNormal(player, d, cd, true);
        }
    }

    private static void resetToNormal(ServerPlayer player, ScaleData d, int cooldownTicks, boolean notify) {
        d.tier = 0;
        d.peakAbsTier = 0;
        d.remainingTicks = 0;
        d.cooldownTicks = Math.max(d.cooldownTicks, cooldownTicks);
        applyScaleAndAttributes(player, 0);
        save(player);
        if (notify) {
            int cdSec = Math.max(1, (d.cooldownTicks + 19) / 20);
            player.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 0.5F, 1.0F);
            player.displayClientMessage(Component.translatable("message.twilight_wonderland.mushroom_reverted", cdSec)
                    .withStyle(ChatFormatting.GRAY), true);
        }
    }

    public static void applyScaleAndAttributes(ServerPlayer player, int tier) {
        float scale = PlayerScaleState.scaleForTier(tier);
        float oldMax = player.getMaxHealth();
        float oldHpRatio = oldMax > 0.0F ? (player.getHealth() / oldMax) : 1.0F;

        setModifier(player, Attributes.MAX_HEALTH, HEALTH_MOD_ID, "Wonderland Mushroom Vitality",
                PlayerScaleState.healthMultiplierForTier(tier), AttributeModifier.Operation.MULTIPLY_BASE);
        setModifier(player, Attributes.MOVEMENT_SPEED, SPEED_MOD_ID, "Wonderland Mushroom Pace",
                PlayerScaleState.speedMultiplierForTier(tier), AttributeModifier.Operation.MULTIPLY_TOTAL);
        setModifier(player, Attributes.KNOCKBACK_RESISTANCE, KB_MOD_ID, "Wonderland Mushroom Mass",
                PlayerScaleState.knockbackResistanceForTier(tier), AttributeModifier.Operation.ADDITION);
        setModifier(player, ForgeMod.STEP_HEIGHT_ADDITION.get(), STEP_MOD_ID, "Wonderland Mushroom Stride",
                PlayerScaleState.stepHeightAdditionForTier(tier), AttributeModifier.Operation.ADDITION);

        float newMax = player.getMaxHealth();
        if (player.isAlive()) {
            if (newMax > oldMax) {
                // Keep proportional fullness when growing larger
                float targetHp = Math.min(newMax, Math.max(player.getHealth(), oldHpRatio * newMax));
                player.setHealth(targetHp);
            } else if (player.getHealth() > newMax) {
                player.setHealth(Math.max(1.0F, newMax));
            }
        }

        WonderlandScale.set(player, scale);
    }

    private static void setModifier(ServerPlayer player, Attribute attribute, UUID id, String name,
                                    double value, AttributeModifier.Operation op) {
        AttributeInstance inst = player.getAttribute(attribute);
        if (inst == null) return;
        inst.removeModifier(id);
        if (Math.abs(value) > 1e-6) {
            inst.addPermanentModifier(new AttributeModifier(id, name, value, op));
        }
    }

    private static void syncCharmTooltip(ServerPlayer player, ScaleData d) {
        CuriosApi.getCuriosInventory(player).ifPresent(inv ->
                inv.getStacksHandler(SLOT_NECKLACE).ifPresent(handler -> {
                    IDynamicStackHandler stacks = handler.getStacks();
                    for (int i = 0; i < stacks.getSlots(); i++) {
                        ItemStack stack = stacks.getStackInSlot(i);
                        if (stack.is(WonderlandItems.MUSHROOM_CHARM.get())) {
                            ItemStack copy = stack.copy();
                            CompoundTag mirror = copy.getOrCreateTagElement(CHARM_MIRROR_TAG);
                            if (mirror.getInt("Tier") != d.tier
                                    || mirror.getInt("Remaining") != d.remainingTicks
                                    || mirror.getInt("Cooldown") != d.cooldownTicks) {
                                mirror.putInt("Tier", d.tier);
                                mirror.putInt("Remaining", d.remainingTicks);
                                mirror.putInt("Cooldown", d.cooldownTicks);
                                stacks.setStackInSlot(i, copy);
                            }
                        }
                    }
                }));
    }

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END
                || !(event.player instanceof ServerPlayer player)
                || player instanceof FakePlayer) {
            return;
        }
        ScaleData d = data(player);
        boolean dirty = false;

        if (d.tier != 0) {
            if (!isCharmEquipped(player)) {
                int cd = PlayerScaleState.cooldownForMaxTier(WonderlandConfig.MUSHROOM_SCALE_COOLDOWN.get(), d.peakAbsTier);
                resetToNormal(player, d, cd, true);
                return;
            }
            if (d.remainingTicks > 0) {
                d.remainingTicks--;
                if (d.remainingTicks == 0) {
                    int cd = PlayerScaleState.cooldownForMaxTier(WonderlandConfig.MUSHROOM_SCALE_COOLDOWN.get(), d.peakAbsTier);
                    resetToNormal(player, d, cd, true);
                    return;
                }
                dirty = (player.tickCount % 20 == 0);
            }
        } else if (d.cooldownTicks > 0) {
            d.cooldownTicks--;
            dirty = (d.cooldownTicks == 0 || player.tickCount % 20 == 0);
        }

        if (dirty) {
            save(player);
        }
    }

    @SubscribeEvent
    public static void onPlayerDeath(LivingDeathEvent event) {
        if (event.isCanceled()) return;
        if (event.getEntity() instanceof ServerPlayer player && !(player instanceof FakePlayer)) {
            ScaleData d = data(player);
            if (d.tier != 0) {
                d.tier = 0;
                d.peakAbsTier = 0;
                d.remainingTicks = 0;
                applyScaleAndAttributes(player, 0);
                save(player);
            }
        }
    }

    @SubscribeEvent
    public static void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            ScaleData d = data(player);
            applyScaleAndAttributes(player, d.tier);
        }
    }

    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            ScaleData d = data(player);
            applyScaleAndAttributes(player, d.tier);
        }
    }

    @SubscribeEvent
    public static void onDimensionChange(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            ScaleData d = data(player);
            applyScaleAndAttributes(player, d.tier);
        }
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) save(player);
        CACHE.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onClone(PlayerEvent.Clone event) {
        CompoundTag oldRoot = event.getOriginal().getPersistentData().getCompound(TwilightWonderland.MOD_ID);
        CompoundTag newRoot = event.getEntity().getPersistentData().getCompound(TwilightWonderland.MOD_ID);
        newRoot.put(SCALE_TAG, oldRoot.getCompound(SCALE_TAG).copy());
        event.getEntity().getPersistentData().put(TwilightWonderland.MOD_ID, newRoot);
        CACHE.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public static void onStopped(ServerStoppedEvent event) {
        CACHE.clear();
    }

    private PlayerScaleSystem() {}
}
