package pl.kataklizm.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
import pl.kataklizm.sim.Noise;

/** Wysokie płomienie nad ogniskami pożaru: im więcej paliwa płonie w polu 4x4, tym wyższe. */
final class Flames {
    private Flames() {}

    static void render(RenderLevelStageEvent e) {
        int[] s = Fx.spots();
        ShaderInstance shader = Shaders.get("flame");
        if (s.length == 0 || shader == null) return;
        Vec3 cam = e.getCamera().getPosition();
        Minecraft mc = Minecraft.getInstance();
        BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        for (int i = 0; i < s.length; i += 4) {
            float x = (float) (s[i] * 4 + 2 - cam.x), z = (float) (s[i + 2] * 4 + 2 - cam.z), y = (float) (s[i + 1] + 0.2 - cam.y);
            float d = (float) Math.sqrt(x * x + z * z);
            if (d > 280 || d < 0.5f) continue;
            int n = s[i + 3];
            float power = Math.min(1, n / 16f);
            int count = d < 70 ? 2 : 1;
            for (int k = 0; k < count; k++) {
                float seed = Noise.hash(s[i], s[i + 2], k * 31 + 7), seed2 = Noise.hash(s[i + 2], s[i], k * 17 + 3);
                float h = 1.6f + 9.5f * power * (0.65f + 0.6f * seed2), w = 1.9f + 3.2f * power;
                float px = x + (seed - 0.5f) * 3, pz = z + (seed2 - 0.5f) * 3;
                float rx = -pz / d * w * 0.5f, rz = px / d * w * 0.5f, base = y - 0.8f;
                float ratio = Math.min(1, h / w / 8);
                // Płomień kładzie się z wiatrem.
                float lx = ClientSky.wind[0] * 0.028f * h * 0.3f, lz = ClientSky.wind[2] * 0.028f * h * 0.3f;
                b.addVertex(px - rx, base, pz - rz).setUv(0, 0).setColor(seed, power, ratio, 0.95f);
                b.addVertex(px + rx, base, pz + rz).setUv(1, 0).setColor(seed, power, ratio, 0.95f);
                b.addVertex(px + rx + lx, base + h, pz + rz + lz).setUv(1, 1).setColor(seed, power, ratio, 0.95f);
                b.addVertex(px - rx + lx, base + h, pz - rz + lz).setUv(0, 1).setColor(seed, power, ratio, 0.95f);
            }
        }
        MeshData mesh = b.build();
        if (mesh == null) return;
        shader.setSampler("NoiseSampler", mc.getTextureManager().getTexture(VolumeRenderer.NOISE));
        shader.safeGetUniform("Time").set((ClientSky.ticks % 72000 + e.getPartialTick().getGameTimeDeltaPartialTick(false)) * 0.05f);
        shader.safeGetUniform("FogEnd").set(Math.min(FogFx.visibility() * 1.6f, 260f));
        Matrix4fStack stack = RenderSystem.getModelViewStack();
        stack.pushMatrix();
        stack.set(new Matrix4f(e.getModelViewMatrix()));
        RenderSystem.applyModelViewMatrix();
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.enableBlend();
        RenderSystem.blendFunc(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
        RenderSystem.setShader(() -> shader);
        BufferUploader.drawWithShader(mesh);
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
        RenderSystem.enableCull();
        RenderSystem.depthMask(true);
        stack.popMatrix();
        RenderSystem.applyModelViewMatrix();
    }
}
