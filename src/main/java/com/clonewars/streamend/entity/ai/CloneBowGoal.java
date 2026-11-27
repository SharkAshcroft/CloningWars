package com.clonewars.streamend.entity.ai;

import java.util.EnumSet;

import com.clonewars.streamend.ai.CloneBehavior;
import com.clonewars.streamend.entity.CloneEntity;

import net.minecraft.core.component.DataComponents;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ChargedProjectiles;
import net.minecraft.world.phys.Vec3;

/**
 * Fighting from a distance with a bow or crossbow and arrows from its own inventory. It shoots when the enemy is far (8 blocks or more) and hands over to melee
 * (with the best weapon in its inventory, see {@link CloneArsenal}) once the enemy gets close (under 5). Creepers are always fought this way: it
 * keeps at least 7 blocks away and backs off, sprint-jumping, when one comes closer, and only draws when the creeper is 4 or more blocks away.
 * Each shot takes an arrow out of the inventory and wears the weapon. A bow is drawn and loosed; a crossbow is cranked until loaded, held aimed, then fired
 * (stronger and faster than a bow, but slower to load). Both show their poses, see the clone model.
 */
public class CloneBowGoal extends Goal {
    private static final double FAR = 8.0;
    private static final double NEAR = 5.0;
    private static final double MAX_RANGE = 26.0;
    private static final double CREEPER_SAFE = 7.0;
    private static final double CREEPER_NO_SHOT = 4.0;
    private static final int DRAW_TICKS = 20;
    private static final int COOLDOWN_TICKS = 20;
    private static final int CROSSBOW_LOAD_TICKS = 25;
    private static final double BACK_OFF_SPEED = 0.3;

    private final CloneEntity clone;
    private int cooldown;

