package dev.twilightwonderland.combat.revolver;

import com.google.common.collect.Multimap;
import dev.twilightwonderland.combat.revolver.menu.GunAttachmentNetwork;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;
import net.minecraftforge.entity.PartEntity;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;

public abstract class FirearmItem extends WeaponItem {
    private static final String FIRED = "ShotSequence";
    private static final String LAST_SHOT = "LastShotTick";
    private static final String LAST_SHOT_CARTRIDGE = "LastShotCartridge";
    private static final String LAST_SHOT_SELF = "LastShotSelf";
    private static final String DRY_FIRED = "DrySequence";
    private static final String LAST_DRY = "LastDryTick";
    private static final String RELOAD = "ReloadSession";
    private static final String PLANNED_ROUNDS = "PlannedRounds";
    private static final String SEATED_ROUNDS = "SeatedRounds";
    private static final String RELOAD_CARTRIDGE = "Cartridge";
    private static final float ENTITY_HIT_MARGIN = 0.3F;
    private static final long SELF_LUCIDITY_COOLDOWN_TICKS = 500L; // 25s
    private static final net.minecraft.resources.ResourceKey<net.minecraft.world.damagesource.DamageType> SELF_DAMAGE_TYPE =
            net.minecraft.resources.ResourceKey.create(Registries.DAMAGE_TYPE,
                    net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(
                            dev.twilightwonderland.TwilightWonderland.MOD_ID, "revolver_self"));
    private static final Map<java.util.UUID, Long> LAST_SELF_LUCIDITY = new java.util.HashMap<>();

    public static void clearPlayerState(java.util.UUID playerId) {
        LAST_SELF_LUCIDITY.remove(playerId);
    }

    public static void clearAllState() {
        LAST_SELF_LUCIDITY.clear();
    }

    private final FirearmProfile profile;

    protected FirearmItem(FirearmProfile profile) {
        this.profile = profile;
    }

    public final FirearmProfile profile() {
        return profile;
    }

    public FirearmProfile.Tuning tuning(ItemStack gun) {
        FirearmProfile.Tuning tuning = profile.tuning();
        for (GunAttachmentSlot slot : profile.slots()) {
            ItemStack installed = GunAttachments.get(gun, slot);
            if (installed.getItem() instanceof GunAttachment attachment) tuning = attachment.tune(tuning, installed);
        }
        return tuning;
    }

    public static Cartridge selectedCartridge(ItemStack stack) {
        return stack.getItem() instanceof FirearmItem ? CylinderData.selected(stack.getTag()) : Cartridge.STANDARD;
    }

    public static void selectCartridge(ItemStack stack, Cartridge cartridge) {
        if (stack.getItem() instanceof FirearmItem && selectedCartridge(stack) != cartridge) {
            CylinderData.select(stack.getOrCreateTag(), cartridge);
        }
    }

    public @Nullable Cartridge chamber(ItemStack stack, int absoluteSlot) {
        return stack.is(this) ? cylinder(stack).chamber(absoluteSlot) : null;
    }

    public int loaded(ItemStack stack) {
        return cylinder(stack).loaded();
    }

    public int cylinderIndex(ItemStack stack) {
        return CylinderData.index(stack.getTag(), profile.capacity());
    }

    /** Reads a detached snapshot that can be reused for all chamber lookups in a render pass. */
    public CylinderData cylinder(ItemStack stack) {
        return CylinderData.read(stack.getTag(), profile.capacity());
    }

    public int reloadCommitted(ItemStack stack) {
        CompoundTag reload = stack.getTagElement(RELOAD);
        return reload == null ? 0 : Mth.clamp(reload.getInt(SEATED_ROUNDS), 0, plannedRounds(reload));
    }

    public static int shotSequence(ItemStack stack) {
        var tag = stack.getTag();
        return tag == null ? 0 : tag.getInt(FIRED);
    }

    public static Cartridge lastShotCartridge(ItemStack stack) {
        var tag = stack.getTag();
        if (tag == null || !tag.contains(LAST_SHOT_CARTRIDGE, Tag.TAG_BYTE)) return Cartridge.STANDARD;
        Cartridge type = Cartridge.fromCode(tag.getByte(LAST_SHOT_CARTRIDGE));
        return type == null ? Cartridge.STANDARD : type;
    }

