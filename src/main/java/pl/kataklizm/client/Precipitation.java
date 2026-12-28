package pl.kataklizm.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
import pl.kataklizm.sim.Noise;

import java.util.Random;

/**
 * Deszcz, śnieg i grad niesione prawdziwym wiatrem: przy huraganie krople lecą niemal poziomo.
 * Krople żyją w pudełku wokół kamery i zawijają się na jego brzegach, więc ich liczba jest stała.
 */
final class Precipitation {
    private static final int MAX = 5200;
    private static final float[] PX = new float[MAX], PY = new float[MAX], PZ = new float[MAX], K = new float[MAX];
    private static double moveX, moveY, moveZ, oldX, oldY, oldZ;
    private static float vx, vy, vz;

    static {
        Random r = new Random(5);
        for (int i = 0; i < MAX; i++) {
            PX[i] = r.nextFloat();
            PY[i] = r.nextFloat();
            PZ[i] = r.nextFloat();
            K[i] = r.nextFloat();
        }
    }

    private Precipitation() {}

    static void tick() {
        oldX = moveX;
        oldY = moveY;
        oldZ = moveZ;
        boolean snow = ClientSky.snow > ClientSky.rain, hail = ClientSky.hail > 0.3f;
        float fall = snow ? 1.5f : hail ? 17 : 9.5f;
        float carry = snow ? 0.95f : hail ? 0.35f : 0.8f;
        vx += (ClientSky.wind[0] * carry - vx) * 0.15f;
        vz += (ClientSky.wind[2] * carry - vz) * 0.15f;
        vy += (-fall - vy) * 0.2f;
        moveX += vx * 0.05;
        moveY += vy * 0.05;
        moveZ += vz * 0.05;
    }

    private static float wrap(double v, float box) {
        double q = v / box;
        return (float) ((q - Math.floor(q)) * box);
    }

    static void render(RenderLevelStageEvent e) {
        float rain = ClientSky.rain, snow = ClientSky.snow, hail = ClientSky.hail;
        float power = Math.max(rain, Math.max(snow, hail));
        if (power < 0.04f || !ClientSky.active()) return;
        Minecraft mc = Minecraft.getInstance();
        Vec3 cam = e.getCamera().getPosition();
        float partial = e.getPartialTick().getGameTimeDeltaPartialTick(false);
        double mx = Mth.lerp(partial, oldX, moveX), my = Mth.lerp(partial, oldY, moveY), mz = Mth.lerp(partial, oldZ, moveZ);
        boolean white = snow > rain;
        int count = (int) (MAX * Math.min(1, power * (white ? 1.15f : 1)) * Math.min(1.25f, ClientConfig.QUALITY.get().particles) / 1.25f);
        float light = Math.max(mc.level.getBrightness(LightLayer.SKY, BlockPos.containing(cam)) / 15f * Mth.lerp(ClientSky.day(mc.level, partial), 0.12f, 0.92f), 0.12f) + Flashes.glow();

        Matrix4fStack stack = RenderSystem.getModelViewStack();
        stack.pushMatrix();
        stack.set(new Matrix4f(e.getModelViewMatrix()));
        RenderSystem.applyModelViewMatrix();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableCull();
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.setShader(GameRenderer::getPositionColorShader);
        BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);

        double t = (ClientSky.ticks + partial) * 0.05;
        for (int i = 0; i < count; i++) {
            // Dwie warstwy: gęsta blisko i rzadsza dalej.
            boolean near = i % 5 < 3;
            float box = near ? 15 : 34, tall = near ? 13 : 24;
            float speed = 0.8f + 0.4f * K[i];
            double sx = PX[i] * box + mx * speed, sy = PY[i] * tall + my * speed, sz = PZ[i] * box + mz * speed;
            if (white) {
                // Płatki wirują, zamiast spadać po linii prostej.
                sx += Math.sin(t * 1.7 + K[i] * 60) * 0.35;
                sz += Math.cos(t * 1.3 + K[i] * 90) * 0.35;
            }
            float x = wrap(sx - cam.x, box) - box / 2, y = wrap(sy - cam.y, tall) - tall / 2, z = wrap(sz - cam.z, box) - box / 2;
            double wx = cam.x + x, wz = cam.z + z;
            if (cam.y + y < Ground.top(wx, wz)) continue;
            float d2 = x * x + y * y + z * z;
            if (d2 < 0.36f) continue;
            float dist = Mth.sqrt(d2);
            float fade = Mth.clamp((box * 0.5f - dist) / (box * 0.18f), 0, 1) * Mth.clamp((dist - 0.6f) / 1.2f, 0, 1);
            if (fade <= 0) continue;
            boolean stone = hail > 0.05f && i % 7 == 0;
            float gust = white ? 0.55f + 0.9f * Noise.at(wx * 0.07 - t * 1.6, wz * 0.07, 9) : 1;
            float ux = vx * speed, uy = vy * speed, uz = vz * speed;
            float wide, len, r, g, bl, a;
            if (stone) {
                wide = 0.030f + 0.035f * K[i];
                len = 0.006f;
                r = g = bl = 0.95f;
                a = 0.95f;
            } else if (white) {
                wide = 0.022f + 0.022f * K[i];
                len = 0.0035f + 0.0085f * Math.min(1, Mth.sqrt(vx * vx + vz * vz) / 20);
                r = 0.96f;
                g = 0.975f;
                bl = 1;
                a = 0.85f * Math.min(1, gust);
            } else {
                wide = near ? 0.0085f : 0.014f;
                len = 0.034f;
                r = 0.66f;
                g = 0.73f;
                bl = 0.82f;
                a = 0.34f;
            }
            float v = Mth.sqrt(ux * ux + uy * uy + uz * uz);
            float ex = ux * len, ey = uy * len, ez = uz * len;
            float min = wide * 1.1f;
            if (v * len < min) {
                ex = ux / v * min;
                ey = uy / v * min;
                ez = uz / v * min;
            }
            // Szerokość prostopadła do ruchu i do kierunku patrzenia.
            float cx = ey * z - ez * y, cy = ez * x - ex * z, cz = ex * y - ey * x, n = Mth.sqrt(cx * cx + cy * cy + cz * cz);
            if (n < 1e-6f) continue;
            cx *= wide / n;
            cy *= wide / n;
            cz *= wide / n;
            a *= fade;
            float lr = r * light, lg = g * light, lb = bl * light, tail = white || stone ? a : a * 0.15f;
            b.addVertex(x - ex - cx, y - ey - cy, z - ez - cz).setColor(lr, lg, lb, tail);
            b.addVertex(x - ex + cx, y - ey + cy, z - ez + cz).setColor(lr, lg, lb, tail);
            b.addVertex(x + cx, y + cy, z + cz).setColor(lr, lg, lb, a);
            b.addVertex(x - cx, y - cy, z - cz).setColor(lr, lg, lb, a);
        }
        MeshData mesh = b.build();
        if (mesh != null) BufferUploader.drawWithShader(mesh);
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
        RenderSystem.depthMask(true);
        stack.popMatrix();
        RenderSystem.applyModelViewMatrix();
    }
}
