package com.clonewars.streamend.remote;

import com.clonewars.streamend.entity.CloneEntity;
import com.clonewars.streamend.entity.ai.CloneArsenal;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.DiggerItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.item.component.ChargedProjectiles;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Drives a clone from a player's input, one tick at a time (called from the clone's AI step while it is remote controlled): walking, sprinting,
 * sneaking, jumping and looking like a player, attacking what is within a player's reach, drawing and loosing a bow, cranking and firing a
 * crossbow, raising and throwing a trident, working doors, trapdoors, fence gates, buttons and levers, digging blocks (hold attack at a block) and placing the block it holds. It can hit anything alive except its owner's own body (players only where PvP is on).
 */
public final class RemoteDriver {
    private static final double REACH = 3.0;
    private static final double USE_REACH = 4.5;
    private static final int ATTACK_COOLDOWN = 12;
    private static final int CROSSBOW_LOAD_TICKS = 25;
    private static final float WALK_SPEED = 0.1F;   // the player's own base speed, so it moves like a player

    private RemoteDriver() {}

    /** The little bit of memory the driver needs between ticks; one per clone. */
    public static final class State {
        private int attackCooldown;
        private boolean wasUse;
        private float forward;
        private float strafe;
        private float speed;
        private ThrownTrident thrown;
        private BlockPos miningPos;
        private float miningProgress;
        private int miningStage = -1;
        private int miningSwingTimer;

        /** Stops digging and clears the cracks on the block. */
        public void stopMining(CloneEntity clone) {
            if (miningPos != null && clone.level() instanceof ServerLevel level) {
                level.destroyBlockProgress(clone.getId(), miningPos, -1);
            }
            miningPos = null;
            miningProgress = 0.0F;
            miningStage = -1;
            miningSwingTimer = 0;
        }

        public void reset() {
            attackCooldown = 0;
            wasUse = false;
            thrown = null;
            forward = 0.0F;
            strafe = 0.0F;
            speed = 0.0F;
        }

        public float forward() {
            return forward;
        }

        public float strafe() {
            return strafe;
        }

        public float speed() {
            return speed;
        }
    }

    public static void drive(CloneEntity clone, RemoteInput in, State state) {
        // looking
        clone.setYRot(in.yaw());
        clone.setXRot(in.pitch());
        clone.yHeadRot = in.yaw();
        clone.yBodyRot = Mth.approachDegrees(clone.yBodyRot, in.yaw(), 40.0F);

        // moving
        boolean using = clone.isUsingItem();
        clone.setShiftKeyDown(in.sneak());
        if (clone.getPose() == Pose.STANDING || clone.getPose() == Pose.CROUCHING) {
            clone.setPose(in.sneak() ? Pose.CROUCHING : Pose.STANDING);   // the eyes (and the camera) drop when it sneaks
        }
        boolean sprint = in.sprint() && in.forward() > 0.0F && !in.sneak() && !using;
        clone.setSprinting(sprint);
        float speed = WALK_SPEED * (sprint ? 1.3F : 1.0F) * (in.sneak() ? 0.3F : 1.0F) * (using ? 0.2F : 1.0F);
        state.speed = speed;   // applied in the clone's travel(), see CloneEntity
        state.forward = in.forward();
        state.strafe = in.strafe();
        if (in.jump()) {
            clone.getJumpControl().jump();
        }

        // attacking
        if (state.attackCooldown > 0) {
            state.attackCooldown--;
        }
        boolean mining = false;
        if (in.attack() && !using) {
            LivingEntity target = pickTarget(clone);
            if (target != null) {
                if (state.attackCooldown <= 0) {
                    state.attackCooldown = ATTACK_COOLDOWN;
                    clone.swing(InteractionHand.MAIN_HAND);
                    if (clone.doHurtTarget(target)) {
                        wearWeapon(clone);   // a player's weapon wears with every hit; only while it is being driven
                    }
                }
            } else if (state.attackCooldown <= 0) {
                mining = mine(clone, state);   // nothing to hit: hold the button to dig the block it is looking at
                if (!mining) {
                    state.attackCooldown = ATTACK_COOLDOWN;   // a swing at the air
                    clone.swing(InteractionHand.MAIN_HAND);
                }
            }
        }
        if (!mining) {
            state.stopMining(clone);
        }

        // using what is in the hand
        ItemStack held = clone.getMainHandItem();
        if (CloneArsenal.isBow(held)) {
            tickBow(clone, in, using);
        } else if (CloneArsenal.isCrossbow(held)) {
            tickCrossbow(clone, in, state, held, using);
        } else if (held.getItem() instanceof TridentItem) {
            tickTrident(clone, in, held, state, using);
        } else if (in.use() && !state.wasUse) {
            // like a player: sneaking with something in hand places it instead of working the door or lever in front of you
            boolean placing = in.sneak() && !held.isEmpty();
            if (placing || !interact(clone)) {
                place(clone, held);
            }
        }
        state.wasUse = in.use();
        collectTrident(clone, state);
        pickUpNearby(clone);
    }

