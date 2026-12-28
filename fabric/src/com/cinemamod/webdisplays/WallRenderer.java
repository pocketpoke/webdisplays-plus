package com.cinemamod.webdisplays;

import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.phys.Vec3;
import static com.cinemamod.webdisplays.WebDisplays.*;

final class WallRenderer implements BlockEntityRenderer<Panel, WallRenderer.State> {
    static final class State extends BlockEntityRenderState {
        DisplaysClient.View view;
    }
    public State createRenderState() { return new State(); }
    public boolean shouldRenderOffScreen() { return true; }

    public void extractRenderState(Panel panel, State state, float tick, Vec3 camera,
                                   ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(panel, state, tick, camera, overlay);
        state.view = DisplaysClient.active.get(panel);
    }

    public void submit(State state, PoseStack poses, SubmitNodeCollector collector, CameraRenderState camera) {
        var view = state.view;
        if (view == null || view.closed || view.getTextureView() == null) return;
        var wall = view.wall;
        collector.submitCustomGeometry(poses, RenderTypes.entityCutoutCull(view.id), (pose, vertices) -> {
            vertex(pose, vertices, wall, 0, 1);
            vertex(pose, vertices, wall, 1, 1);
            vertex(pose, vertices, wall, 1, 0);
            vertex(pose, vertices, wall, 0, 0);
        });
    }

    private static void vertex(PoseStack.Pose pose, VertexConsumer vertices, Wall wall, int u, int v) {
        var normal = wall.face();
        var right = wall.right();
        float offset = u * (wall.width() - .04f) - .48f;
        float x = .5f + right.getStepX() * offset + normal.getStepX() * .502f;
        float z = .5f + right.getStepZ() * offset + normal.getStepZ() * .502f;
        float y = .02f + (1 - v) * (wall.height() - .04f);
        vertices.addVertex(pose, x, y, z).setColor(-1).setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(0xf000f0)
                .setNormal(pose, normal.getStepX(), 0, normal.getStepZ());
    }
}
