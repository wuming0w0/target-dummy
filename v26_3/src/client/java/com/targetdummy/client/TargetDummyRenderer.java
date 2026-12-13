package com.targetdummy.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.targetdummy.TargetDummyEntity;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.entity.ArmorModelSet;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.resources.Identifier;

/**
 * 用原版僵尸的几何模型和贴图来渲染假人，省去自己画模型和贴图。
 * 受击时在原版泛红之上叠加左右抖动，打击反馈更明显。
 */
public class TargetDummyRenderer extends HumanoidMobRenderer<TargetDummyEntity, TargetDummyRenderer.DummyState, HumanoidModel<TargetDummyRenderer.DummyState>> {
    private static final Identifier TEXTURE = Identifier.withDefaultNamespace("textures/entity/zombie/zombie.png");

    public TargetDummyRenderer(EntityRendererProvider.Context context) {
        super(context, new HumanoidModel<>(context.bakeLayer(ModelLayers.ZOMBIE)), 0.5f);
        this.addLayer(new HumanoidArmorLayer<>(
                this,
                ArmorModelSet.bake(ModelLayers.ZOMBIE_ARMOR, context.getModelSet(), HumanoidModel::new),
                context.getEquipmentRenderer()));
    }

    @Override
    public DummyState createRenderState() {
        return new DummyState();
    }

    @Override
    public Identifier getTextureLocation(DummyState state) {
        return TEXTURE;
    }

    @Override
    public void extractRenderState(TargetDummyEntity entity, DummyState state, float partialTick) {
        super.extractRenderState(entity, state, partialTick);
        // 受击计时hurtTime受击瞬间为10逐tick递减，减partialTick做帧间插值让动画平滑
        state.hurtTime = Math.max(0.0f, entity.hurtTime - partialTick);
    }

    @Override
    protected void setupRotations(DummyState state, PoseStack pose, float bodyRot, float scale) {
        super.setupRotations(state, pose, bodyRot, scale);
        if (state.hurtTime > 0.0f) {
            float t = state.hurtTime / 10.0f;
            pose.rotateDegrees(Axis.ZP, (float) Math.sin(state.hurtTime * 1.5) * 6.0f * t);
        }
    }

    public static class DummyState extends HumanoidRenderState {
        public float hurtTime;
    }
}
