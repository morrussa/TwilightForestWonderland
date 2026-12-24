package dev.twilightwonderland.town;

import dev.twilightwonderland.WonderlandLevels;
import dev.twilightwonderland.bond.NpcBondManager;
import dev.twilightwonderland.bond.WonderlandNpc;
import dev.twilightwonderland.config.WonderlandConfig;
import dev.twilightwonderland.decor.TeaSeat;
import dev.twilightwonderland.sen.PlayerSen;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.LookAtTradingPlayerGoal;
import net.minecraft.world.entity.ai.goal.TradeWithPlayerGoal;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.EnumSet;

/** A mortal shopkeeper, with a shop and a ledger of its own. No village POIs or bed claims. */
public final class Capfolk extends AbstractVillager {
    private static final EntityDataAccessor<Integer> JOB = SynchedEntityData.defineId(Capfolk.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Byte> TASK = SynchedEntityData.defineId(Capfolk.class, EntityDataSerializers.BYTE);
    private static final byte IDLE = 0, TEA = 1, WORK = 2;
    private static final TownAddress[] JOBS = TownAddress.values();
    private static final int RESTOCK_DELAY = 12000;
    @Nullable private BlockPos anchor;
    private long restockAt;
    private long servedShift = -1;

    public Capfolk(EntityType<? extends Capfolk> type, Level level) {
        super(type, level);
        setPersistenceRequired();
    }

    public static AttributeSupplier.Builder attributes() {
        return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, 20).add(Attributes.MOVEMENT_SPEED, .31)
                .add(Attributes.FOLLOW_RANGE, 40);
    }