    /** What a player's hit costs the weapon: a sword 1, a tool 2, a trident 1. Anything else (a bow used as a club, a block) is not worn. */
    private static void wearWeapon(CloneEntity clone) {
        ItemStack weapon = clone.getMainHandItem();
        if (weapon.getItem() instanceof SwordItem || weapon.getItem() instanceof TridentItem) {
            clone.wearItem(weapon, 1, EquipmentSlot.MAINHAND);
        } else if (weapon.getItem() instanceof DiggerItem) {
            clone.wearItem(weapon, 2, EquipmentSlot.MAINHAND);
        }
    }

    // ---- picking things up, like a player walking over them ----

    private static void pickUpNearby(CloneEntity clone) {
        if (clone.tickCount % 2 != 0) {
            return;
        }
        pickUpArrows(clone);
        AABB box = clone.getBoundingBox().inflate(1.0, 0.5, 1.0);
        for (ItemEntity item : clone.level().getEntitiesOfClass(ItemEntity.class, box, e -> e.isAlive() && !e.hasPickUpDelay() && !e.getItem().isEmpty())) {
            ItemStack stack = item.getItem();
            int before = stack.getCount();
            ItemStack rest = addToClone(clone, stack.copy());
            int taken = before - rest.getCount();
            if (taken > 0) {
                clone.take(item, taken);
                clone.playSound(SoundEvents.ITEM_PICKUP, 0.2F, (clone.getRandom().nextFloat() - clone.getRandom().nextFloat()) * 1.4F + 2.0F);
                if (rest.isEmpty()) {
                    item.discard();
                } else {
                    item.setItem(rest);
                }
            }
        }
    }

    /** Arrows lying where they landed (and thrown tridents) can be picked up like a player picks them up, if they allow it. */
    private static void pickUpArrows(CloneEntity clone) {
        AABB box = clone.getBoundingBox().inflate(1.0, 0.5, 1.0);
        for (AbstractArrow arrow : clone.level().getEntitiesOfClass(AbstractArrow.class, box,
                a -> a.isAlive() && a.pickup == AbstractArrow.Pickup.ALLOWED && a.tickCount > 5 && a.getDeltaMovement().lengthSqr() < 1.0E-4)) {
            ItemStack stack = arrow.getPickupItemStackOrigin();
            if (stack.isEmpty()) {
                continue;
            }
            ItemStack rest = addToClone(clone, stack.copy());
            if (rest.isEmpty()) {
                clone.take(arrow, 1);
                clone.playSound(SoundEvents.ITEM_PICKUP, 0.2F, (clone.getRandom().nextFloat() - clone.getRandom().nextFloat()) * 1.4F + 2.0F);
                arrow.discard();
            }
        }
    }

