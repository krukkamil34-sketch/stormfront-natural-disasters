package pl.kataklizm.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import pl.kataklizm.Kataklizm;
import pl.kataklizm.physics.HurricaneProfile;
import pl.kataklizm.physics.Kind;
import pl.kataklizm.physics.Snapshot;

/** Ściana oka huraganu; chmury i pasma rysuje SkyRenderer. */
final class HurricaneRenderer {
    private static final ResourceLocation TEXTURE =
            ResourceLocation.fromNamespaceAndPath(Kataklizm.MODID, "textures/effect/vortex.png");
    private static final int SECTORS = 96;

    private HurricaneRenderer() {}

    static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.level.dimension() != net.minecraft.world.level.Level.OVERWORLD) return;
        if (ClientState.list.stream().noneMatch(s -> s.kind() == Kind.HURRICANE)) return;

        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        float time = (mc.level.getGameTime() % 240000) + partial;
        float light = 0.25f + 0.75f * mc.level.getSkyDarken(partial);
        Vec3 cam = event.getCamera().getPosition();
        Matrix4f pose = event.getPoseStack().last().pose();

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        RenderSystem.setShaderTexture(0, TEXTURE);
        RenderSystem.setShaderColor(1, 1, 1, 1);

        for (Snapshot s : ClientState.list) {
            if (s.kind() != Kind.HURRICANE) continue;
            double ahead = ClientState.staleTicks + partial;
            float x = (float) (s.x() + s.mx() * ahead - cam.x);
            float z = (float) (s.z() + s.mz() * ahead - cam.z);
            float ground = (float) (s.y() - cam.y);
            BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            HurricaneProfile p = HurricaneProfile.of(s.level());
            float env = (float) s.envelope();
            eyewall(b, pose, p, x, ground, z, time, light, env);
            BufferUploader.drawWithShader(b.buildOrThrow());
        }

        RenderSystem.enableCull();
        RenderSystem.depthMask(true);
        RenderSystem.disableBlend();
    }

    /** Ściana oka rozchylająca się ku górze ("efekt stadionu"). */
    private static void eyewall(BufferBuilder b, Matrix4f pose, HurricaneProfile p, float x, float ground, float z,
                                float time, float light, float env) {
        double spin = time * p.wind() / 6000.0;
        for (int layer = 0; layer < 3; layer++) {
            for (int j = 0; j < 8; j++) {
                for (int i = 0; i < SECTORS; i++) {
                    int[][] corners = {{i, j}, {i + 1, j}, {i + 1, j + 1}, {i, j + 1}};
                    for (int[] c : corners) {
                        float h = c[1] / 8f;
                        double a = c[0] * Math.PI * 2 / SECTORS;
                        double r = p.eye() + layer * p.rmax() * 0.14 + h * h * p.rmax() * 0.35;
                        float u = (float) ((a - spin * (1 - layer * 0.2)) / (Math.PI * 2) * 8 + h);
                        float grey = (0.3f + 0.3f * h + layer * 0.04f) * light;
                        float alpha = p.cloud() * env * (0.25f + 0.6f * h) * (layer == 0 ? 1 : 0.55f);
                        b.addVertex(pose, x + (float) (Math.cos(a) * r), ground + h * 74, z - (float) (Math.sin(a) * r))
                                .setUv(u, h * 2).setColor(grey, grey, grey * 1.1f, alpha);
                    }
                }
            }
        }
    }
}
