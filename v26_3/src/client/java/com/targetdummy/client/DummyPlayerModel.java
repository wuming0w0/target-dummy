package com.targetdummy.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.world.entity.HumanoidArm;

/**
 * 仿原版 PlayerModel 的玩家皮肤模型，但只接受假人的 DummyState（普通 HumanoidRenderState，
 * 不继承 AvatarRenderState——原版渲染分发会把 AvatarRenderState 交给玩家渲染器，导致崩溃/走错渲染器）。
 */
public class DummyPlayerModel extends HumanoidModel<DummyState> {
    private final boolean slim;
    private final ModelPart defaultJacket;
    private final ModelPart defaultLeftPants;
    private final ModelPart defaultRightPants;
    private final ModelPart defaultLeftSleeve;
    private final ModelPart defaultRightSleeve;

    public DummyPlayerModel(ModelPart root, boolean slim) {
        super(root, RenderTypes::entityTranslucent);
        this.slim = slim;
        this.defaultLeftSleeve = this.leftArm.getChild("left_sleeve");
        this.defaultRightSleeve = this.rightArm.getChild("right_sleeve");
        this.defaultLeftPants = this.leftLeg.getChild("left_pants");
        this.defaultRightPants = this.rightLeg.getChild("right_pants");
        this.defaultJacket = this.body.getChild("jacket");
    }

    @Override
    public void setupAnim(DummyState state) {
        this.hat.visible = state.showHat;
        this.defaultJacket.visible = state.showJacket;
        this.defaultLeftPants.visible = state.showLeftPants;
        this.defaultRightPants.visible = state.showRightPants;
        this.defaultLeftSleeve.visible = state.showLeftSleeve;
        this.defaultRightSleeve.visible = state.showRightSleeve;
        super.setupAnim(state);
    }

    @Override
    public void translateToHand(HumanoidRenderState state, HumanoidArm arm, PoseStack poseStack) {
        this.root.translateAndRotate(poseStack);
        ModelPart part = this.getArm(arm);
        if (this.slim) {
            float offset = 0.5F * (arm == HumanoidArm.RIGHT ? 1 : -1);
            part.x += offset;
            part.translateAndRotate(poseStack);
            part.x -= offset;
        } else {
            part.translateAndRotate(poseStack);
        }
    }
}
