package com.targetdummy.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.targetdummy.Compat;
import com.targetdummy.TargetDummyEntity;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.resources.ResourceLocation;

/**
 * 假人渲染器（1.20.1 / 1.21.1 共用）：默认用原版僵尸外观，设置皮肤后按正版皮肤渲染
 * （支持宽/瘦手臂模型与外层），防具照常显示；受击时在原版泛红之上叠加左右抖动。
 */
public class TargetDummyRenderer extends HumanoidMobRenderer<TargetDummyEntity, HumanoidModel<TargetDummyEntity>> {
    private static final ResourceLocation TEXTURE = Compat.id("textures/entity/zombie/zombie.png");

    private final PlayerModel<TargetDummyEntity> wideModel;
    private final PlayerModel<TargetDummyEntity> slimModel;

    public TargetDummyRenderer(EntityRendererProvider.Context context) {
        super(context, new HumanoidModel<>(context.bakeLayer(ModelLayers.ZOMBIE)), 0.5f);
        this.wideModel = bakeModel(false);
        this.slimModel = bakeModel(true);
        this.addLayer(new HumanoidArmorLayer<>(
                this,
                new HumanoidModel<>(context.bakeLayer(ModelLayers.PLAYER_INNER_ARMOR)),
                new HumanoidModel<>(context.bakeLayer(ModelLayers.PLAYER_OUTER_ARMOR)),
                context.getModelManager()));
    }

    private static PlayerModel<TargetDummyEntity> bakeModel(boolean slim) {
        ModelPart root = LayerDefinition.create(PlayerModel.createMesh(CubeDeformation.NONE, slim), 64, 64).bakeRoot();
        return new PlayerModel<>(root, slim);
    }

    @Override
    public ResourceLocation getTextureLocation(TargetDummyEntity entity) {
        DummySkins.Skin skin = DummySkins.get(entity.getSkinName());
        return skin != null ? skin.texture() : TEXTURE;
    }

    @Override
    public void render(TargetDummyEntity entity, float entityYaw, float partialTick,
                       PoseStack pose, MultiBufferSource buffers, int packedLight) {
        DummySkins.Skin skin = DummySkins.get(entity.getSkinName());
        HumanoidModel<TargetDummyEntity> previous = this.model;
        if (skin != null) {
            PlayerModel<TargetDummyEntity> playerModel = skin.slim() ? this.slimModel : this.wideModel;
            playerModel.setAllVisible(true);
            this.model = playerModel;
        }
        try {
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
            } else {
                super.render(entity, entityYaw, partialTick, pose, buffers, packedLight);
            }
        } finally {
            this.model = previous;
        }
    }
}
