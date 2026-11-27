package com.clonewars.streamend.client.render;

import java.util.UUID;

import com.clonewars.streamend.blockentity.CloneTankBlockEntity;
import com.clonewars.streamend.client.skin.ClientSkinManager;
import com.clonewars.streamend.tank.TankPhase;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;

import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;

/**
 * Draws the clone inside the tank, so it can be recognised from outside without opening the GUI. It uses the same skin cache and
 * classic/slim models as the walking clone. While a clone is incubating it is built pixel by pixel (see {@link PixelBuild}); once grown it
 * is drawn whole. The body is drawn before the translucent glass and fluid layers, so it appears to float inside the fluid. Armour and held
 * items are not shown in the tank.
 */
public class CloneTankRenderer implements BlockEntityRenderer<CloneTankBlockEntity> {
    private final PlayerModel<LivingEntity> classic;
    private final PlayerModel<LivingEntity> slim;

    public CloneTankRenderer(BlockEntityRendererProvider.Context context) {
        this.classic = new PlayerModel<>(context.bakeLayer(ModelLayers.PLAYER), false);
        this.slim = new PlayerModel<>(context.bakeLayer(ModelLayers.PLAYER_SLIM), true);
    }

    private PixelBuild classicBuild;
    private PixelBuild slimBuild;

    private PixelBuild build(boolean isSlim) {
        // captured on first use (the model must be baked) and kept: the geometry never changes, only the bound skin does
        if (isSlim) {
            if (slimBuild == null) {
                slimBuild = PixelBuild.capture(slim);
            }
            return slimBuild;
        }
        if (classicBuild == null) {
            classicBuild = PixelBuild.capture(classic);
        }
        return classicBuild;
    }

    @Override
    public void render(CloneTankBlockEntity tank, float partialTick, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        TankPhase phase = tank.getViewPhase();
        if (!phase.occupied() || tank.getLevel() == null) {
            return;
        }
        UUID id = tank.getViewCloneId();
        ResourceLocation texture = ClientSkinManager.textureFor(tank.getViewSkinUrl(), id);
        boolean isSlim = ClientSkinManager.isSlim(tank.getViewSkinUrl(), tank.isViewSlim(), id);

        float time = tank.getLevel().getGameTime() + partialTick;
        float bob = Mth.sin(time * 0.05F) * 0.06F;
        float sway = Mth.sin(time * 0.04F);

        // Interior of the tank: centred on the master block's far corner, from y = 0.25 up to about 2.54 blocks.
        pose.pushPose();
        pose.translate(1.0D, 0.55D + bob, 1.0D);
        pose.mulPose(Axis.YP.rotationDegrees(time * 0.7F));
        pose.scale(0.9375F, 0.9375F, 0.9375F);

        if (phase == TankPhase.INCUBATING) {
            // The clone is being built: every skin pixel is placed from the feet up as growth progresses.
            float target = tank.getViewPermille() / 1000.0F;
            if (tank.renderProgress < 0.0F || Math.abs(target - tank.renderProgress) > 0.5F) {
                tank.renderProgress = target;                      // first sight of this tank, or a big jump: no catching up
            } else {
                float elapsed = Math.max(0.0F, time - tank.renderProgressTime);
                tank.renderProgress += (target - tank.renderProgress) * (1.0F - (float) Math.exp(-elapsed * 0.12F));
            }
            tank.renderProgressTime = time;
            build(isSlim).render(pose.last(), buffers.getBuffer(RenderType.entityTranslucent(texture)), tank.renderProgress, time);
        } else {
            tank.renderProgress = -1.0F;
            PlayerModel<LivingEntity> model = isSlim ? slim : classic;
            pose.scale(-1.0F, -1.0F, 1.0F);        // entity models are authored upside down
            pose.translate(0.0D, -1.501D, 0.0D);
            poseModel(model, sway);
            VertexConsumer consumer = buffers.getBuffer(RenderType.entityCutoutNoCull(texture));
            model.renderToBuffer(pose, consumer, LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, -1);   // lit from inside the tank
        }
        pose.popPose();
    }

    /** The relaxed pose the clone floats in. Shared with the pixel build so the finished clone matches what was built. */
    static void poseModel(PlayerModel<LivingEntity> model, float sway) {
        model.young = false;
        model.setAllVisible(true);
        model.head.setRotation(0.0F, 0.0F, 0.0F);
        model.hat.copyFrom(model.head);
        model.body.setRotation(0.0F, 0.0F, 0.0F);
        model.jacket.copyFrom(model.body);
        model.rightArm.setRotation(0.0F, 0.0F, 0.18F + 0.05F * sway);
        model.leftArm.setRotation(0.0F, 0.0F, -0.18F - 0.05F * sway);
        model.rightSleeve.copyFrom(model.rightArm);
        model.leftSleeve.copyFrom(model.leftArm);
        model.rightLeg.setRotation(0.0F, 0.0F, 0.06F);
        model.leftLeg.setRotation(0.0F, 0.0F, -0.06F);
        model.rightPants.copyFrom(model.rightLeg);
        model.leftPants.copyFrom(model.leftLeg);
    }

    /** The tank is 2 x 3 x 2 blocks but its block entity sits in one corner; tell the renderer how far it really reaches. */
    @Override
    public AABB getRenderBoundingBox(CloneTankBlockEntity tank) {
        return new AABB(tank.getBlockPos()).expandTowards(2.0, 3.0, 2.0);
    }

    @Override
    public boolean shouldRenderOffScreen(CloneTankBlockEntity tank) {
        return true;
    }
}
