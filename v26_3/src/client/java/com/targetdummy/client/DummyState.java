package com.targetdummy.client;

import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.world.entity.player.PlayerSkin;

public class DummyState extends HumanoidRenderState {
    public float hurtTime;
    public PlayerSkin skin;
    public boolean showHat = true;
    public boolean showJacket;
    public boolean showLeftPants;
    public boolean showRightPants;
    public boolean showLeftSleeve;
    public boolean showRightSleeve;
}
