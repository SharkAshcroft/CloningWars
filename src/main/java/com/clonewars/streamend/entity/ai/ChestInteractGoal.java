package com.clonewars.streamend.entity.ai;

import java.util.EnumSet;

import javax.annotation.Nullable;

import com.clonewars.streamend.ai.CloneBehavior;
import com.clonewars.streamend.ai.StuckTracker;
import com.clonewars.streamend.clone.CloneMode;
import com.clonewars.streamend.config.ServerConfig;
import com.clonewars.streamend.entity.CloneEntity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.AbstractChestBlock;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Every now and then a calm clone that has a chest close by walks up to it, looks at it, swings its arm (the click), and the chest opens (lid and
 * sound, both halves of a double chest) while it looks inside for a couple of seconds; then the chest closes again and it carries on. It is
 * purely for show: nothing is ever taken from or put into the chest.
 *
 * <p>It follows the same rules as curiosity (same modes, same switches, same "stay inside the area the mode allows", a follower only while its owner
 * is near), never runs while fighting, hurt, scared or remote controlled, and any more important goal simply takes over. The chest is always shut
 * again when the goal ends for whatever reason, and when the clone is removed (see {@link #release()}).
 */
public class ChestInteractGoal extends Goal {
    private enum Phase { WALK, OPEN }

    private static final int SCAN_RADIUS = 6;
    private static final int SCAN_UP_DOWN = 2;
    private static final double REACH = 2.8;                 // eye to chest centre, blocks
    private static final float CHANCE_PER_CHECK = 0.35F;     // a check is made about every two seconds
    private static final int MIN_COOLDOWN = 600;             // 30 s to 90 s between two visits
    private static final int EXTRA_COOLDOWN = 1200;
    private static final int SAME_CHEST_PAUSE = 2400;        // and not the same chest again for two minutes
    private static final int MAX_WALK_TICKS = 200;
    private static final int MIN_HOLD = 40;                  // looks inside for 2 to 4 seconds
    private static final int EXTRA_HOLD = 40;

    private final CloneEntity clone;
    private final StuckTracker stuck = new StuckTracker(0.3, 60);
    @Nullable
    private BlockPos chest;
    @Nullable
    private BlockPos partner;      // the other half of a double chest
    @Nullable
    private Vec3 standAt;
    private Phase phase = Phase.WALK;
    private boolean opened;
    private boolean finished;
    private int walkTicks;
    private int holdTicks;
    private int holdLimit;
    private int repath;
    private long nextAt;
    private long sameChestUntil;
    private long lastChest = Long.MIN_VALUE;
    private int shortCooldown;

    public ChestInteractGoal(CloneEntity clone) {
        this.clone = clone;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    // ---- when ----

    /** The conditions that must hold before it starts and all the way through. */
    private boolean calm() {
        if (!ServerConfig.CURIOSITY_ENABLED.get() || !clone.isCurious() || clone.isRemoteControlled()) {
            return false;
        }
        if (!CloneBehavior.curiosityAllowed(clone.getMode(), clone.getTarget() != null, clone.isThreatened(), clone.isCritical(), true)) {
            return false;
        }
        return clone.getActivity() == CloneBehavior.Activity.MODE && !clone.isHolding() && !clone.isCuriosityActive()
                && !HideBehindOwnerGoal.frightened(clone) && clone.hurtTime <= 0 && !clone.isPassenger() && !clone.isInWater();
    }

    @Override
    public boolean canUse() {
        if (!(clone.level() instanceof ServerLevel level) || !calm() || !clone.onGround()) {
            return false;
        }
        long now = level.getGameTime();
        if (now < nextAt || (clone.tickCount / 2 + clone.getId()) % 20 != 0) {
            return false;   // about every two seconds, staggered between clones (goals are polled on even ticks, hence the pairs)
        }
        if (clone.getRandom().nextFloat() > CHANCE_PER_CHECK) {
            return false;   // "sometimes"
        }
        if (clone.getMode() == CloneMode.FOLLOW && ownerNear(12.0) == null) {
            return false;   // a follower only goes off to look at a chest while its owner is around
        }
        return pickChest(level, now);
    }

    @Override
    public boolean canContinueToUse() {
        if (finished || chest == null || !calm() || !(clone.level() instanceof ServerLevel level) || !isChest(level, chest)
                || (partner != null && !isChest(level, partner))) {
            return false;
        }
        if (clone.getMode() == CloneMode.FOLLOW) {
            Player owner = clone.getOwnerPlayer();
            return owner != null && clone.distanceToSqr(owner) <= 14.0 * 14.0;   // the owner has walked on: catch up
        }
        return true;
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    // ---- choosing a chest and a place to stand ----

    private boolean pickChest(ServerLevel level, long now) {
        BlockPos origin = clone.blockPosition();
        double bestDistance = Double.MAX_VALUE;
        BlockPos bestChest = null;
        BlockPos bestPartner = null;
        Vec3 bestStand = null;
        for (BlockPos pos : BlockPos.betweenClosed(origin.offset(-SCAN_RADIUS, -SCAN_UP_DOWN, -SCAN_RADIUS), origin.offset(SCAN_RADIUS, SCAN_UP_DOWN + 1, SCAN_RADIUS))) {
            if (!level.isLoaded(pos)) {
                continue;
            }
            BlockState state = level.getBlockState(pos);
            if (!(state.getBlock() instanceof AbstractChestBlock<?>)) {
                continue;
            }
            BlockPos at = pos.immutable();
            BlockPos other = partnerOf(level, at);
            if (now < sameChestUntil && (at.asLong() == lastChest || (other != null && other.asLong() == lastChest))) {
                continue;   // it has only just been to this one
            }
            double distance = clone.distanceToSqr(Vec3.atCenterOf(at));
            if (distance >= bestDistance || blocked(level, at) || (other != null && blocked(level, other)) || !withinArea(Vec3.atCenterOf(at))) {
                continue;
            }
            Vec3 stand = standingSpot(level, at, other);
            if (stand == null) {
                continue;
            }
            bestDistance = distance;
            bestChest = at;
            bestPartner = other;
            bestStand = stand;
        }
        if (bestChest == null) {
            return false;
        }
        chest = bestChest;
        partner = bestPartner;
        standAt = bestStand;
        return true;
    }

    /** The other half of a double chest, or null for a single chest (and an ender chest). */
    @Nullable
    private static BlockPos partnerOf(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (state.hasProperty(ChestBlock.TYPE) && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
            return pos.relative(ChestBlock.getConnectedDirection(state));
        }
        return null;
    }

    private static boolean isChest(ServerLevel level, BlockPos pos) {
        return level.isLoaded(pos) && level.getBlockState(pos).getBlock() instanceof AbstractChestBlock<?>;
    }

    /** A solid block (a conductor) on top keeps a chest shut, for a clone as for a player. */
    private static boolean blocked(ServerLevel level, BlockPos pos) {
        BlockPos above = pos.above();
        return level.getBlockState(above).isRedstoneConductor(level, above);
    }

    /** The nearest free floor spot right beside the chest (or its other half), or null if there is none. */
    @Nullable
    private Vec3 standingSpot(ServerLevel level, BlockPos pos, @Nullable BlockPos other) {
        Vec3 best = null;
        double bestDistance = Double.MAX_VALUE;
        for (BlockPos half : other == null ? new BlockPos[] {pos} : new BlockPos[] {pos, other}) {
            for (Direction direction : Direction.Plane.HORIZONTAL) {
                BlockPos spot = half.relative(direction);
                if (spot.equals(pos) || spot.equals(other) || !standable(level, spot)) {
                    continue;
                }
                Vec3 foot = Vec3.atBottomCenterOf(spot);
                double distance = clone.distanceToSqr(foot);
                if (distance < bestDistance) {
                    bestDistance = distance;
                    best = foot;
                }
            }
        }
        return best;
    }

    private static boolean standable(ServerLevel level, BlockPos spot) {
        BlockState feet = level.getBlockState(spot);
        BlockState head = level.getBlockState(spot.above());
        BlockState floor = level.getBlockState(spot.below());
        return feet.getCollisionShape(level, spot).isEmpty() && feet.getFluidState().isEmpty()
                && head.getCollisionShape(level, spot.above()).isEmpty() && floor.isFaceSturdy(level, spot.below(), Direction.UP);
    }

    /** The chest must be inside the area the mode allows (the owner's surroundings, the stay spot, the wander radius), like curiosity. */
    private boolean withinArea(Vec3 pos) {
        double limit = switch (clone.getMode()) {
            case STAY -> ServerConfig.STAY_RADIUS.get() + 6.0;
            case WANDER -> ServerConfig.WANDER_RADIUS.get() + 4.0;
            case FOLLOW -> 14.0;
            default -> 16.0;
        };
        return clone.postPosition().distanceTo(pos) <= limit;
    }

    @Nullable
    private Player ownerNear(double distance) {
        Player owner = clone.getOwnerPlayer();
        return owner != null && clone.distanceToSqr(owner) <= distance * distance ? owner : null;
    }

    // ---- doing it ----

    @Override
    public void start() {
        phase = Phase.WALK;
        opened = false;
        finished = false;
        walkTicks = 0;
        holdTicks = 0;
        holdLimit = MIN_HOLD + clone.getRandom().nextInt(EXTRA_HOLD + 1);
        repath = 0;
        shortCooldown = 0;
        stuck.reset();
        clone.consumeCuriosityInterrupt();   // a stale request must not end this at once
    }

    @Override
    public void tick() {
        if (chest == null || !(clone.level() instanceof ServerLevel level)) {
            finished = true;
            return;
        }
        if (clone.consumeCuriosityInterrupt()) {
            finished = true;   // a new order
            return;
        }
        Vec3 centre = centre();
        clone.getLookControl().setLookAt(centre.x, centre.y, centre.z, 30.0F, 40.0F);
        if (phase == Phase.WALK) {
            if (reached(level, centre)) {
                clone.getNavigation().stop();
                phase = Phase.OPEN;
                holdTicks = 0;
                open(level, centre);
                return;
            }
            if (++walkTicks > MAX_WALK_TICKS || standAt == null) {
                shortCooldown = 200;
                finished = true;
                return;
            }
            if (--repath <= 0) {
                repath = 10;
                if (!clone.getNavigation().moveTo(standAt.x, standAt.y, standAt.z, 0.9)) {
                    shortCooldown = 200;   // cannot get there: try again a little later (maybe another chest)
                    finished = true;
                    return;
                }
            }
            if (stuck.update(clone.getX(), clone.getY(), clone.getZ(), !clone.getNavigation().isDone())) {
                shortCooldown = 200;
                finished = true;
            }
        } else if (++holdTicks >= holdLimit) {
            finished = true;
        }
    }

    /** Close enough, and looking at the chest with nothing in between. */
    private boolean reached(ServerLevel level, Vec3 centre) {
        Vec3 eye = clone.getEyePosition();
        if (eye.distanceToSqr(centre) > REACH * REACH) {
            return false;
        }
        BlockHitResult hit = level.clip(new ClipContext(eye, centre, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, clone));
        return hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(chest) || hit.getBlockPos().equals(partner);
    }

    /** The middle of the chest, or of both halves of a double chest. */
    private Vec3 centre() {
        Vec3 first = Vec3.atCenterOf(chest);
        return partner == null ? first : first.add(Vec3.atCenterOf(partner)).scale(0.5);
    }

    /** The click: the arm swings, the lid lifts and the chest creaks. Nothing is taken out or put in. */
    private void open(ServerLevel level, Vec3 centre) {
        clone.swing(InteractionHand.MAIN_HAND);
        lid(level, chest, true);
        if (partner != null) {
            lid(level, partner, true);
        }
        level.playSound(null, centre.x, centre.y, centre.z, SoundEvents.CHEST_OPEN, SoundSource.BLOCKS, 0.5F, level.random.nextFloat() * 0.1F + 0.9F);
        opened = true;
    }

    private void close(ServerLevel level) {
        if (!opened || chest == null) {
            return;
        }
        opened = false;
        boolean any = false;
        if (isChest(level, chest)) {
            lid(level, chest, false);
            any = true;
        }
        if (partner != null && isChest(level, partner)) {
            lid(level, partner, false);
            any = true;
        }
        if (any) {
            Vec3 centre = centre();
            level.playSound(null, centre.x, centre.y, centre.z, SoundEvents.CHEST_CLOSE, SoundSource.BLOCKS, 0.5F, level.random.nextFloat() * 0.1F + 0.9F);
        }
    }

    /** The same block event a chest sends when a player opens or closes it: the lid goes up or down on every client. */
    private static void lid(ServerLevel level, BlockPos pos, boolean open) {
        level.blockEvent(pos, level.getBlockState(pos).getBlock(), 1, open ? 1 : 0);
    }

    @Override
    public void stop() {
        if (clone.level() instanceof ServerLevel level) {
            close(level);
            long now = level.getGameTime();
            if (chest != null) {
                lastChest = chest.asLong();
                sameChestUntil = now + SAME_CHEST_PAUSE;
            }
            nextAt = now + (shortCooldown > 0 ? shortCooldown : MIN_COOLDOWN + clone.getRandom().nextInt(EXTRA_COOLDOWN));
        }
        clone.getNavigation().stop();
        chest = null;
        partner = null;
        standAt = null;
        finished = false;
    }

    /** The clone is leaving the world (killed, stored, unloaded) in the middle of it: leave the chest shut, not stuck open. */
    public void release() {
        if (opened && clone.level() instanceof ServerLevel level) {
            close(level);
        }
    }
}
