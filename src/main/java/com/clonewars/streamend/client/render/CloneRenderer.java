package com.clonewars.streamend.client.render;

import com.clonewars.streamend.client.skin.ClientSkinManager;
import com.clonewars.streamend.entity.CloneEntity;
import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

/** Picks the classic or slim model renderer for each clone from its skin, so both render correctly side by side. */
public class CloneRenderer extends EntityRenderer<CloneEntity> {
    private final CloneModelRenderer classic;
    private final CloneModelRenderer slim;

    public CloneRenderer(EntityRendererProvider.Context context) {
        super(context);
        this.classic = new CloneModelRenderer(context, false);
        this.slim = new CloneModelRenderer(context, true);
    }

    private CloneModelRenderer pick(CloneEntity clone) {
        return ClientSkinManager.isSlim(clone) ? slim : classic;
    }

    @Override
    public void render(CloneEntity entity, float entityYaw, float partialTick, PoseStack poseStack,
                       MultiBufferSource buffer, int packedLight) {
        pick(entity).render(entity, entityYaw, partialTick, poseStack, buffer, packedLight);
    }

    /**
     * The arm in a remote controller's first-person view: the clone's own arm and sleeve, in its skin and its arm model (classic or slim), drawn the
     * way vanilla draws the player's, into the already positioned pose.
     */
    public void renderFirstPersonArm(CloneEntity clone, HumanoidArm arm, PoseStack poseStack, MultiBufferSource buffer, int light) {
        CloneModelRenderer renderer = pick(clone);
        PlayerModel<CloneEntity> model = renderer.getModel();
        ResourceLocation texture = renderer.getTextureLocation(clone);
        model.attackTime = 0.0F;
        model.crouching = false;
        model.swimAmount = 0.0F;
        if (model instanceof CloneModel cloneModel) {
            cloneModel.firstPersonArm = true;
        }
        model.setupAnim(clone, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F);
        if (model instanceof CloneModel cloneModel) {
            cloneModel.firstPersonArm = false;
        }
        ModelPart limb = arm == HumanoidArm.RIGHT ? model.rightArm : model.leftArm;
        ModelPart sleeve = arm == HumanoidArm.RIGHT ? model.rightSleeve : model.leftSleeve;
        limb.xRot = 0.0F;
        sleeve.xRot = 0.0F;
        limb.render(poseStack, buffer.getBuffer(RenderType.entitySolid(texture)), light, OverlayTexture.NO_OVERLAY);
        sleeve.render(poseStack, buffer.getBuffer(RenderType.entityTranslucent(texture)), light, OverlayTexture.NO_OVERLAY);
    }

    @Override
    public ResourceLocation getTextureLocation(CloneEntity entity) {
        return pick(entity).getTextureLocation(entity);
    }

    @Override
    public boolean shouldRender(CloneEntity entity, Frustum frustum, double camX, double camY, double camZ) {
        return pick(entity).shouldRender(entity, frustum, camX, camY, camZ);
    }

    @Override
    public Vec3 getRenderOffset(CloneEntity entity, float partialTicks) {
        return pick(entity).getRenderOffset(entity, partialTicks);
    }
}
