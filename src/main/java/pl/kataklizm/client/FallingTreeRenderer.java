package pl.kataklizm.client;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.joml.Quaternionf;
import pl.kataklizm.entity.FallingTreeEntity;
import pl.kataklizm.world.Trees;

/** Całe drzewo obracane wokół podstawy pnia (albo wokół środka, gdy niesie je tornado). */
class FallingTreeRenderer extends EntityRenderer<FallingTreeEntity> {
    FallingTreeRenderer(EntityRendererProvider.Context c) { super(c); }

    @Override
    public void render(FallingTreeEntity e, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        float a = Mth.lerp(partial, e.before, e.angle);
        light = LevelRenderer.getLightColor(e.level(), BlockPos.containing(e.position().add(0, 2.5, 0)));
        pose.pushPose();
        // Oś obrotu jest pozioma i prostopadła do kierunku upadku.
        float h = e.heading();
        Quaternionf q = new Quaternionf().rotationAxis(a, Mth.sin(h), 0, -Mth.cos(h));
        if (e.lifted()) {
            pose.translate(0, 3, 0);
            pose.mulPose(q);
            pose.translate(-0.5, -3, -0.5);
        } else {
            pose.translate(0, 0.2, 0);
            pose.mulPose(q);
            pose.translate(-0.5, -0.2, -0.5);
        }
        var blocks = Minecraft.getInstance().getBlockRenderer();
        for (Trees.Part p : e.parts()) {
            pose.pushPose();
            pose.translate(p.x(), p.y(), p.z());
            blocks.renderSingleBlock(p.state(), pose, buffers, light, OverlayTexture.NO_OVERLAY);
            pose.popPose();
        }
        pose.popPose();
    }

    @Override
    public ResourceLocation getTextureLocation(FallingTreeEntity e) { return TextureAtlas.LOCATION_BLOCKS; }
}