    /** Puts a stack where a player's would go: onto matching stacks, then into a free slot, then into an empty hand. The selected hotbar slot is its hand, so never that one. */
    private static ItemStack addToClone(CloneEntity clone, ItemStack stack) {
        var inventory = clone.getInventory();
        int skip = clone.remoteHotbarSlot();
        for (int i = 0; i < inventory.getContainerSize() && !stack.isEmpty(); i++) {
            ItemStack there = inventory.getItem(i);
            if (i != skip && !there.isEmpty() && ItemStack.isSameItemSameComponents(there, stack) && there.getCount() < there.getMaxStackSize()) {
                int move = Math.min(stack.getCount(), there.getMaxStackSize() - there.getCount());
                there.grow(move);
                stack.shrink(move);
            }
        }
        ItemStack hand = clone.getMainHandItem();
        if (!stack.isEmpty() && !hand.isEmpty() && ItemStack.isSameItemSameComponents(hand, stack) && hand.getCount() < hand.getMaxStackSize()) {
            int move = Math.min(stack.getCount(), hand.getMaxStackSize() - hand.getCount());
            hand.grow(move);
            stack.shrink(move);
        }
        for (int i = 0; i < inventory.getContainerSize() && !stack.isEmpty(); i++) {
            if (i != skip && inventory.getItem(i).isEmpty()) {
                inventory.setItem(i, stack.copy());
                return ItemStack.EMPTY;
            }
        }
        if (!stack.isEmpty() && hand.isEmpty()) {
            clone.setItemSlot(EquipmentSlot.MAINHAND, stack.copy());
            return ItemStack.EMPTY;
        }
        return stack;
    }

    // ---- trident: hold to raise it, release to throw; it comes back to the clone when it gets near it ----

    private static void tickTrident(CloneEntity clone, RemoteInput in, ItemStack trident, State state, boolean using) {
        if (in.use()) {
            if (!using) {
                clone.startUsingItem(InteractionHand.MAIN_HAND);
            }
        } else if (using) {
            int ticks = clone.getTicksUsingItem();
            clone.stopUsingItem();
            if (ticks >= 10) {
                ThrownTrident thrown = new ThrownTrident(clone.level(), clone, trident.copyWithCount(1));
                thrown.shootFromRotation(clone, clone.getXRot(), clone.getYRot(), 0.0F, 2.5F, 1.0F);
                thrown.pickup = AbstractArrow.Pickup.ALLOWED;
                clone.level().addFreshEntity(thrown);
                clone.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
                clone.swing(InteractionHand.MAIN_HAND);
                state.thrown = thrown;
            }
        }
    }

    /** A thrown trident that has come to rest near the clone (or a Loyalty one that has flown back) goes back into its hand, or its inventory. */
    private static void collectTrident(CloneEntity clone, State state) {
        ThrownTrident thrown = state.thrown;
        if (thrown == null) {
            return;
        }
        if (thrown.isRemoved()) {
            state.thrown = null;
            return;
        }
        double distance = thrown.distanceToSqr(clone);
        boolean resting = thrown.getDeltaMovement().lengthSqr() < 1.0E-4;
        if (thrown.tickCount > 10 && (distance < 2.25 || (resting && distance < 9.0))) {
            ItemStack back = thrown.getPickupItemStackOrigin();
            thrown.discard();
            state.thrown = null;
            if (clone.getMainHandItem().isEmpty()) {
                clone.setItemSlot(EquipmentSlot.MAINHAND, back);
            } else {
                ItemStack left = clone.getInventory().addItem(back);
                if (!left.isEmpty()) {
                    clone.spawnAtLocation(left);
                }
            }
        }
    }

    /** Like a player, it can hit anything alive except itself and its owner's own body; other players only where the server allows PvP. */
    private static boolean allowedTarget(CloneEntity clone, Entity e) {
        if (e == clone || !(e instanceof LivingEntity living) || !living.isAlive() || e.isSpectator()) {
            return false;
        }
        if (e instanceof Player player) {
            if (player.getUUID().equals(clone.getOwnerId())) {
                return false;
            }
            return clone.level().getServer() != null && clone.level().getServer().isPvpAllowed();
        }
        return true;
    }

