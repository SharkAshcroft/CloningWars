package com.clonewars.streamend.client.render;

import com.clonewars.streamend.client.skin.ClientSkinManager;
import com.clonewars.streamend.entity.CloneEntity;

import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import com.mojang.blaze3d.vertex.PoseStack;

/** One renderer per arm model (classic or slim), like vanilla's two player renderers. Armor and held items are separate layers. */
public class CloneModelRenderer extends HumanoidMobRenderer<CloneEntity, PlayerModel<CloneEntity>> {
    public CloneModelRenderer(EntityRendererProvider.Context context, boolean slim) {
        super(context, new CloneModel(context.bakeLayer(slim ? ModelLayers.PLAYER_SLIM : ModelLayers.PLAYER), slim), 0.5F);
        addLayer(new HumanoidArmorLayer<>(this,
                new HumanoidModel<>(context.bakeLayer(ModelLayers.PLAYER_INNER_ARMOR)),
                new HumanoidModel<>(context.bakeLayer(ModelLayers.PLAYER_OUTER_ARMOR)),
                context.getModelManager()));
    }

    @Override
    protected void scale(CloneEntity entity, PoseStack poseStack, float partialTick) {
        poseStack.scale(0.9375F, 0.9375F, 0.9375F);
    }

    @Override
    public ResourceLocation getTextureLocation(CloneEntity entity) {
        return ClientSkinManager.textureFor(entity);
    }

    /** Sneaking lowers the model a little, like the player's; sitting lowers it onto the ground. */
    @Override
    public Vec3 getRenderOffset(CloneEntity entity, float partialTicks) {
        if (entity.isSitting()) {
            return new Vec3(0.0, -0.56, 0.0);
        }
        return entity.isShiftKeyDown() ? new Vec3(0.0, -0.125, 0.0) : super.getRenderOffset(entity, partialTicks);
    }
}
