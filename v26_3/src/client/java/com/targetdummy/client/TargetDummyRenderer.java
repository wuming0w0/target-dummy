package com.targetdummy.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.targetdummy.TargetDummyEntity;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.ArmorModelSet;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.layers.CustomHeadLayer;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.client.renderer.entity.layers.WingsLayer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.entity.player.PlayerSkin;

/**
 * 假人渲染器：默认用原版僵尸贴图，设置皮肤后按正版皮肤渲染（支持宽/瘦手臂模型与外层），
 * 防具和手持物品照常显示；受击时在泛红之上叠加左右抖动。
 */
public class TargetDummyRenderer extends LivingEntityRenderer<TargetDummyEntity, DummyState, HumanoidModel<DummyState>> {
    private static final Identifier TEXTURE = Identifier.withDefaultNamespace("textures/entity/zombie/zombie.png");

    private final HumanoidModel<DummyState> zombieModel;
    private final DummyPlayerModel wideModel;
    private final DummyPlayerModel slimModel;

    public TargetDummyRenderer(EntityRendererProvider.Context context) {
        super(context, new HumanoidModel<DummyState>(context.bakeLayer(ModelLayers.ZOMBIE)), 0.5f);
        this.zombieModel = this.model;
        this.wideModel = bakeModel(false);
        this.slimModel = bakeModel(true);
        this.addLayer(new CustomHeadLayer<>(this, context.getModelSet(), context.getPlayerSkinRenderCache()));
        this.addLayer(new WingsLayer<>(this, context.getModelSet(), context.getEquipmentRenderer()));
        this.addLayer(new HumanoidArmorLayer<>(this,
                ArmorModelSet.bake(ModelLayers.PLAYER_ARMOR, context.getModelSet(), root -> new HumanoidModel<DummyState>(root)),
                context.getEquipmentRenderer()));
        this.addLayer(new ItemInHandLayer<>(this));
    }

    private static DummyPlayerModel bakeModel(boolean slim) {
        ModelPart root = LayerDefinition.create(PlayerModel.createMesh(CubeDeformation.NONE, slim), 64, 64).bakeRoot();
        return new DummyPlayerModel(root, slim);
    }

    @Override
    public DummyState createRenderState() {
        return new DummyState();
    }

    @Override
    public Identifier getTextureLocation(DummyState state) {
        return state.skin != null ? state.skin.body().texturePath() : TEXTURE;
    }

    @Override
    public void extractRenderState(TargetDummyEntity entity, DummyState state, float partialTick) {
        super.extractRenderState(entity, state, partialTick);
        HumanoidMobRenderer.extractHumanoidRenderState(entity, state, partialTick, this.itemModelResolver);
        state.leftArmPose = HumanoidMobRenderer.usesSpearPose(
                entity.getItemHeldByArm(HumanoidArm.LEFT), HumanoidArm.LEFT, entity)
                ? HumanoidModel.ArmPose.SPEAR : HumanoidModel.ArmPose.EMPTY;
        state.rightArmPose = HumanoidMobRenderer.usesSpearPose(
                entity.getItemHeldByArm(HumanoidArm.RIGHT), HumanoidArm.RIGHT, entity)
                ? HumanoidModel.ArmPose.SPEAR : HumanoidModel.ArmPose.EMPTY;

        PlayerSkin skin = DummySkins.get(entity.getSkinName());
        state.skin = skin;
        state.showHat = true;
        state.showJacket = skin != null;
        state.showLeftPants = skin != null;
        state.showRightPants = skin != null;
        state.showLeftSleeve = skin != null;
        state.showRightSleeve = skin != null;
        // 受击计时 hurtTime 受击瞬间为 10 逐 tick 递减，减 partialTick 做帧间插值让动画平滑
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

    /** 用命名牌或皮肤给假人起名后，头顶名字始终显示（原版怪物只在准星指着时显示） */
    @Override
    protected boolean shouldShowName(TargetDummyEntity entity, double distance) {
        return entity.isCustomNameVisible() || super.shouldShowName(entity, distance);
    }

    @Override
    public void submit(DummyState state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
        HumanoidModel<DummyState> previous = this.model;
        if (state.skin == null) {
            // 僵尸贴图是旧版 64x32 镜像 UV（左下两格透明），必须配基础 HumanoidModel，不能用玩家皮肤模型
            this.model = this.zombieModel;
        } else {
            this.model = state.skin.model() == PlayerModelType.SLIM ? this.slimModel : this.wideModel;
        }
        try {
            super.submit(state, pose, collector, camera);
        } finally {
            this.model = previous;
        }
    }
}
