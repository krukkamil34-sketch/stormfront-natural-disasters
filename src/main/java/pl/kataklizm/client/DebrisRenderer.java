package pl.kataklizm.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import pl.kataklizm.entity.DebrisEntity;

/** Lecący blok, koziołkujący tym szybciej, im szybciej leci. */
class DebrisRenderer extends EntityRenderer<DebrisEntity> {
    DebrisRenderer(EntityRendererProvider.Context c) {
        super(c);
        shadowRadius = 0.4f;
    }

    @Override
    public void render(DebrisEntity e, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        BlockState s = e.state();
        if (s.getRenderShape() != RenderShape.MODEL) return;
        pose.pushPose();
        float a = e.onGround() ? e.getId() * 40 : (e.tickCount + partial) * e.spin() + e.getId() * 40;
        pose.translate(0, 0.4, 0);
        pose.mulPose(Axis.YP.rotationDegrees(a * 0.8f));
        pose.mulPose(Axis.XP.rotationDegrees(e.onGround() ? 0 : a));
        pose.scale(0.8f, 0.8f, 0.8f);
        pose.translate(-0.5, -0.5, -0.5);
        Minecraft.getInstance().getBlockRenderer().renderSingleBlock(s, pose, buffers, light, OverlayTexture.NO_OVERLAY);
        pose.popPose();
    }

    @Override
    public ResourceLocation getTextureLocation(DebrisEntity e) { return TextureAtlas.LOCATION_BLOCKS; }
}