    public static boolean lastShotSelf(ItemStack stack) {
        var tag = stack.getTag();
        return tag != null && tag.getBoolean(LAST_SHOT_SELF);
    }

    public static int drySequence(ItemStack stack) {
        var tag = stack.getTag();
        return tag == null ? 0 : tag.getInt(DRY_FIRED);
    }

    public static float dryAge(ItemStack stack, long gameTime, float partialTick) {
        var tag = stack.getTag();
        if (tag == null || !tag.contains(LAST_DRY, Tag.TAG_LONG)) return Float.POSITIVE_INFINITY;
        long age = gameTime - tag.getLong(LAST_DRY);
        if (age < -1 || age >= 10) return Float.POSITIVE_INFINITY;
        return Math.max(0.0F, age + partialTick);
    }

    public static float shotAge(ItemStack stack, long gameTime, float partialTick) {
        var tag = stack.getTag();
        if (tag == null || !tag.contains(LAST_SHOT, Tag.TAG_LONG)) return Float.POSITIVE_INFINITY;
        long age = gameTime - tag.getLong(LAST_SHOT);
        if (age < -1 || age >= RevolverTiming.SETTLE_TICKS) return Float.POSITIVE_INFINITY;
        return Math.max(0.0F, age + partialTick);
    }

    public float spreadDegrees(ItemStack stack, Player player, float partialTick) {
        return RevolverTiming.spreadDegrees(player.onGround(), player.isSprinting(),
                shotAge(stack, player.level().getGameTime(), partialTick));
    }

    public int reserveAmmo(Player player) {
        return reserveAmmo(player, Cartridge.STANDARD);
    }

    public int reserveAmmo(Player player, Cartridge cartridge) {
        return player.getInventory().countItem(cartridge.item());
    }

    @Override
    public boolean shouldCauseReequipAnimation(ItemStack oldStack, ItemStack newStack, boolean slotChanged) {
        if (slotChanged || oldStack.getItem() != newStack.getItem() || oldStack.getCount() != newStack.getCount()) return true;
        if (ItemStack.isSameItemSameTags(oldStack, newStack)) return false;
        // A shot, reload, or cartridge selection does not replace the visible item in the player's hand.
        return !Objects.equals(equippedTags(oldStack), equippedTags(newStack));
    }

    private static CompoundTag equippedTags(ItemStack stack) {
        CompoundTag original = stack.getTag();
        if (original == null) return null;
        CompoundTag visible = original.copy();
        CylinderData.stripDynamicTags(visible);
        visible.remove(FIRED);
        visible.remove(LAST_SHOT);
        visible.remove(LAST_SHOT_CARTRIDGE);
        visible.remove(LAST_SHOT_SELF);
        visible.remove(DRY_FIRED);
        visible.remove(LAST_DRY);
        visible.remove(RELOAD);
        return visible.isEmpty() ? null : visible;
    }

