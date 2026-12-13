package com.targetdummy.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.targetdummy.Compat;
import com.targetdummy.TargetDummyEntity;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.resources.ResourceLocation;

/**
 * 用原版僵尸的几何模型和贴图来渲染假人（1.20.1 / 1.21.1 共用），省去自己画模型和贴图。
 * 受击时在原版泛红之上叠加左右抖动，打击反馈更明显。
 */
public class TargetDummyRenderer extends HumanoidMobRenderer<TargetDummyEntity, HumanoidModel<TargetDummyEntity>> {
    private static final ResourceLocation TEXTURE = Compat.id("textures/entity/zombie/zombie.png");

    public TargetDummyRenderer(EntityRendererProvider.Context context) {
        super(context, new HumanoidModel<>(context.bakeLayer(ModelLayers.ZOMBIE)), 0.5f);
        this.addLayer(new HumanoidArmorLayer<>(
                this,
                new HumanoidModel<>(context.bakeLayer(ModelLayers.ZOMBIE_INNER_ARMOR)),
                new HumanoidModel<>(context.bakeLayer(ModelLayers.ZOMBIE_OUTER_ARMOR)),
                context.getModelManager()));
    }

    @Override
    public ResourceLocation getTextureLocation(TargetDummyEntity entity) {
        return TEXTURE;
    }

    @Override
    public void render(TargetDummyEntity entity, float entityYaw, float partialTick,
                       PoseStack pose, MultiBufferSource buffers, int packedLight) {
        // 受击抖动：绕身体中心左右小幅摇摆，hurtTime 从 10 递减到 0
        if (entity.hurtTime > 0) {
            float t = Math.max(0.0f, entity.hurtTime - partialTick) / 10.0f;
            float angle = (float) Math.sin((entity.hurtTime - partialTick) * 1.5f) * 6.0f * t;
            pose.pushPose();
            pose.translate(0.0f, entity.getBbHeight() * 0.5f, 0.0f);
            pose.mulPose(Axis.ZP.rotationDegrees(angle));
            pose.translate(0.0f, -entity.getBbHeight() * 0.5f, 0.0f);
            super.render(entity, entityYaw, partialTick, pose, buffers, packedLight);
            pose.popPose();
            return;
        }
        super.render(entity, entityYaw, partialTick, pose, buffers, packedLight);
    }
}