    public CloneBowGoal(CloneEntity clone) {
        this.clone = clone;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    private boolean wanted(LivingEntity target, boolean starting) {
        if (clone.getActivity() != CloneBehavior.Activity.COMBAT || !target.isAlive() || !CloneArsenal.armedForRange(clone)) {
            return false;
        }
        double distance = Math.sqrt(clone.distanceToSqr(target));
        if (target instanceof Creeper) {
            return distance <= MAX_RANGE + (starting ? 0.0 : 4.0);
        }
        return starting ? distance >= FAR && distance <= MAX_RANGE : distance > NEAR && distance <= MAX_RANGE + 4.0;
    }

    @Override
    public boolean canUse() {
        LivingEntity target = clone.getTarget();
        return target != null && wanted(target, true);
    }

    @Override
    public boolean canContinueToUse() {
        LivingEntity target = clone.getTarget();
        return target != null && wanted(target, false);
    }

    @Override
    public void start() {
        CloneArsenal.equipRanged(clone);
        cooldown = 10;
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        LivingEntity target = clone.getTarget();
        if (target == null) {
            return;
        }
        double distance = Math.sqrt(clone.distanceToSqr(target));
        boolean creeper = target instanceof Creeper;
        boolean sight = clone.getSensing().hasLineOfSight(target);
        clone.getLookControl().setLookAt(target, 30.0F, 30.0F);

        if (creeper && distance < CREEPER_SAFE) {
            // back away from it like a player would, sprint-jumping
            Vec3 dir = clone.position().subtract(target.position());
            double len = Math.sqrt(dir.x * dir.x + dir.z * dir.z);
            Vec3 away = len < 1.0E-3 ? clone.position().add(1.0, 0.0, 0.0) : clone.position().add(dir.x / len * 8.0, 0.0, dir.z / len * 8.0);
            clone.getNavigation().stop();
            clone.sprintHop(away, BACK_OFF_SPEED, false);
        } else {
            clone.setSprinting(false);
            boolean approach = distance > 20.0 || (!sight && !(creeper && distance < 9.0));   // too far, or no clear line: get closer
            if (approach) {
                clone.getNavigation().moveTo(target, 1.0);
            } else {
                clone.getNavigation().stop();
            }
        }

        if (cooldown > 0) {
            cooldown--;
        }
        boolean mayShoot = sight && !(creeper && distance < CREEPER_NO_SHOT);
        ItemStack held = clone.getMainHandItem();
        if (CloneArsenal.isCrossbow(held)) {
            tickCrossbow(target, held, mayShoot);
        } else if (CloneArsenal.isBow(held)) {
            tickBow(target, mayShoot);
        }
    }

    /** Draw the bow (the arm pose and the pulling bow come from the use animation), then loose at full draw. */
    private void tickBow(LivingEntity target, boolean mayShoot) {
        if (clone.isUsingItem()) {
            if (!mayShoot) {
                clone.stopUsingItem();
            } else if (clone.getTicksUsingItem() >= DRAW_TICKS) {
                clone.stopUsingItem();
                ItemStack ammo = CloneArsenal.takeArrow(clone);
                if (!ammo.isEmpty()) {
                    AbstractArrow arrow = ProjectileUtil.getMobArrow(clone, ammo, 1.0F, clone.getMainHandItem());
                    launch(arrow, target, 1.6F, 4.0F);
                    clone.playSound(SoundEvents.ARROW_SHOOT, 1.0F, 1.0F / (clone.getRandom().nextFloat() * 0.4F + 0.8F));
                    clone.swing(InteractionHand.MAIN_HAND);
                    clone.wearItem(clone.getMainHandItem(), 1, EquipmentSlot.MAINHAND);   // only wears while a player is controlling it
                }
                cooldown = COOLDOWN_TICKS + clone.getRandom().nextInt(10);
            }
        } else if (cooldown <= 0 && mayShoot) {
            clone.startUsingItem(InteractionHand.MAIN_HAND);
        }
    }

    /**
     * Load the crossbow (the charging pose and the cranking animation come from the use animation), hold it loaded and aimed for a moment,
     * then fire. A loaded crossbow carries its arrow in the item itself, so it looks loaded to everyone.
     */
    private void tickCrossbow(LivingEntity target, ItemStack crossbow, boolean mayShoot) {
        if (CrossbowItem.isCharged(crossbow)) {
            if (clone.isUsingItem()) {
                clone.stopUsingItem();
            }
            if (cooldown <= 0 && mayShoot) {
                fireCrossbow(target, crossbow);
                cooldown = COOLDOWN_TICKS + 5 + clone.getRandom().nextInt(10);
            }
        } else if (clone.isUsingItem()) {
            if (clone.getTicksUsingItem() >= CROSSBOW_LOAD_TICKS) {
                clone.stopUsingItem();
                ItemStack ammo = CloneArsenal.takeArrow(clone);
                if (!ammo.isEmpty()) {
                    crossbow.set(DataComponents.CHARGED_PROJECTILES, ChargedProjectiles.of(ammo));
                    clone.playSound(SoundEvents.CROSSBOW_LOADING_END.value(), 1.0F, 1.0F / (clone.getRandom().nextFloat() * 0.5F + 1.0F) + 0.2F);
                }
                cooldown = 6 + clone.getRandom().nextInt(8);   // aims for a moment before it fires
            }
        } else if (cooldown <= 0 && CloneArsenal.hasArrows(clone)) {
            clone.startUsingItem(InteractionHand.MAIN_HAND);
        }
    }

    private void fireCrossbow(LivingEntity target, ItemStack crossbow) {
        ChargedProjectiles loaded = crossbow.get(DataComponents.CHARGED_PROJECTILES);
        ItemStack ammo = loaded == null || loaded.isEmpty() ? ItemStack.EMPTY : loaded.getItems().get(0).copy();
        crossbow.set(DataComponents.CHARGED_PROJECTILES, ChargedProjectiles.EMPTY);
        if (ammo.isEmpty()) {
            return;
        }
        AbstractArrow arrow = ProjectileUtil.getMobArrow(clone, ammo, 1.0F, crossbow);
        arrow.setCritArrow(true);
        launch(arrow, target, 3.15F, 2.0F);
        clone.playSound(SoundEvents.CROSSBOW_SHOOT, 1.0F, 1.0F / (clone.getRandom().nextFloat() * 0.4F + 0.8F));
        clone.swing(InteractionHand.MAIN_HAND);
        clone.wearItem(crossbow, 1, EquipmentSlot.MAINHAND);   // only wears while a player is controlling it
    }

    /** Aims the arrow at the target (a little ahead of a moving one, a little high for the drop) and sends it off. */
    private void launch(AbstractArrow arrow, LivingEntity target, float speed, float inaccuracy) {
        double distance = Math.sqrt(clone.distanceToSqr(target));
        double lead = distance / speed * 0.8;
        Vec3 motion = target.getDeltaMovement();
        double dx = target.getX() + motion.x * lead - clone.getX();
        double dy = target.getY(0.3333333333333333) - arrow.getY();
        double dz = target.getZ() + motion.z * lead - clone.getZ();
        double flat = Math.sqrt(dx * dx + dz * dz);
        arrow.pickup = AbstractArrow.Pickup.ALLOWED;   // a shot arrow can be picked up again
        arrow.shoot(dx, dy + flat * 0.2, dz, speed, inaccuracy);
        clone.level().addFreshEntity(arrow);
    }

    @Override
    public void stop() {
        LivingEntity target = clone.getTarget();
        if (target != null && !target.isAlive() && clone.isAlive()) {
            clone.queueEmote(EmoteGoal.Emote.CELEBRATE);
        }
        clone.stopUsingItem();
        clone.setSprinting(false);
        clone.getNavigation().stop();
    }
}
