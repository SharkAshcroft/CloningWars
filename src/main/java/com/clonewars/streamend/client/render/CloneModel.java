package com.clonewars.streamend.client.render;

import com.clonewars.streamend.entity.CloneEntity;

import net.minecraft.client.model.PlayerModel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.client.model.geom.ModelPart;

/**
 * The player model with the clone's poses applied: the normal sneak pose while it is crouching (curiosity, or any other time the sneak flag is set)
 * and the seated pose while it is sitting. Both are synced to every player by the entity itself (the shared sneak flag and the mode).
 */
public class CloneModel extends PlayerModel<CloneEntity> {
    /** Set by the first-person arm renderer while it draws just the arm: no crouching lean (it would push the arm down and make it look stretched). */
    public boolean firstPersonArm;

    public CloneModel(ModelPart root, boolean slim) {
        super(root, slim);
    }

    @Override
    public void setupAnim(CloneEntity entity, float limbSwing, float limbSwingAmount, float ageInTicks, float netHeadYaw, float headPitch) {
        applyArmPoses(entity);
        if (this.attackTime <= 0.0F) {
            this.attackTime = entity.hitProgress(ageInTicks);   // the hit animation, in case the ordinary swing is not what drives it
        }
        this.crouching = !firstPersonArm && entity.isShiftKeyDown();   // the arm in a first-person view never takes the crouch lean
        this.riding = this.riding || entity.isSitting();
        super.setupAnim(entity, limbSwing, limbSwingAmount, ageInTicks, netHeadYaw, headPitch);
    }

    /**
     * Arm poses for what the clone holds and is doing, like the player's: a drawn bow, a loading and a loaded crossbow, a raised trident, a
     * guarding shield, or just holding an item. (Mobs do not get these on their own; without them a drawing bow looked like nothing.)
     */
    private void applyArmPoses(CloneEntity entity) {
        ArmPose main = poseFor(entity, InteractionHand.MAIN_HAND);
        ArmPose off = poseFor(entity, InteractionHand.OFF_HAND);
        if (main.isTwoHanded()) {
            off = ArmPose.EMPTY;   // the off hand is busy on the bow or crossbow
        }
        if (entity.getMainArm() == HumanoidArm.RIGHT) {
            this.rightArmPose = main;
            this.leftArmPose = off;
        } else {
            this.rightArmPose = off;
            this.leftArmPose = main;
        }
    }

    private static ArmPose poseFor(CloneEntity entity, InteractionHand hand) {
        ItemStack stack = entity.getItemInHand(hand);
        if (stack.isEmpty()) {
            return ArmPose.EMPTY;
        }
        if (entity.isUsingItem() && entity.getUsedItemHand() == hand) {
            return switch (stack.getUseAnimation()) {
                case BLOCK -> ArmPose.BLOCK;
                case BOW -> ArmPose.BOW_AND_ARROW;
                case SPEAR -> ArmPose.THROW_SPEAR;
                case CROSSBOW -> ArmPose.CROSSBOW_CHARGE;
                default -> ArmPose.ITEM;
            };
        }
        if (!entity.swinging && stack.getItem() instanceof CrossbowItem && CrossbowItem.isCharged(stack)) {
            return ArmPose.CROSSBOW_HOLD;   // loaded: held up ready to fire
        }
        return ArmPose.ITEM;
    }
}
