package pl.kataklizm.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import pl.kataklizm.Kataklizm;
import pl.kataklizm.content.Content;
import pl.kataklizm.physics.Kind;
import pl.kataklizm.physics.Snapshot;

/**
 * Łamiące się czoło tsunami: wypukła ściana wody, zawijający się grzbiet i piana.
 * Wysokość każdego pasa pochodzi z prawdziwej wody w świecie, więc za wałem fali nie ma.
 * W migawce tsunami: mx = przebyta odległość czoła (ujemna, gdy nie ma fali).
 */
final class WaveRenderer {
    private static final ResourceLocation TEXTURE =
            ResourceLocation.fromNamespaceAndPath(Kataklizm.MODID, "textures/effect/vortex.png");
    private static final int HALF = 48;
    /** Przekrój fali: {przesunięcie w przód, wysokość 0..1, czerwony, zielony, niebieski, alfa}. */
    private static final float[][] PROFILE = {
            {3.2f, 0.00f, 0.80f, 0.86f, 0.84f, 0.75f},
            {1.4f, 0.12f, 0.10f, 0.25f, 0.27f, 0.90f},
            {0.6f, 0.55f, 0.08f, 0.32f, 0.36f, 0.88f},
            {0.9f, 0.90f, 0.22f, 0.55f, 0.55f, 0.82f},
            {1.8f, 1.08f, 0.95f, 0.97f, 0.98f, 0.95f},
            {2.6f, 0.82f, 0.90f, 0.95f, 0.97f, 0.45f},
    };
    private static final float[][] BACK = {
            {-7f, 0.80f, 0.10f, 0.30f, 0.36f, 0.00f},
            {-2.5f, 1.00f, 0.55f, 0.70f, 0.72f, 0.80f},
            {1.8f, 1.08f, 0.95f, 0.97f, 0.98f, 0.95f},
    };

    private WaveRenderer() {}

    /** Wysokość fali (w blokach nad morzem) w danym pasie; 0 = brak. */
    private static float height(ClientLevel level, Snapshot s, int lane) {
        double d = s.mx() - 1;
        double x = s.x() + s.dx() * d - s.dz() * lane, z = s.z() + s.dz() * d + s.dx() * lane;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int y = (int) s.y() + 24; y > s.y() - 3; y--) {
            p.set((int) Math.floor(x), y, (int) Math.floor(z));
            if (level.getBlockState(p).is(Content.SURGE_WATER.get())) return (float) (y + 1 - s.y());
        }
        return 0;
    }

    /** Rozbryzgi na grzbiecie; zwraca głośność ryku (w skali wiatru, m/s). */
    static float effects(ClientLevel level, Snapshot s, Vec3 player) {
        if (s.mx() < 1) return 0;
        var random = level.random;
        double nearest = 1000;
        for (int i = 0; i < 60; i++) {
            int lane = random.nextInt(HALF * 2 + 1) - HALF;
            float h = height(level, s, lane);
            if (h <= 0) continue;
            double x = s.x() + s.dx() * s.mx() - s.dz() * lane, z = s.z() + s.dz() * s.mx() + s.dx() * lane;
            double y = s.y() + h;
            level.addParticle(ParticleTypes.CLOUD, true, x + random.nextDouble(), y + random.nextDouble(), z + random.nextDouble(),
                    s.dx() * 0.4, 0.12, s.dz() * 0.4);
            level.addParticle(ParticleTypes.SPLASH, x + s.dx() * 2, y, z + s.dz() * 2, s.dx() * 0.3, 0.3, s.dz() * 0.3);
            nearest = Math.min(nearest, Math.hypot(x - player.x, z - player.z));
        }
        return (float) Math.max(0, 70 * (1 - nearest / 140));
    }

    static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.level.dimension() != net.minecraft.world.level.Level.OVERWORLD) return;

        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        float time = (mc.level.getGameTime() % 24000) + partial;
        float light = 0.25f + 0.75f * mc.level.getSkyDarken(partial);
        Vec3 cam = event.getCamera().getPosition();
        Matrix4f pose = event.getPoseStack().last().pose();

        for (Snapshot s : ClientState.list) {
            if (s.kind() != Kind.TSUNAMI || s.mx() < 1) continue;
            float[] h = new float[HALF * 2 + 1];
            for (int i = 0; i < h.length; i++) h[i] = height(mc.level, s, i - HALF);
            BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            double front = s.mx() + Math.min(8, ClientState.staleTicks + partial) * 0.6;
            for (int i = 0; i < h.length - 1; i++) {
                if (h[i] <= 0 || h[i + 1] <= 0) continue;
                sheet(b, pose, s, cam, PROFILE, h, i, front, time, light);
                sheet(b, pose, s, cam, BACK, h, i, front, time, light);
            }
            MeshData mesh = b.build();
            if (mesh == null) continue;
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.enableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
            RenderSystem.setShaderTexture(0, TEXTURE);
            RenderSystem.setShaderColor(1, 1, 1, 1);
            BufferUploader.drawWithShader(mesh);
            RenderSystem.enableCull();
            RenderSystem.depthMask(true);
            RenderSystem.disableBlend();
        }
    }

    private static void sheet(BufferBuilder b, Matrix4f pose, Snapshot s, Vec3 cam, float[][] profile, float[] h,
                              int i, double front, float time, float light) {
        for (int k = 0; k < profile.length - 1; k++) {
            vertex(b, pose, s, cam, profile[k], h, i, front, time, light);
            vertex(b, pose, s, cam, profile[k], h, i + 1, front, time, light);
            vertex(b, pose, s, cam, profile[k + 1], h, i + 1, front, time, light);
            vertex(b, pose, s, cam, profile[k + 1], h, i, front, time, light);
        }
    }

    private static void vertex(BufferBuilder b, Matrix4f pose, Snapshot s, Vec3 cam, float[] p, float[] h, int i,
                               double front, float time, float light) {
        int lane = i - HALF;
        // Wygładzenie sąsiednich pasów i nieregularny, falujący grzbiet.
        float height = (h[Math.max(0, i - 1)] + 2 * h[i] + h[Math.min(h.length - 1, i + 1)]) / 4;
        float noise = (float) (Math.sin(lane * 0.31 + time * 0.11) + 0.5 * Math.sin(lane * 0.83 - time * 0.17));
        double d = front + p[0] + noise * 0.5 * p[1];
        double x = s.x() + s.dx() * d - s.dz() * lane, z = s.z() + s.dz() * d + s.dx() * lane;
        double y = s.y() + 0.8 + p[1] * (height + noise * 0.3);
        b.addVertex(pose, (float) (x - cam.x), (float) (y - cam.y), (float) (z - cam.z))
                .setUv(lane / 14f, p[1] * 1.5f - time * 0.05f + p[0] * 0.08f)
                .setColor(p[2] * light, p[3] * light, p[4] * light, p[5]);
    }
}