    private static LivingEntity pickTarget(CloneEntity clone) {
        Vec3 eye = clone.getEyePosition();
        Vec3 look = clone.getViewVector(1.0F);
        Vec3 end = eye.add(look.scale(REACH));
        AABB box = clone.getBoundingBox().expandTowards(look.scale(REACH)).inflate(1.0);
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(clone, eye, end, box, e -> allowedTarget(clone, e), REACH * REACH);
        if (hit == null) {
            return null;
        }
        BlockHitResult wall = clone.level().clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, clone));
        if (wall.getType() != HitResult.Type.MISS && wall.getLocation().distanceToSqr(eye) < hit.getLocation().distanceToSqr(eye)) {
            return null;   // a wall is in the way
        }
        return (LivingEntity) hit.getEntity();
    }

    // ---- bow: hold to draw, release to loose ----

    private static void tickBow(CloneEntity clone, RemoteInput in, boolean using) {
        if (in.use()) {
            if (!using && CloneArsenal.hasArrows(clone)) {
                clone.startUsingItem(InteractionHand.MAIN_HAND);
            }
        } else if (using) {
            int ticks = clone.getTicksUsingItem();
            clone.stopUsingItem();
            float power = BowItem.getPowerForTime(ticks);
            if (power >= 0.1F) {
                ItemStack ammo = CloneArsenal.takeArrow(clone);
                if (!ammo.isEmpty()) {
                    ItemStack bow = clone.getMainHandItem();
                    AbstractArrow arrow = ProjectileUtil.getMobArrow(clone, ammo, power, bow);
                    arrow.pickup = AbstractArrow.Pickup.ALLOWED;   // a shot arrow can be picked up again
                    Vec3 look = clone.getViewVector(1.0F);
                    arrow.shoot(look.x, look.y, look.z, power * 3.0F, 1.0F);
                    if (power >= 1.0F) {
                        arrow.setCritArrow(true);
                    }
                    clone.playSound(SoundEvents.ARROW_SHOOT, 1.0F, 1.0F / (clone.getRandom().nextFloat() * 0.4F + 1.2F) + power * 0.5F);
                    clone.level().addFreshEntity(arrow);
                    clone.wearItem(bow, 1, EquipmentSlot.MAINHAND);
                }
            }
        }
    }

    // ---- crossbow: hold to load, click to fire ----

    private static void tickCrossbow(CloneEntity clone, RemoteInput in, State state, ItemStack crossbow, boolean using) {
        if (CrossbowItem.isCharged(crossbow)) {
            if (using) {
                clone.stopUsingItem();
            }
            if (in.use() && !state.wasUse) {
                fireCrossbow(clone, crossbow);
            }
        } else if (in.use()) {
            if (!using) {
                if (CloneArsenal.hasArrows(clone)) {
                    clone.startUsingItem(InteractionHand.MAIN_HAND);
                }
            } else if (clone.getTicksUsingItem() >= CROSSBOW_LOAD_TICKS) {
                clone.stopUsingItem();
                ItemStack ammo = CloneArsenal.takeArrow(clone);
                if (!ammo.isEmpty()) {
                    crossbow.set(DataComponents.CHARGED_PROJECTILES, ChargedProjectiles.of(ammo));
                    clone.playSound(SoundEvents.CROSSBOW_LOADING_END.value(), 1.0F, 1.0F / (clone.getRandom().nextFloat() * 0.5F + 1.0F) + 0.2F);
                }
            }
        } else if (using) {
            clone.stopUsingItem();   // let go before it was loaded
        }
    }

    private static void fireCrossbow(CloneEntity clone, ItemStack crossbow) {
        ChargedProjectiles loaded = crossbow.get(DataComponents.CHARGED_PROJECTILES);
        ItemStack ammo = loaded == null || loaded.isEmpty() ? ItemStack.EMPTY : loaded.getItems().get(0).copy();
        crossbow.set(DataComponents.CHARGED_PROJECTILES, ChargedProjectiles.EMPTY);
        if (ammo.isEmpty()) {
            return;
        }
        AbstractArrow arrow = ProjectileUtil.getMobArrow(clone, ammo, 1.0F, crossbow);
        arrow.pickup = AbstractArrow.Pickup.ALLOWED;
        arrow.setCritArrow(true);
        Vec3 look = clone.getViewVector(1.0F);
        arrow.shoot(look.x, look.y, look.z, 3.15F, 1.0F);
        clone.playSound(SoundEvents.CROSSBOW_SHOOT, 1.0F, 1.0F / (clone.getRandom().nextFloat() * 0.4F + 0.8F));
        clone.level().addFreshEntity(arrow);
        clone.swing(InteractionHand.MAIN_HAND);
        clone.wearItem(crossbow, 1, EquipmentSlot.MAINHAND);
    }

    // ---- working simple blocks ----

    /** Works a door, trapdoor, fence gate, button or lever it is looking at. Returns whether it looked at one. */
    private static boolean interact(CloneEntity clone) {
        Vec3 eye = clone.getEyePosition();
        Vec3 end = eye.add(clone.getViewVector(1.0F).scale(USE_REACH));
        BlockHitResult hit = clone.level().clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, clone));
        if (hit.getType() != HitResult.Type.BLOCK) {
            return false;
        }
        BlockState state = clone.level().getBlockState(hit.getBlockPos());
        boolean simple = state.getBlock() instanceof DoorBlock || state.getBlock() instanceof TrapDoorBlock || state.getBlock() instanceof FenceGateBlock
                || state.getBlock() instanceof ButtonBlock || state.getBlock() instanceof LeverBlock;
        Player owner = clone.getOwnerPlayer();
        if (simple && owner != null && owner.level() == clone.level()) {
            state.useWithoutItem(clone.level(), owner, hit);   // the owner is the one "pressing" it, so protection plugins treat it as theirs
            clone.swing(InteractionHand.MAIN_HAND);
        }
        return simple;
    }

    // ---- digging and placing: done for the owner, so spawn protection and the like apply to them ----

    private static BlockHitResult lookedAtBlock(CloneEntity clone) {
        Vec3 eye = clone.getEyePosition();
        Vec3 end = eye.add(clone.getViewVector(1.0F).scale(USE_REACH));
        return clone.level().clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, clone));
    }

    /** One tick of digging the block in front of it; returns whether it is digging. The speed follows the tool in its hand, like a player's. */
    private static boolean mine(CloneEntity clone, State state) {
        if (!(clone.level() instanceof ServerLevel level)) {
            return false;
        }
        BlockHitResult hit = lookedAtBlock(clone);
        Player owner = clone.getOwnerPlayer();
        if (hit.getType() != HitResult.Type.BLOCK || owner == null || owner.level() != level) {
            return false;
        }
        BlockPos pos = hit.getBlockPos();
        BlockState block = level.getBlockState(pos);
        float hardness = block.getDestroySpeed(level, pos);
        if (block.isAir() || hardness < 0.0F || !level.mayInteract(owner, pos)) {
            return false;   // air, bedrock, or protected
        }
        if (!pos.equals(state.miningPos)) {
            state.stopMining(clone);
            state.miningPos = pos;
        }
        ItemStack tool = clone.getMainHandItem();
        boolean harvest = !block.requiresCorrectToolForDrops() || tool.isCorrectToolForDrops(block);
        float speed = Math.max(1.0F, tool.getDestroySpeed(block));
        state.miningProgress += hardness == 0.0F ? 1.0F : speed / hardness / (harvest ? 30.0F : 100.0F);
        if (--state.miningSwingTimer <= 0) {
            clone.swing(InteractionHand.MAIN_HAND);
            state.miningSwingTimer = 6;
        }
        int stage = (int) (state.miningProgress * 10.0F);
        if (stage != state.miningStage && state.miningProgress < 1.0F) {
            state.miningStage = stage;
            level.destroyBlockProgress(clone.getId(), pos, stage);
        }
        if (state.miningProgress >= 1.0F) {
            level.destroyBlock(pos, harvest, clone);
            clone.wearItem(tool, 1, EquipmentSlot.MAINHAND);
            state.stopMining(clone);
        }
        return true;
    }

    /** Puts down the block it holds on the face it is looking at. */
    private static void place(CloneEntity clone, ItemStack held) {
        if (!(held.getItem() instanceof BlockItem)) {
            return;
        }
        BlockHitResult hit = lookedAtBlock(clone);
        Player owner = clone.getOwnerPlayer();
        if (hit.getType() != HitResult.Type.BLOCK || owner == null || owner.level() != clone.level()
                || !clone.level().mayInteract(owner, hit.getBlockPos().relative(hit.getDirection()))) {
            return;
        }
        if (held.useOn(new UseOnContext(clone.level(), null, InteractionHand.MAIN_HAND, held, hit)).consumesAction()) {
            clone.swing(InteractionHand.MAIN_HAND);
        }
    }
}