    @Override protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(JOB, 0);
        entityData.define(TASK, IDLE);
    }

    @Override protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new TradeWithPlayerGoal(this));
        goalSelector.addGoal(1, new LookAtTradingPlayerGoal(this));
        goalSelector.addGoal(2, new WalkTheTower());
        goalSelector.addGoal(3, new LookAtPlayerGoal(this, Player.class, 5, .12F));
        goalSelector.addGoal(4, new LookAtPlayerGoal(this, Capfolk.class, 6, .12F));
    }

    void setHome(BlockPos base, TownAddress job) {
        anchor = base.immutable();
        entityData.set(JOB, job.ordinal());
        offers = null;
    }

    public TownAddress address() { return JOBS[entityData.get(JOB)]; }
    public boolean atTea() { return entityData.get(TASK) == TEA; }
    public boolean working() { return entityData.get(TASK) == WORK; }
    @Override protected Component getTypeName() { return Component.translatable(address().key()); }
    @Override protected float getStandingEyeHeight(Pose pose, EntityDimensions size) { return 1.0F; }
    @Override public boolean removeWhenFarAway(double distance) { return false; }
    @Override public AgeableMob getBreedOffspring(ServerLevel level, AgeableMob mate) { return null; }
    @Override protected SoundEvent getHurtSound(DamageSource damage) { return SoundEvents.SPORE_BLOSSOM_HIT; }
    @Override protected SoundEvent getDeathSound() { return SoundEvents.WOOL_BREAK; }
    @Override public SoundEvent getNotifyTradeSound() { return SoundEvents.AMETHYST_BLOCK_CHIME; }
    @Override protected SoundEvent getTradeUpdatedSound(boolean ready) {
        return ready ? SoundEvents.NOTE_BLOCK_BELL.value() : SoundEvents.NOTE_BLOCK_BASS.value();
    }

    @Override public InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (!isAlive() || player.isSpectator() || isBaby()) return InteractionResult.PASS;
        if (level().isClientSide) return InteractionResult.SUCCESS;
        if (player.isShiftKeyDown()) {
            String suffix = PlayerSen.get(player) <= WonderlandConfig.LOW_SEN_THRESHOLD.get() ? ".low" : ".hello";
            player.displayClientMessage(Component.translatable(address().key() + suffix), true);
            getLookControl().setLookAt(player, 30, 30);
            return InteractionResult.CONSUME;
        }
        if (isTrading()) return InteractionResult.CONSUME;
        getNavigation().stop();
        setTradingPlayer(player);
        openTradingScreen(player, getDisplayName(), 1);
        if (!(player.containerMenu instanceof MerchantMenu)) stopTrading();
        else player.awardStat(Stats.TALKED_TO_VILLAGER);
        return InteractionResult.CONSUME;
    }

    @Override public boolean showProgressBar() { return false; }
    @Override public boolean canRestock() { return anchor != null; }
    @Override protected void updateTrades() { TownMarket.stock(address(), getOffers()); }

    @Override protected void rewardTradeXp(MerchantOffer offer) {
        if (restockAt == 0) restockAt = level().getGameTime() + RESTOCK_DELAY;
        var customer = getTradingPlayer();
        int bonusXp = 0;
        if (customer != null && !level().isClientSide) {
            int beforeLv = NpcBondManager.level(customer, WonderlandNpc.SIX_OCLOCK_TOWN);
            int nextBond = NpcBondManager.addBond(customer, WonderlandNpc.SIX_OCLOCK_TOWN, 2);
            int afterLv = NpcBondManager.level(customer, WonderlandNpc.SIX_OCLOCK_TOWN);
            if (afterLv >= 1) bonusXp = afterLv;
            if (afterLv > beforeLv) {
                customer.displayClientMessage(Component.translatable(
                        "message.twilight_wonderland.town.goodwill_up", afterLv, nextBond), true);
            }
        }
        if (offer.shouldRewardExp() && level() instanceof ServerLevel server) {
            ExperienceOrb.award(server, position(), 1 + bonusXp + random.nextInt(3));
        }
    }

    @Override protected void customServerAiStep() {
        super.customServerAiStep();
        var customer = getTradingPlayer();
        if (customer != null && (!customer.isAlive() || customer.level() != level() || distanceToSqr(customer) > 16
                || !(customer.containerMenu instanceof MerchantMenu) || isInWater() || hurtTime > 0)) stopTrading();
        if (anchor == null || !WonderlandLevels.isWonderland(level()) || (tickCount + getId()) % 10 != 0) return;
        var job = address();
        boolean tea = getVehicle() instanceof TeaSeat ||
                anchor.offset(job.destination(TownAddress.Activity.TEA)).closerToCenterThan(position(), 1.8);
        boolean home = anchor.offset(job.shop()).closerToCenterThan(position(), 1.8);
        entityData.set(TASK, isTrading() ? IDLE : tea ? TEA : home ? WORK : IDLE);
        if (working() && (tickCount + getId()) % 180 == 0) {
            var counter = anchor.offset(job.shop()).relative(job.facing().getOpposite());
            getLookControl().setLookAt(counter.getX() + .5, counter.getY() + .5, counter.getZ() + .5);
            playSound(workSound(job), .32F, 1.12F);
        }
        if (restockAt != 0 && level().getGameTime() >= restockAt && !isTrading() && home) {
            getOffers().forEach(MerchantOffer::resetUses);
            restockAt = 0;
            playSound(SoundEvents.BARREL_CLOSE, .35F, 1.35F);
        }
    }

    private static SoundEvent workSound(TownAddress job) {
        return switch (job) {
            case FLORIST -> SoundEvents.FLOWERING_AZALEA_PLACE;
            case APOTHECARY -> SoundEvents.BREWING_STAND_BREW;
            case COLLECTOR -> SoundEvents.NOTE_BLOCK_CHIME.value();
            case BAKER -> SoundEvents.FURNACE_FIRE_CRACKLE;
            case TAILOR -> SoundEvents.VILLAGER_WORK_SHEPHERD;
            case POSTMASTER -> SoundEvents.BOOK_PAGE_TURN;
            case GROWER -> SoundEvents.COMPOSTER_FILL;
        };
    }

    @Override public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putString("Trade", address().getSerializedName());
        if (anchor != null) tag.putLong("Tower", anchor.asLong());
        tag.putLong("RestockAt", restockAt);
        tag.putLong("TeaShift", servedShift);
    }

    @Override public void readAdditionalSaveData(CompoundTag tag) {
        entityData.set(JOB, TownAddress.byId(tag.getString("Trade")).ordinal());
        anchor = tag.contains("Tower", Tag.TAG_LONG) ? BlockPos.of(tag.getLong("Tower")) : null;
        restockAt = tag.getLong("RestockAt");
        servedShift = tag.contains("TeaShift") ? tag.getLong("TeaShift") : -1;
        super.readAdditionalSaveData(tag);
    }

    /** Route via the shared landings. If a player dismantles a bridge, wait and retry;
     * never teleport through a wall, paste a new bridge, or take a shortcut off a balcony. */
    private final class WalkTheTower extends Goal {
        private BlockPos target;
        private int retry;

        WalkTheTower() { setFlags(EnumSet.of(Flag.MOVE)); }
        @Override public boolean canUse() {
            return anchor != null && !isTrading() && !isPassenger() && WonderlandLevels.isWonderland(level());
        }
        @Override public boolean canContinueToUse() { return canUse(); }
        @Override public boolean requiresUpdateEveryTick() { return true; }
        @Override public void stop() {
            getNavigation().stop();
            target = null;
        }

        @Override public void tick() {
            if (tickCount < retry) return;
            retry = tickCount + 10;
            var job = address();
            var activity = job.activity(level().getGameTime(), level().isRaining() || hurtTime > 0);
            var destination = job.destination(activity);
            if (anchor.offset(destination).closerToCenterThan(position(), 1.05)) {
                if (!getNavigation().isDone()) getNavigation().stop();
                if (activity == TownAddress.Activity.TEA) {
                    if (!getLookControl().isLookingAtTarget()) {
                        getLookControl().setLookAt(anchor.getX() + .5, getEyeY(), anchor.getZ() + 23.5);
                    }
                    long shift = level().getGameTime() / TownAddress.CYCLE;
                    var chair = anchor.offset(job.chair());
                    if (servedShift != shift && level().hasChunkAt(chair) && level().isEmptyBlock(chair.relative(
                            job.chair().getX() < 0 ? net.minecraft.core.Direction.WEST : net.minecraft.core.Direction.EAST))
                            && TeaSeat.sit(Capfolk.this, chair)) {
                        servedShift = shift;
                        entityData.set(TASK, TEA);
                    }
                }
                return;
            }
            var next = TownAddress.waypoint(anchor, position(), destination);
            if (next.equals(target) && !getNavigation().isDone()) return;
            target = next;
            if (!level().hasChunkAt(next)) {
                getNavigation().stop();
                retry = tickCount + 60;
                return;
            }
            var path = getNavigation().createPath(next, 0);
            if (path == null || !path.canReach() || !getNavigation().moveTo(path, 1.0)) {
                getNavigation().stop();
                retry = tickCount + 60;
            }
        }
    }
}
