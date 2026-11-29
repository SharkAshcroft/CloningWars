package com.clonewars.streamend.entity;

import java.util.Optional;
import java.util.UUID;

import javax.annotation.Nullable;

import com.clonewars.streamend.ai.CloneBehavior;
import com.clonewars.streamend.ai.CloneOrders;
import com.clonewars.streamend.ai.TargetPolicy;
import com.clonewars.streamend.ai.curiosity.InterestMemory;
import com.clonewars.streamend.clone.Aggression;
import com.clonewars.streamend.menu.CloneInventoryMenu;
import com.clonewars.streamend.remote.RemoteControl;
import com.clonewars.streamend.remote.RemoteDriver;
import com.clonewars.streamend.remote.RemoteInput;
import com.clonewars.streamend.entity.ai.AvoidBlastGoal;
import com.clonewars.streamend.entity.ai.EmoteGoal;
import com.clonewars.streamend.entity.ai.ChestInteractGoal;
import com.clonewars.streamend.entity.ai.CloneArsenal;
import com.clonewars.streamend.entity.ai.CloneAttackGoal;
import com.clonewars.streamend.entity.ai.CloneBowGoal;
import com.clonewars.streamend.entity.ai.CloneRetreatGoal;
import com.clonewars.streamend.entity.ai.CloneTargeting;
import com.clonewars.streamend.entity.ai.CuriosityGoal;
import com.clonewars.streamend.entity.ai.FidgetGoal;
import com.clonewars.streamend.entity.ai.HideBehindOwnerGoal;
import com.clonewars.streamend.entity.ai.LookAroundGoal;
import com.clonewars.streamend.entity.ai.MimicOwnerGoal;
import com.clonewars.streamend.entity.ai.SneakSpamGoal;
import com.clonewars.streamend.entity.ai.GuardGoal;
import com.clonewars.streamend.entity.ai.PatrolGoal;
import com.clonewars.streamend.entity.ai.PickupGoal;
import com.clonewars.streamend.entity.ai.ReturnHomeGoal;
import com.clonewars.streamend.entity.ai.StayGoal;
import com.clonewars.streamend.entity.ai.WanderGoal;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.food.FoodProperties;
import com.clonewars.streamend.remote.CloneActor;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import com.clonewars.streamend.clone.CloneManager;
import com.clonewars.streamend.clone.CloneMode;
import com.clonewars.streamend.clone.Notifier;
import com.clonewars.streamend.clone.storage.CloneStorage;
import com.clonewars.streamend.clone.storage.StorageResult;
import com.clonewars.streamend.config.ServerConfig;
import com.clonewars.streamend.tank.TankLogic;
import com.clonewars.streamend.entity.ai.FollowOwnerCloneGoal;
import com.clonewars.streamend.item.GeneticSamplerItem;
import com.clonewars.streamend.skin.SkinResult;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.OpenDoorGoal;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DiggerItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;

/**
 * A player-like NPC (not a Player). Its identity (cloneId), owner and skin are separate things: several clones
 * can share one skin, and changing the skin never touches identity, inventory, equipment or health.
 * Stage 2 gives it identity, ownership, skin, a 36-slot inventory and persistence; behaviour comes in Stage 4.
 */
public class CloneEntity extends PathfinderMob {
    public static final int INVENTORY_SIZE = 36;   // a player's: nine hotbar slots, then three rows of nine