    @Override
    public boolean canContinueUsing(ItemStack oldStack, ItemStack newStack) {
        // Inventory sync may replace the active stack, but switching to another gun must not inherit its reload.
        return oldStack == newStack || (newStack.is(this)
                && (oldStack.getTagElement(RELOAD) == null || newStack.getTagElement(RELOAD) != null));
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!canUse(level, player, stack)) return InteractionResultHolder.pass(stack);
        if (player.isUsingItem()) return InteractionResultHolder.fail(stack);
        if (player.isShiftKeyDown()) return beginReload(player, hand, stack);
        if (level instanceof ServerLevel server) discharge(server, player, hand, stack, false);
        // The first-person kick is driven by the server-confirmed shot, not a melee swing.
        return InteractionResultHolder.consume(stack);
    }

    /** Returns true for a chambered shot (including a blank), not for a dry click or rejected input. */
    public boolean fireAtSelf(ServerLevel level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        return canUse(level, player, stack) && !player.isUsingItem() && discharge(level, player, hand, stack, true);
    }

    private boolean canUse(Level level, Player player, ItemStack stack) {
        return player.level() == level && stack.is(this) && player.isAlive() && !player.isSpectator()
                && !player.isSleeping() && !player.getCooldowns().isOnCooldown(this);
    }

    private InteractionResultHolder<ItemStack> beginReload(Player player, InteractionHand hand, ItemStack stack) {
        Cartridge cartridge = selectedCartridge(stack);
        int missing = profile.capacity() - loaded(stack);
        int rounds = player.getAbilities().instabuild ? missing : Math.min(missing, reserveAmmo(player, cartridge));
        if (rounds == 0) {
            stack.removeTagKey(RELOAD);
            return InteractionResultHolder.fail(stack);
        }

        // Predict on the client too: vanilla snapshots getUseDuration when use starts, before slot sync.
        CompoundTag reload = new CompoundTag();
        reload.putInt(PLANNED_ROUNDS, rounds);
        reload.putString(RELOAD_CARTRIDGE, cartridge.id());
        stack.addTagElement(RELOAD, reload);
        player.startUsingItem(hand);
        if (player.getUseItem() != stack) {
            stack.removeTagKey(RELOAD);
            return InteractionResultHolder.fail(stack);
        }
        return InteractionResultHolder.consume(stack);
    }

    @Override
    public int getUseDuration(ItemStack stack) {
        int planned = plannedRounds(stack.getTagElement(RELOAD));
        return RevolverTiming.reloadDuration(planned > 0 ? planned : profile.capacity());
    }

    private int plannedRounds(@Nullable CompoundTag reload) {
        return reload == null ? 0 : Mth.clamp(reload.getInt(PLANNED_ROUNDS), 0, profile.capacity());
    }

    @Override
    public void onUseTick(Level level, LivingEntity user, ItemStack stack, int remainingTicks) {
        if (!(level instanceof ServerLevel server) || !(user instanceof Player player)) return;
        CompoundTag reload = stack.getTagElement(RELOAD);
        int planned = plannedRounds(reload);
        if (planned == 0 || !player.isAlive() || player.isSpectator()) {
            user.stopUsingItem();
            return;
        }

        // Vanilla calls onUseTick before decrementing remainingTicks.
        int duration = RevolverTiming.reloadDuration(planned);
        int elapsed = duration - remainingTicks + 1;
        if (elapsed == RevolverTiming.cylinderOpenedTick()) {
            server.playSound(null, player, RevolverSounds.OPEN.get(), SoundSource.PLAYERS, 0.57F, 1.0F);
        }
        if (elapsed == RevolverTiming.ejectorPressTick()) {
            server.playSound(null, player, RevolverSounds.EJECT.get(), SoundSource.PLAYERS, 0.56F, 1.0F);
        }

        int seated = reload.getInt(SEATED_ROUNDS);
        if (seated == planned && elapsed == RevolverTiming.cylinderClosedTick(duration)) {
            server.playSound(null, player, RevolverSounds.CLOSE.get(), SoundSource.PLAYERS, 0.65F, 1.0F);
        }
        if (seated < 0 || seated >= planned || elapsed != RevolverTiming.insertionSeatTick(seated)) return;

        Cartridge cartridge = reload.contains(RELOAD_CARTRIDGE)
                ? Cartridge.fromId(reload.getString(RELOAD_CARTRIDGE)) : Cartridge.STANDARD;
        CylinderData cylinder = cylinder(stack);
        // Keep the original plan. A changed selection or missing reserve cancels, never substituting another round.
        if (cartridge == null || cartridge != selectedCartridge(stack) || cylinder.loaded() == profile.capacity()
                || (!player.getAbilities().instabuild && !takeRound(player, cartridge))) {
            user.stopUsingItem();
            return;
        }
        cylinder.seat(cartridge);
        cylinder.write(stack.getOrCreateTag());
        reload.putInt(SEATED_ROUNDS, seated + 1);
        server.playSound(null, player, RevolverSounds.SEAT.get(), SoundSource.PLAYERS, 0.44F, 0.95F + seated * 0.025F);
    }

    @Override
    public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity user) {
        CompoundTag reload = stack.getTagElement(RELOAD);
        int planned = plannedRounds(reload);
        stack.removeTagKey(RELOAD);
        if (level instanceof ServerLevel && user instanceof Player
                && planned > 0 && reload.getInt(SEATED_ROUNDS) == planned && cylinderIndex(stack) != 0) {
            CylinderData cylinder = cylinder(stack);
            cylinder.resetIndex();
            cylinder.write(stack.getOrCreateTag());
        }
        return stack;
    }

    @Override
    public void onStopUsing(ItemStack stack, LivingEntity user, int remainingTicks) {
        stack.removeTagKey(RELOAD);
    }

    private boolean takeRound(Player player, Cartridge cartridge) {
        var item = cartridge.item();
        var inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            if (inventory.getItem(slot).is(item) && !inventory.removeItem(slot, 1).isEmpty()) {
                inventory.setChanged();
                return true;
            }
        }
        return false;
    }

    private boolean discharge(ServerLevel level, Player player, InteractionHand hand, ItemStack stack, boolean self) {
        CylinderData cylinder = cylinder(stack);
        Cartridge cartridge = cylinder.takeNext();
        if (cartridge == null) {
            CompoundTag data = stack.getOrCreateTag();
            data.putInt(DRY_FIRED, drySequence(stack) + 1);
            data.putLong(LAST_DRY, level.getGameTime());
            player.getCooldowns().addCooldown(this, 8);
            level.playSound(null, player, RevolverSounds.DRY.get(), SoundSource.PLAYERS, 0.62F, 1.0F);
            return false;
        }

        FirearmProfile.Tuning tuning = tuning(stack);
        float spread = self ? 0.0F : spreadDegrees(stack, player, 0.0F);
        CompoundTag data = stack.getOrCreateTag();
        cylinder.write(data);
        data.putInt(FIRED, shotSequence(stack) + 1);
        data.putLong(LAST_SHOT, level.getGameTime());
        data.putByte(LAST_SHOT_CARTRIDGE, cartridge.code());
        data.putBoolean(LAST_SHOT_SELF, self);
        player.getCooldowns().addCooldown(this, tuning.cycleTicks());
        player.awardStat(Stats.ITEM_USED.get(this));

        Vec3 eye = player.getEyePosition();
        Vec3 forward = player.getLookAngle();
        FirearmProfile.ShotPattern pattern = tuning.pattern(cartridge);
        double muzzleDistance = self ? 0.0D : 0.85D;
        List<GunAttachmentNetwork.VisualRay> visualRays = List.of();
        if (self) {
            if (pattern.samples() > 0 && !player.getAbilities().invulnerable
                    && player.hurt(damageSource(level, player, true), pattern.damage())) {
                RevolverFeedback.hitSelf(level, player, eye, forward, cartridge);
                if (player.isAlive() && player instanceof net.minecraft.server.level.ServerPlayer sp) {
                    applySelfShotShockLucidity(sp, true);
                }
            } else if (cartridge == Cartridge.BLANK && player instanceof net.minecraft.server.level.ServerPlayer sp) {
                applySelfShotShockLucidity(sp, false);
            }
        } else if (pattern.samples() > 0) {
            visualRays = new java.util.ArrayList<>(pattern.samples());
            muzzleDistance = Math.min(muzzleDistance, fireForward(level, player, stack, cartridge, pattern, spread, eye, forward, visualRays));
        }
        RevolverFeedback.discharge(level, player, hand, eye, forward, muzzleDistance, profile.report().get(), cartridge, visualRays);
        return true;
    }

    private double fireForward(ServerLevel level, Player player, ItemStack gunStack, Cartridge cartridge, FirearmProfile.ShotPattern pattern,
                               float spread, Vec3 eye, Vec3 forward, List<GunAttachmentNetwork.VisualRay> visualRays) {
        Vec3 aim = sampleDirection(level, forward, spread);
        Map<Entity, EntityImpact> targets = new LinkedHashMap<>();
        Map<BlockPos, BlockHitResult> blocks = new LinkedHashMap<>();
        double clearDistance = pattern.range();
        boolean hasPearlWeight = dev.twilightwonderland.lake.DivingPearlWeightItem.isInstalled(gunStack);
        boolean lowSen = dev.twilightwonderland.sen.PlayerSen.get(player) <= dev.twilightwonderland.config.WonderlandConfig.LOW_SEN_THRESHOLD.get();
        Vec3 sonarPoint = null;
        for (int i = 0; i < pattern.samples(); i++) {
            Vec3 direction = i == 0 ? aim : sampleDirection(level, aim, pattern.additionalSpread());
            Trace trace = trace(level, player, eye, direction, pattern.range());
            if (i == 0) {
                clearDistance = eye.distanceTo(trace.end());
                if (cartridge == Cartridge.TRACER) {
                    sonarPoint = detectWaterSonarPoint(level, player, eye, trace.end());
                }
            }
            visualRays.add(new GunAttachmentNetwork.VisualRay(
                    trace.end(),
                    trace.block() != null ? trace.block().getBlockPos() : null,
                    trace.block() != null ? trace.block().getDirection() : null,
                    trace.target() != null));
            if (trace.target() != null) {
                Entity target = trace.target();
                Entity recipient = target instanceof PartEntity<?> part ? part.getParent() : target;
                targets.merge(recipient, new EntityImpact(target, trace.end(), 1), (first, next) -> first.addSample());
            } else if (trace.block() != null) {
                blocks.putIfAbsent(trace.block().getBlockPos(), trace.block());
            }
        }

        if (!targets.isEmpty()) {
            DamageSource damage = damageSource(level, player, false);
            targets.forEach((recipient, impact) -> {
                if (!(recipient instanceof Player other) || player.canHarmPlayer(other)) {
                    float amount = pattern.damageForHits(impact.samples());
                    // Brine-Salt Cartridges pierce armored Twilight Forest foes and resonate at Low SEN.
                    if (cartridge == Cartridge.BRINE && recipient instanceof LivingEntity living) {
                        float armorPierce = Math.min(10.0F, living.getArmorValue() * 0.50F);
                        amount += lowSen ? armorPierce * 1.30F + 4.0F : armorPierce;
                    }
                    // Abyssal Mercury Weight enables hydro-cavitation damage bonus underwater.
                    if (hasPearlWeight && (player.isInWater() || recipient.isInWater())) {
                        amount *= dev.twilightwonderland.lake.DivingPearlWeightItem.UNDERWATER_DAMAGE_MULTIPLIER;
                    }
                    boolean hitLanded = dev.twilightwonderland.timestop.TimeStopSystem.tryBankFrozenHit(
                            impact.target(), damage, amount)
                            || impact.target().hurt(damage, amount);
                    if (hitLanded) {
                        RevolverFeedback.hitEntity(level, player, impact.point());
                        if (cartridge == Cartridge.BRINE) {
                            level.sendParticles(net.minecraft.core.particles.ParticleTypes.GLOW,
                                    impact.point().x, impact.point().y, impact.point().z,
                                    10, 0.25D, 0.25D, 0.25D, 0.04D);
                        }
                    }
                }
            });
        }
        for (BlockHitResult block : blocks.values()) RevolverFeedback.hitBlock(level, player, block);
        if (sonarPoint != null && player instanceof net.minecraft.server.level.ServerPlayer serverPlayer) {
            dev.twilightwonderland.lake.LakeSonarNetwork.triggerTracerSonar(level, serverPlayer, sonarPoint, hasPearlWeight);
        }
        return clearDistance;
    }

    @Nullable
    private static Vec3 detectWaterSonarPoint(ServerLevel level, Player shooter, Vec3 start, Vec3 end) {
        if (shooter.isInWater()) {
            return end;
        }
        BlockHitResult fluidHit = level.clip(new ClipContext(start, end,
                ClipContext.Block.OUTLINE, ClipContext.Fluid.WATER, shooter));
        if (fluidHit.getType() == HitResult.Type.BLOCK
                && level.getFluidState(fluidHit.getBlockPos()).is(net.minecraft.tags.FluidTags.WATER)) {
            return end.distanceToSqr(start) > fluidHit.getLocation().distanceToSqr(start) ? end : fluidHit.getLocation();
        }
        if (level.getFluidState(BlockPos.containing(end)).is(net.minecraft.tags.FluidTags.WATER)) {
            return end;
        }
        return null;
    }

    private static Vec3 sampleDirection(ServerLevel level, Vec3 aim, float spread) {
        return spread > 0.0F ? RevolverTiming.sampleDirection(aim, spread,
                level.getRandom().nextDouble(), level.getRandom().nextDouble()) : aim;
    }

    private static Trace trace(ServerLevel level, Player player, Vec3 eye, Vec3 aim, double range) {
        BlockHitResult block = level.clip(new ClipContext(eye, eye.add(aim.scale(range)),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        Vec3 end = block.getLocation();
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(level, player, eye, end,
                new AABB(eye, end).inflate(1.0), entity -> entity.isPickable() && !entity.isSpectator(), ENTITY_HIT_MARGIN);
        if (hit == null) return new Trace(end, block.getType() == HitResult.Type.BLOCK ? block : null, null);

        // This ProjectileUtil overload chooses the nearest hitbox but reports the entity's origin, not contact.
        Entity target = hit.getEntity();
        Vec3 contact = target.getBoundingBox().inflate(ENTITY_HIT_MARGIN).clip(eye, end).orElse(end);
        return new Trace(contact, null, target);
    }

    private DamageSource damageSource(ServerLevel level, Player player, boolean self) {
        var registry = level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE);
        if (self) {
            var selfHolder = registry.getHolder(SELF_DAMAGE_TYPE)
                    .orElseGet(() -> registry.getHolderOrThrow(profile.damageType()));
            return new DamageSource(selfHolder);
        }
        return new DamageSource(registry.getHolderOrThrow(profile.damageType()), player);
    }

    /**
     * Black-Souls / roulette shock lucidity: pulling the trigger against your own temple on a blank
     * (when low SEN or during meltdown) or surviving a live round jolts you violently awake.
     */
    private static void applySelfShotShockLucidity(net.minecraft.server.level.ServerPlayer player, boolean live) {
        long now = player.serverLevel().getGameTime();
        long last = LAST_SELF_LUCIDITY.getOrDefault(player.getUUID(), -9999L);
        if (now - last < SELF_LUCIDITY_COOLDOWN_TICKS && !live) return;

        int sen = dev.twilightwonderland.sen.PlayerSen.get(player);
        int threshold = dev.twilightwonderland.config.WonderlandConfig.LOW_SEN_THRESHOLD.get();
        boolean rewinding = dev.twilightwonderland.companion.CompanionVessel.record(player).rewinding();
        if (!live && sen > threshold && !rewinding) return;

        LAST_SELF_LUCIDITY.put(player.getUUID(), now);
        int nextSen = live ? Math.min(100, sen + 28) : Math.min(Math.max(sen, 45), sen + 14);
        if (nextSen > sen) {
            dev.twilightwonderland.sen.PlayerSen.set(player, nextSen);
        }
        player.removeEffect(net.minecraft.world.effect.MobEffects.CONFUSION);
        player.removeEffect(net.minecraft.world.effect.MobEffects.DARKNESS);
        String key = live
                ? "message.twilight_wonderland.revolver_self_lucidity.live"
                : "message.twilight_wonderland.revolver_self_lucidity.blank";
        player.displayClientMessage(net.minecraft.network.chat.Component.translatable(key)
                .withStyle(live ? net.minecraft.ChatFormatting.DARK_RED : net.minecraft.ChatFormatting.GRAY,
                        net.minecraft.ChatFormatting.ITALIC), true);
    }

    private record Trace(Vec3 end, @Nullable BlockHitResult block, @Nullable Entity target) {}

    private record EntityImpact(Entity target, Vec3 point, int samples) {
        EntityImpact addSample() {
            return new EntityImpact(target, point, samples + 1);
        }
    }

    @Override
    public void initializeClient(Consumer<IClientItemExtensions> consumer) {
        consumer.accept(new IClientItemExtensions() {
            @Override
            public HumanoidModel.ArmPose getArmPose(LivingEntity entity, InteractionHand hand, ItemStack stack) {
                if (!stack.isEmpty() && entity.isUsingItem() && entity.getUsedItemHand() == hand) {
                    return HumanoidModel.ArmPose.CROSSBOW_CHARGE;
                }
                return HumanoidModel.ArmPose.BOW_AND_ARROW;
            }
        });
    }

    @Override
    public Multimap<Attribute, AttributeModifier> getAttributeModifiers(EquipmentSlot slot, ItemStack stack) {
        if (slot == EquipmentSlot.MAINHAND) {
            double damage = 0.0;
            for (GunAttachmentSlot mount : profile.slots()) {
                ItemStack installed = GunAttachments.get(stack, mount);
                if (installed.getItem() instanceof GunAttachment attachment) damage += attachment.meleeBonus(installed);
            }
            if (damage != 0.0) return meleeModifiers(damage, -2.4);
        }
        return super.getAttributeModifiers(slot, stack);
    }
}