    private static final EntityDataAccessor<Optional<UUID>> DATA_CLONE_ID =
            SynchedEntityData.defineId(CloneEntity.class, EntityDataSerializers.OPTIONAL_UUID);
    private static final EntityDataAccessor<String> DATA_SKIN_URL =
            SynchedEntityData.defineId(CloneEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Integer> DATA_MODE =
            SynchedEntityData.defineId(CloneEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> DATA_SKIN_SLIM =
            SynchedEntityData.defineId(CloneEntity.class, EntityDataSerializers.BOOLEAN);

    /** Server-only. */
    @Nullable
    private UUID ownerId;
    /** Provider-qualified skin identity (what was asked for), persisted. */
    private String skinIdentity = "";
    /** What was asked for, as "provider|input" (e.g. "auto|Notch"), so a failed or outdated skin can be looked up again. */
    private String skinRequest = "";
    private boolean skinRetryDone;
    private int emergencyCooldown;
    private final CloneInventory inventory = new CloneInventory(this);

    // ---- companion AI state (decisions live in the ai package, behaviours in entity/ai) ----
    private final CloneOrders orders = new CloneOrders();
    private boolean hold;
    private boolean assist = true;
    private Aggression aggression = Aggression.DEFENSIVE;
    private boolean curious = true;
    private CloneBehavior.Activity activity = CloneBehavior.Activity.MODE;
    private double targetScore;
    private int lastTargetSwitch;
    private boolean curiosityActive;
    private boolean curiosityInterrupt;
    private long curiosityReadyAt;
    private final InterestMemory interest = new InterestMemory();
    private int targetingPausedUntil;
    /** Who is currently playing with the sneak pose (a scare, mimicry, the sneak spam); runtime only. Curiosity uses {@link #isCuriosityActive()}. */
    @Nullable
    private Object sneakClaim;
    private float sprintHeading;
    private int lastSprintHopTick = -100;

    /** Set in {@link #registerGoals()}, which the Mob constructor calls, so it must not have an initializer here. */
    @Nullable
    private ChestInteractGoal chestGoal;

    public CloneEntity(EntityType<? extends CloneEntity> type, Level level) {
        super(type, level);
        setPersistenceRequired();
        if (getNavigation() instanceof GroundPathNavigation ground) {
            ground.setCanOpenDoors(true);   // a following clone must be able to get through closed doors
        }
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            setDropChance(slot, 2.0F);   // > 1.0 means "always drops", even when not killed by a player
        }
    }

    public static AttributeSupplier.Builder createAttributes() {
        return PathfinderMob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 20.0)
                .add(Attributes.MOVEMENT_SPEED, 0.3)
                .add(Attributes.ATTACK_DAMAGE, 1.0)
                .add(Attributes.FOLLOW_RANGE, 32.0);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_CLONE_ID, Optional.empty());
        builder.define(DATA_SKIN_URL, "");
        builder.define(DATA_SKIN_SLIM, false);
        builder.define(DATA_MODE, CloneMode.IDLE.ordinal());
    }

    @Override
    protected void registerGoals() {
        // Lower number = more important. Which one actually runs is decided by CloneBehavior (retreat > combat > returning > curiosity > mode).
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new OpenDoorGoal(this, true));
        goalSelector.addGoal(1, new AvoidBlastGoal(this));   // a creeper about to blow or a lit TNT: sprint-jumps away, even in the middle of a fight
        goalSelector.addGoal(2, new CloneRetreatGoal(this));
        goalSelector.addGoal(2, new CloneBowGoal(this));      // far enemies (and always creepers): bow and arrows from the inventory
        goalSelector.addGoal(3, new CloneAttackGoal(this));
        goalSelector.addGoal(4, new ReturnHomeGoal(this));
        goalSelector.addGoal(5, new CuriosityGoal(this));
        goalSelector.addGoal(6, new EmoteGoal(this));   // greets its owner, celebrates a win, worries when they are hurt, and now and then a small gesture
        goalSelector.addGoal(6, new PickupGoal(this));
        chestGoal = new ChestInteractGoal(this);   // walks up to a chest now and then, swings its arm and has a look inside (for show only)
        goalSelector.addGoal(6, chestGoal);
        goalSelector.addGoal(7, new PatrolGoal(this));
        goalSelector.addGoal(8, new GuardGoal(this));
        goalSelector.addGoal(8, new HideBehindOwnerGoal(this));   // scared of a creeper or lit TNT: ducks behind the owner instead of just following
        goalSelector.addGoal(9, new FollowOwnerCloneGoal(this, 1.0));
        goalSelector.addGoal(10, new StayGoal(this));
        goalSelector.addGoal(10, new FidgetGoal(this));
        goalSelector.addGoal(11, new SneakSpamGoal(this));
        goalSelector.addGoal(11, new WanderGoal(this));
        goalSelector.addGoal(12, new LookAroundGoal(this));   // looks at nearby players, animals, mobs and items, or glances about, instead of staring at nothing
        goalSelector.addGoal(14, new MimicOwnerGoal(this));   // copies the owner's sneak and jump a moment late (no movement or look control, runs beside the rest)
    }

    // ---- identity, owner, skin ----

    /** Called once by the spawn code, before the entity joins the world. */
    public void initializeClone(UUID cloneId, UUID owner, Component name, double maxHealth, double attackDamage) {
        entityData.set(DATA_CLONE_ID, Optional.of(cloneId));
        this.ownerId = owner;
        setCustomName(name);
        setCustomNameVisible(true);
        getAttribute(Attributes.MAX_HEALTH).setBaseValue(maxHealth);
        getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(attackDamage);
        setHealth((float) maxHealth);
    }

    public Optional<UUID> getCloneId() {
        return entityData.get(DATA_CLONE_ID);
    }

    @Nullable
    public UUID getOwnerId() {
        return ownerId;
    }

    public boolean isOwnedBy(Player player) {
        return ownerId != null && ownerId.equals(player.getUUID());
    }

    /** What the clone is doing on its own. Saved with the body, so it survives storing, deploying and reloading. */
    public CloneMode getMode() {
        return CloneMode.byOrdinal(entityData.get(DATA_MODE));
    }

    /** Server side: use {@link CloneManager#setMode}, which also keeps the registry's lifecycle state in step. */
    public void setMode(CloneMode mode) {
        entityData.set(DATA_MODE, mode.ordinal());
        getNavigation().stop();
        setShiftKeyDown(false);
        requestCuriosityInterrupt();   // a new order ends any curious moment
        hold = false;
    }

    // ---- companion AI accessors ----

    public CloneOrders orders() {
        return orders;
    }

    /** Entity event: it just struck something (the client plays the hit animation, see {@link #hitProgress}). */
    public static final byte HIT_EVENT = 100;
    private static final float HIT_ANIMATION_TICKS = 6.0F;
    private int hitStartTick = -1000;   // client only

    // ---- remote control (Stage 5): a player drives it; its own AI is switched off meanwhile ----

    private boolean remoteControlled;
    private RemoteInput remoteInput = RemoteInput.NONE;
    private final RemoteDriver.State remoteState = new RemoteDriver.State();

    public boolean isRemoteControlled() {
        return remoteControlled;
    }

    /** The stand-in the game's own code acts through while this clone is driven (null until the first action, and when nobody drives it). */
    @Nullable
    public CloneActor remoteActor() {
        return remoteState.actor();
    }

    /** Food heals a driven clone: it has no hunger bar, so what a player's meal would restore over time is given at once. */
    @Override
    protected void completeUsingItem() {
        FoodProperties food = remoteControlled && !level().isClientSide ? getUseItem().get(DataComponents.FOOD) : null;
        super.completeUsingItem();
        if (food != null) {
            heal(food.nutrition());
        }
    }

    public void setRemoteInput(RemoteInput input) {
        this.remoteInput = input;
    }

    public void setRemoteControlled(boolean on) {
        if (remoteControlled == on) {
            return;
        }
        remoteControlled = on;
        remoteState.stopMining(this);
        remoteState.reset();
        remoteHotbarSlot = -1;
        setPose(Pose.STANDING);
        if (on) {
            goalSelector.disableControlFlag(Goal.Flag.MOVE);
            goalSelector.disableControlFlag(Goal.Flag.LOOK);
            targetSelector.disableControlFlag(Goal.Flag.TARGET);
            setTarget(null);
            getNavigation().stop();
            stopUsingItem();
            setShiftKeyDown(false);
            setSprinting(false);
            remoteInput = RemoteInput.neutral(getYRot(), getXRot());
        } else {
            goalSelector.enableControlFlag(Goal.Flag.MOVE);
            goalSelector.enableControlFlag(Goal.Flag.LOOK);
            targetSelector.enableControlFlag(Goal.Flag.TARGET);
            remoteInput = RemoteInput.NONE;
            stopUsingItem();
            setShiftKeyDown(false);
            setSprinting(false);
            setJumping(false);
            setZza(0.0F);
            setXxa(0.0F);
        }
    }

    /** The game re-enables every goal control flag every 5 ticks, which would switch the AI back on; a remote controlled clone switches them off again. */
    @Override
    protected void updateControlFlags() {
        super.updateControlFlags();
        if (remoteControlled) {
            goalSelector.disableControlFlag(Goal.Flag.MOVE);
            goalSelector.disableControlFlag(Goal.Flag.LOOK);
        }
    }

    /**
     * A remote controlled clone walks by its player's keys. The move control zeroes the forward input every tick and the AI step cannot be
     * overridden, so the walking is done here, where the movement is applied: the keys and speed noted by {@link RemoteDriver} replace the
     * AI's own.
     */
    @Override
    public void travel(Vec3 travelVector) {
        if (remoteControlled) {
            setSpeed(remoteState.speed());
            super.travel(new Vec3(remoteState.strafe(), travelVector.y, remoteState.forward()));
        } else {
            super.travel(travelVector);
        }
    }

    // ---- sneaking keeps it on the ledge, like a player ----

    private static final double SNEAK_EDGE_STEP = 0.05;
    private static final double SNEAK_MAX_DROP = 0.6;   // a sneaking player will not step off anything higher than this

    /**
     * While it sneaks (remote controlled or on its own: the curious crouch, the mimic, the sneak spam) it will not walk off an edge, the way a
     * sneaking player will not. The sideways movement is shortened a little at a time until there is floor under it again. A jump (moving up) is
     * left alone, so a controlled clone can still jump a gap or off a ledge on purpose.
     */
    @Override
    public void move(MoverType type, Vec3 movement) {
        if (type == MoverType.SELF && isShiftKeyDown() && onGround() && movement.y <= 0.0 && (movement.x != 0.0 || movement.z != 0.0)) {
            movement = keepOnLedge(movement);
        }
        super.move(type, movement);
    }

    private Vec3 keepOnLedge(Vec3 movement) {
        double x = movement.x;
        double z = movement.z;
        double stepX = Math.signum(x) * SNEAK_EDGE_STEP;
        double stepZ = Math.signum(z) * SNEAK_EDGE_STEP;
        while (x != 0.0 && wouldDrop(x, 0.0)) {
            if (Math.abs(x) <= SNEAK_EDGE_STEP) {
                x = 0.0;
                break;
            }
            x -= stepX;
        }
        while (z != 0.0 && wouldDrop(0.0, z)) {
            if (Math.abs(z) <= SNEAK_EDGE_STEP) {
                z = 0.0;
                break;
            }
            z -= stepZ;
        }
        while (x != 0.0 && z != 0.0 && wouldDrop(x, z)) {
            x = Math.abs(x) <= SNEAK_EDGE_STEP ? 0.0 : x - stepX;
            z = Math.abs(z) <= SNEAK_EDGE_STEP ? 0.0 : z - stepZ;
        }
        return new Vec3(x, movement.y, z);
    }

    /** Whether there would be nothing to stand on within {@link #SNEAK_MAX_DROP} below the feet after moving this far sideways. */
    private boolean wouldDrop(double dx, double dz) {
        AABB box = getBoundingBox();
        return level().noCollision(this, new AABB(box.minX + dx, box.minY - SNEAK_MAX_DROP - 1.0E-5, box.minZ + dz, box.maxX + dx, box.minY, box.maxZ + dz));
    }

    // ---- wear and tear: tools and weapons only wear out while a player is driving the clone ----

    /** Damages an item the clone uses, but only while it is remote controlled; on its own it never uses its tools and weapons up. */
    public void wearItem(ItemStack stack, int amount, EquipmentSlot slot) {
        if (remoteControlled && !stack.isEmpty() && stack.isDamageableItem()) {
            stack.hurtAndBreak(amount, this, slot);
        }
    }

    // ---- emotes: something happened that is worth a gesture (a win, the owner coming back); the emote goal plays it when the clone is calm ----

    @Nullable
    private EmoteGoal.Emote pendingEmote;
    private long pendingEmoteUntil;

    public void queueEmote(EmoteGoal.Emote emote) {
        if (pendingEmote == null || level().getGameTime() > pendingEmoteUntil) {
            pendingEmote = emote;
            pendingEmoteUntil = level().getGameTime() + 100;   // if it is too busy for 5 seconds the moment has passed
        }
    }

    @Nullable
    public EmoteGoal.Emote takeEmote(long now) {
        EmoteGoal.Emote emote = now <= pendingEmoteUntil ? pendingEmote : null;
        pendingEmote = null;
        return emote;
    }

    /** Every strike swings the main arm, whichever goal made it, and tells every client to play the hit animation. */
    @Override
    public boolean doHurtTarget(Entity target) {
        swing(InteractionHand.MAIN_HAND);
        if (!level().isClientSide) {
            level().broadcastEntityEvent(this, HIT_EVENT);
        }
        return super.doHurtTarget(target);
    }

    @Override
    public void handleEntityEvent(byte id) {
        if (id == HIT_EVENT) {
            hitStartTick = tickCount;
        } else {
            super.handleEntityEvent(id);
        }
    }

    /** Client: how far the hit animation has got (0 to 1), or 0 when it is not playing. {@code ageInTicks} is tick count plus partial tick. */
    public float hitProgress(float ageInTicks) {
        float progress = (ageInTicks - hitStartTick) / HIT_ANIMATION_TICKS;
        return progress > 0.0F && progress < 1.0F ? progress : 0.0F;
    }

    /** Whether it has a bow and arrows in its inventory (it then also fights creepers, from a distance). */
    public boolean hasBowAndArrows() {
        return CloneArsenal.armedForRange(this);
    }

    public boolean isHolding() {
        return hold;
    }

    /** Hold position: stop walking but keep the mode (and the orders it needs) for when the hold ends. */
    public void setHolding(boolean hold) {
        this.hold = hold;
        if (hold) {
            getNavigation().stop();
        }
    }

    public boolean isAssisting() {
        return assist;
    }

    public void setAssisting(boolean assist) {
        this.assist = assist;
    }

    public Aggression getAggression() {
        return aggression;
    }

    public void setAggression(Aggression aggression) {
        this.aggression = aggression;
        if (aggression == Aggression.PASSIVE) {
            setTarget(null);
        }
    }

    public boolean isCurious() {
        return curious;
    }

    public void setCurious(boolean curious) {
        this.curious = curious;
        if (!curious) {
            requestCuriosityInterrupt();
        }
    }

    public boolean isSitting() {
        return getMode() == CloneMode.SIT;
    }

    public CloneBehavior.Activity getActivity() {
        return activity;
    }

    public InterestMemory interestMemory() {
        return interest;
    }

    public boolean isCuriosityActive() {
        return curiosityActive;
    }

    public void setCuriosityActive(boolean active) {
        this.curiosityActive = active;
    }

    // ---- the sneak pose is shared by several small behaviours, so they take turns with it ----

    public boolean sneakFree() {
        return sneakClaim == null;
    }

    public boolean hasSneakClaim(Object who) {
        return sneakClaim == who;
    }

    /** Takes the sneak if nobody else has it. */
    public boolean claimSneak(Object who) {
        if (sneakClaim == null || sneakClaim == who) {
            sneakClaim = who;
            return true;
        }
        return false;
    }

    /** Takes the sneak even if someone else has it (a scare beats a game). */
    public void takeSneak(Object who) {
        sneakClaim = who;
    }

    public void releaseSneak(Object who) {
        if (sneakClaim == who) {
            sneakClaim = null;
        }
    }

    /** A small cosmetic hop (an excited bounce, an echo of the owner's jump). Does nothing in the air or in water. */
    public void hop(double power) {
        if (!onGround() || isInWater() || isPassenger()) {
            return;
        }
        Vec3 motion = getDeltaMovement();
        setDeltaMovement(motion.x, Math.max(motion.y, power), motion.z);
        hasImpulse = true;
    }

    /**
     * A sprint-jump like a player's: hop after hop with steady speed. Mobs get almost no steering in the air and lose their speed on every landing
     * (ground friction), so a plain jump plus sprint crawled. This sets the horizontal speed itself every tick ({@code speed} blocks per tick, a
     * player's sprint-jump is about 0.3) and jumps whenever it is on the ground. The heading turns toward the target at a limited rate, so it curves
     * like a player instead of snapping, and the body faces the way it goes. Call it every tick while sprint-jumping.
     *
     * @param target     where to go
     * @param followPath aim a few blocks down the navigation path (avoids walls) instead of straight at the target
     */
    public void sprintHop(Vec3 target, double speed, boolean followPath) {
        setSprinting(true);
        if (isInWater() || isPassenger()) {
            return;
        }
        Vec3 aim = target;
        var path = followPath ? getNavigation().getPath() : null;
        if (path != null && !path.isDone()) {
            for (int i = path.getNextNodeIndex(); i < path.getNodeCount(); i++) {
                Vec3 node = Vec3.atBottomCenterOf(path.getNodePos(i));
                aim = node;
                if (node.subtract(position()).horizontalDistanceSqr() >= 3.0 * 3.0 || Math.abs(node.y - getY()) > 1.2) {
                    break;
                }
            }
        }
        double dx = aim.x - getX();
        double dz = aim.z - getZ();
        if (dx * dx + dz * dz < 1.0E-4) {
            return;
        }
        float want = (float) (Math.atan2(dz, dx) * (180.0 / Math.PI)) - 90.0F;
        if (tickCount - lastSprintHopTick > 3) {
            sprintHeading = getYRot();   // a fresh run starts from the way it is already facing
        }
        lastSprintHopTick = tickCount;
        sprintHeading = net.minecraft.util.Mth.approachDegrees(sprintHeading, want, 22.0F);
        double rad = Math.toRadians(sprintHeading);
        setYRot(sprintHeading);
        yBodyRot = sprintHeading;
        setDeltaMovement(-Math.sin(rad) * speed, onGround() ? 0.42 : getDeltaMovement().y, Math.cos(rad) * speed);
        hasImpulse = true;
    }

    /** Asks the current curious moment (if any) to end at once. */
    public void requestCuriosityInterrupt() {
        curiosityInterrupt = true;
    }

    public boolean consumeCuriosityInterrupt() {
        boolean was = curiosityInterrupt;
        curiosityInterrupt = false;
        return was;
    }

    public long curiosityReadyAt() {
        return curiosityReadyAt;
    }

    public void setCuriosityReadyAt(long tick) {
        this.curiosityReadyAt = tick;
    }

    /** Clear target: drops the current target and stops looking for a new one for a few seconds. */
    public void clearTarget(int pauseTicks) {
        setTarget(null);
        targetingPausedUntil = tickCount + pauseTicks;
    }

    public boolean isTargetingPaused() {
        return tickCount < targetingPausedUntil;
    }

    public double getTargetScore() {
        return targetScore;
    }

    public void updateTargetScore(double score) {
        this.targetScore = score;
    }

    public int lastTargetSwitch() {
        return lastTargetSwitch;
    }

    public void noteTargetSwitch(double score) {
        this.targetScore = score;
        this.lastTargetSwitch = tickCount;
    }

    public boolean isCritical() {
        return CloneBehavior.isCritical(getHealth(), getMaxHealth(), ServerConfig.RETREAT_HEALTH_PERCENT.get());
    }

    /** Something is after the clone: it has a target, or a mob hurt it in the last five seconds. */
    public boolean isThreatened() {
        LivingEntity attacker = getLastHurtByMob();
        return getTarget() != null || (attacker != null && attacker.isAlive() && tickCount - getLastHurtByMobTimestamp() < 100);
    }

    /** The spot this clone's current orders are anchored to: the owner for the follow-style modes, otherwise its post, spot or origin. */
    public Vec3 postPosition() {
        CloneMode mode = getMode();
        if (mode.followsOwner()) {
            Player owner = getOwnerPlayer();
            if (owner != null) {
                return owner.position();
            }
        }
        long post = switch (mode) {
            case GUARD -> orders.guardPost();
            case STAY -> orders.stayPost();
            case WANDER -> orders.wanderOrigin();
            default -> CloneOrders.NONE;
        };
        return post == CloneOrders.NONE ? position() : Vec3.atBottomCenterOf(BlockPos.of(post));
    }

    /** How far from {@link #postPosition()} this clone will chase a target. */
    public double leash() {
        return TargetPolicy.leash(getMode(), 24.0, orders.guardRadius(), ServerConfig.STAY_RADIUS.get(), ServerConfig.WANDER_RADIUS.get());
    }

    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        if (remoteControlled) {
            RemoteDriver.drive(this, remoteInput, remoteState);   // looks, jumps, attacks, uses what it holds; the walking itself is in travel()
        }
        if (tickCount % 5 == 0 && !remoteControlled) {
            CloneTargeting.update(this);
        }
        if (tickCount % 5 == 0) {
            LivingEntity target = getTarget();
            boolean hasTarget = target != null && target.isAlive();
            boolean inLeash = hasTarget && TargetPolicy.withinLeash(target.position().distanceTo(postPosition()), leash());
            activity = CloneBehavior.choose(new CloneBehavior.Inputs(getMode(), hold, hasTarget, inLeash, isCritical(), isThreatened(),
                    curiosityActive, ServerConfig.CURIOSITY_ENABLED.get() && curious));
        }
    }

    /** The owner, if they are online in this dimension. */
    @Nullable
    public Player getOwnerPlayer() {
        return ownerId == null ? null : level().getPlayerByUUID(ownerId);
    }

    public String getSkinUrl() {
        return entityData.get(DATA_SKIN_URL);
    }

    public boolean isSlimSkin() {
        return entityData.get(DATA_SKIN_SLIM);
    }

    public String getSkinIdentity() {
        return skinIdentity;
    }

    /** Records which skin was requested even if it could not be resolved (so it can be retried later). */
    public void setSkinIdentity(String identity) {
        this.skinIdentity = identity == null ? "" : identity;
    }

    public String getSkinRequest() {
        return skinRequest;
    }

    public void setSkinRequest(String request) {
        this.skinRequest = request == null ? "" : request;
    }

    /** Applies a resolved skin. Only the skin changes: identity, inventory, equipment and health are untouched. */
    public void applySkin(SkinResult skin, String request) {
        if (skin == null || !skin.hasTexture()) {
            return;
        }
        entityData.set(DATA_SKIN_URL, skin.textureUrl());
        entityData.set(DATA_SKIN_SLIM, skin.slim());
        this.skinIdentity = skin.identity();
        setSkinRequest(request);
    }

    public SimpleContainer getInventory() {
        return inventory;
    }

    // ---- interaction ----

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        ItemStack held = player.getItemInHand(hand);
        if (held.getItem() instanceof GeneticSamplerItem) {
            return InteractionResult.PASS;   // let the sampler take its sample instead of opening the inventory
        }
        if (level().isClientSide) {
            return InteractionResult.SUCCESS;
        }
        if (!(player instanceof ServerPlayer serverPlayer)) {
            return InteractionResult.PASS;
        }
        if (!isOwnedBy(player)) {
            serverPlayer.displayClientMessage(Component.translatable("message.clonewars.clone.not_owner"), true);
            return InteractionResult.CONSUME;
        }
        if (!player.isShiftKeyDown()) {   // sneak + use always opens the inventory, even with an item in hand
            EquipmentSlot slot = equipSlotFor(held);
            if (slot != null) {
                equipFrom(serverPlayer, held, slot);
                return InteractionResult.CONSUME;
            }
            if (held.isEmpty()) {
                // an empty hand gives the simplest order without a command: each click moves on to the next one
                CloneMode next = nextQuickMode(getMode());
                if (next == CloneMode.GUARD) {
                    orders.setGuard(blockPosition().asLong(), ServerConfig.GUARD_RADIUS.get());   // guard right here, not at an old post
                }
                CloneManager.applyMode(this, next);
                serverPlayer.displayClientMessage(Component.translatable("message.clonewars.clone.mode_set", getDisplayName(),
                        Component.translatable(next.translationKey())), true);
                return InteractionResult.CONSUME;
            }
        }
        openInventory(serverPlayer);
        return InteractionResult.CONSUME;
    }

    /** Opens this clone's inventory screen for the player. */
    public void openInventory(ServerPlayer serverPlayer) {
        boolean remote = RemoteControl.controls(serverPlayer.getUUID(), this);
        int selected = RemoteControl.selectedSlot(serverPlayer.getUUID());
        serverPlayer.openMenu(new SimpleMenuProvider(
                (containerId, playerInventory, p) -> new CloneInventoryMenu(containerId, playerInventory, this),
                getDisplayName()), buf -> {
                    buf.writeInt(getId());
                    buf.writeBoolean(remote);
                    buf.writeInt(selected);
                });
    }

    /** Throws an item from in front of its eyes, the way a player drops one; it cannot be picked up again for two seconds. */
    public void throwItem(ItemStack stack) {
        if (stack.isEmpty()) {
            return;
        }
        ItemEntity item = new ItemEntity(level(), getX(), getEyeY() - 0.3, getZ(), stack.copy());
        Vec3 look = getViewVector(1.0F);
        item.setDeltaMovement(look.x * 0.3, look.y * 0.3 + 0.1, look.z * 0.3);
        item.setPickUpDelay(40);
        item.setThrower(this);
        level().addFreshEntity(item);
    }

    /** While remote controlled: which hotbar slot is its held item (that slot is empty in the inventory), or -1. */
    private int remoteHotbarSlot = -1;

    public int remoteHotbarSlot() {
        return remoteHotbarSlot;
    }

    public void setRemoteHotbarSlot(int slot) {
        this.remoteHotbarSlot = slot;
    }

    /** Crouching lowers the eyes (and so the camera of whoever is controlling it), like a player's. */
    @Override
    protected EntityDimensions getDefaultDimensions(Pose pose) {
        EntityDimensions dimensions = super.getDefaultDimensions(pose);
        return pose == Pose.CROUCHING ? dimensions.withEyeHeight(dimensions.eyeHeight() * 0.78F) : dimensions;
    }

    /** The modes an empty-hand click cycles through: follow me, stay here, wander about here, guard here, collect items. */
    private static CloneMode nextQuickMode(CloneMode current) {
        return switch (current) {
            case FOLLOW -> CloneMode.STAY;
            case STAY -> CloneMode.WANDER;
            case WANDER -> CloneMode.GUARD;
            case GUARD -> CloneMode.PICKUP;
            default -> CloneMode.FOLLOW;
        };
    }

    /** Which equipment slot a held item belongs in, or null if it is not something a clone can wear or wield. */
    @Nullable
    private EquipmentSlot equipSlotFor(ItemStack stack) {   // instance method: Mob.getEquipmentSlotForItem is not static in 1.21.1
        if (stack.isEmpty()) {
            return null;
        }
        if (stack.getItem() instanceof ShieldItem) {
            return EquipmentSlot.OFFHAND;
        }
        EquipmentSlot slot = getEquipmentSlotForItem(stack);
        if (slot.getType() == EquipmentSlot.Type.HUMANOID_ARMOR) {
            return slot;
        }
        Item item = stack.getItem();
        if (item instanceof SwordItem || item instanceof DiggerItem || item instanceof ProjectileWeaponItem || item instanceof TridentItem) {
            return EquipmentSlot.MAINHAND;
        }
        return null;
    }

    /** Equips one item from the player's hand; whatever was there before goes back to the player. */
    private void equipFrom(ServerPlayer player, ItemStack held, EquipmentSlot slot) {
        ItemStack previous = getItemBySlot(slot);
        setItemSlot(slot, held.copyWithCount(1));
        if (!player.getAbilities().instabuild) {
            held.shrink(1);
        }
        if (!previous.isEmpty() && !player.getInventory().add(previous)) {
            player.drop(previous, false);
        }
        player.displayClientMessage(Component.translatable("message.clonewars.clone.equipped", getDisplayName(), getItemBySlot(slot).getHoverName()), true);
    }

    /** Hands all worn and held equipment to the player (the inventory screen has no equipment slots yet). */
    public void returnEquipmentTo(Player player) {
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            ItemStack stack = getItemBySlot(slot);
            if (!stack.isEmpty()) {
                setItemSlot(slot, ItemStack.EMPTY);
                if (!player.getInventory().add(stack)) {
                    player.drop(stack, false);
                }
            }
        }
    }

    // ---- lifecycle ----

    @Override
    public boolean removeWhenFarAway(double distanceToClosestPlayer) {
        return false;
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide) {
            return;
        }
        if (tickCount % 200 == 0) {
            CloneManager.syncRecord(this);
        }
        if (!skinRetryDone && tickCount >= 100) {
            skinRetryDone = true;   // once per load: a clone stuck on the default skin (outage at spawn) tries again
            if (getSkinUrl().isEmpty() && !skinRequest.isEmpty()) {
                CloneManager.refreshSkin(this, null);
            }
        }
        // Self-preservation: badly hurt, so retreat into the home tank if that is possible. Must stay last: on success this entity is gone.
        if (emergencyCooldown > 0) {
            emergencyCooldown--;
        } else if (tickCount >= 200 && tickCount % 10 == 0 && isAlive()
                && TankLogic.shouldEmergencyRecall(getHealth(), getMaxHealth(), ServerConfig.EMERGENCY_RECALL_HEALTH_PERCENT.get())) {
            String label = getName().getString();
            java.util.UUID owner = ownerId;
            net.minecraft.server.MinecraftServer server = getServer();
            if (CloneStorage.storeAtHome(this) == StorageResult.OK) {
                if (server != null) {
                    Notifier.tell(server, owner, "message.clonewars.clone.emergency_recall", label);
                }
            } else {
                emergencyCooldown = 100;   // no usable home tank right now: look again in 5 seconds
            }
        }
    }

    @Override
    public void remove(RemovalReason reason) {
        if (!level().isClientSide) {
            if (chestGoal != null) {
                chestGoal.release();   // never leave a chest stuck open
            }
            if (isAlive()) {
                CloneManager.syncRecord(this);
            }
            if (reason != RemovalReason.CHANGED_DIMENSION) {   // the copy in the new dimension has the same UUID
                CloneManager.onUnloaded(this);
            }
        }
        super.remove(reason);
    }

    @Override
    public void die(DamageSource source) {
        super.die(source);
        if (!level().isClientSide) {
            CloneManager.onDeath(this, source);   // default death policy: the clone is lost
        }
    }

    @Override
    protected void dropCustomDeathLoot(ServerLevel level, DamageSource source, boolean recentlyHit) {
        super.dropCustomDeathLoot(level, source, recentlyHit);
        dropInventory();
    }

    /** Drops the inventory contents and empties the container, so an open inventory screen cannot duplicate them. */
    public void dropInventory() {
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            if (!stack.isEmpty()) {
                spawnAtLocation(stack.copy());
            }
        }
        inventory.clearContent();
    }

    /** Drops worn/held equipment and the inventory (used when an admin removes the clone). */
    public void dropAllContents() {
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            ItemStack stack = getItemBySlot(slot);
            if (!stack.isEmpty()) {
                spawnAtLocation(stack.copy());
                setItemSlot(slot, ItemStack.EMPTY);
            }
        }
        dropInventory();
    }

    // ---- persistence ----

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        getCloneId().ifPresent(id -> tag.putUUID("CloneId", id));
        if (ownerId != null) {
            tag.putUUID("OwnerId", ownerId);
        }
        tag.putString("SkinIdentity", skinIdentity);
        tag.putString("SkinRequest", skinRequest);
        tag.putString("Mode", getMode().name());
        tag.putBoolean("Hold", hold);
        tag.putBoolean("Assist", assist);
        tag.putString("Aggression", aggression.name());
        tag.putBoolean("Curious", curious);
        tag.putLong("GuardPost", orders.guardPost());
        tag.putInt("GuardRadius", orders.guardRadius());
        tag.putLong("StayPost", orders.stayPost());
        tag.putLong("WanderOrigin", orders.wanderOrigin());
        tag.putLongArray("Waypoints", orders.waypointArray());
        tag.putInt("PatrolIndex", orders.patrolIndex());
        tag.putString("SkinUrl", getSkinUrl());
        tag.putBoolean("SkinSlim", isSlimSkin());
        tag.put("CloneInventory", inventory.createTag(registryAccess()));
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        if (tag.hasUUID("CloneId")) {
            entityData.set(DATA_CLONE_ID, Optional.of(tag.getUUID("CloneId")));
        }
        if (tag.hasUUID("OwnerId")) {
            ownerId = tag.getUUID("OwnerId");
        }
        skinIdentity = tag.getString("SkinIdentity");
        skinRequest = tag.getString("SkinRequest");
        entityData.set(DATA_MODE, CloneMode.byName(tag.getString("Mode")).ordinal());
        hold = tag.getBoolean("Hold");
        assist = !tag.contains("Assist") || tag.getBoolean("Assist");
        aggression = Aggression.byName(tag.getString("Aggression"));
        curious = !tag.contains("Curious") || tag.getBoolean("Curious");
        orders.setGuard(tag.contains("GuardPost") ? tag.getLong("GuardPost") : CloneOrders.NONE,
                tag.contains("GuardRadius") ? tag.getInt("GuardRadius") : CloneOrders.DEFAULT_GUARD_RADIUS);
        orders.setStayPost(tag.contains("StayPost") ? tag.getLong("StayPost") : CloneOrders.NONE);
        orders.setWanderOrigin(tag.contains("WanderOrigin") ? tag.getLong("WanderOrigin") : CloneOrders.NONE);
        orders.restoreWaypoints(tag.getLongArray("Waypoints"), tag.getInt("PatrolIndex"));
        entityData.set(DATA_SKIN_URL, tag.getString("SkinUrl"));
        entityData.set(DATA_SKIN_SLIM, tag.getBoolean("SkinSlim"));
        if (tag.contains("CloneInventory", Tag.TAG_LIST)) {
            inventory.fromTag(tag.getList("CloneInventory", Tag.TAG_COMPOUND), registryAccess());
        }
    }

    /** Inventory that only the owner may keep open, and only while the clone is alive and near. */
    private static final class CloneInventory extends SimpleContainer {
        private final CloneEntity clone;

        CloneInventory(CloneEntity clone) {
            super(INVENTORY_SIZE);
            this.clone = clone;
        }

        @Override
        public boolean stillValid(Player player) {
            return clone.isAlive() && clone.isOwnedBy(player) && player.distanceToSqr(clone) <= 64.0;
        }
    }
}
