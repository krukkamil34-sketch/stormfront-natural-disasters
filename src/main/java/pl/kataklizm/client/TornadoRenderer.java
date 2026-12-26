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
import pl.kataklizm.physics.Kind;
import pl.kataklizm.physics.Snapshot;
import pl.kataklizm.physics.TornadoShape;

/** Trójwymiarowy lej: warstwy obracającej się kondensacji, chmura stropowa i kłąb pyłu. */
final class TornadoRenderer {
    private static final ResourceLocation TEXTURE =
            ResourceLocation.fromNamespaceAndPath(Kataklizm.MODID, "textures/effect/vortex.png");
    private static final int SIDES = 40, RINGS = 32;

    private TornadoRenderer() {}

    static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.level.dimension() != net.minecraft.world.level.Level.OVERWORLD) return;
        if (ClientState.list.stream().noneMatch(s -> s.kind() == Kind.TORNADO)) return;

        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        float time = (mc.level.getGameTime() % 24000) + partial;
        float daylight = mc.level.getSkyDarken(partial);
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
            if (s.kind() != Kind.TORNADO) continue;
            // Płynny ruch między pakietami z serwera.
            double ahead = ClientState.staleTicks + partial;
            float x = (float) (s.x() + s.mx() * ahead - cam.x);
            float y = (float) (s.y() - cam.y);
            float z = (float) (s.z() + s.mz() * ahead - cam.z);
            draw(pose, s, TornadoShape.of(s.level()), x, y, z, time, daylight);
        }

        RenderSystem.enableCull();
        RenderSystem.depthMask(true);
        RenderSystem.disableBlend();
    }

    private static void draw(Matrix4f pose, Snapshot s, TornadoShape shape, float x, float y, float z,
                             float time, float daylight) {
        BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        float env = (float) Math.max(0.05, s.envelope());
        float light = 0.25f + 0.75f * daylight;
        float grey = shape.shade() * light;
        // Prędkość kątowa rośnie z siłą wiatru.
        float spin = (float) s.vmax() / 1500f;
        double speed = Math.max(1e-6, Math.hypot(s.mx(), s.mz()));
        float lx = (float) (-s.mx() / speed), lz = (float) (-s.mz() / speed);

        // Lej: zewnętrzna mgiełka, właściwa ściana i ciemny rdzeń.
        funnel(b, pose, shape, x, y, z, lx, lz, time, env, 1.35f, grey * 1.15f, shape.alpha() * 0.35f, spin * 0.6f);
        funnel(b, pose, shape, x, y, z, lx, lz, time, env, 1.0f, grey, shape.alpha(), spin);
        funnel(b, pose, shape, x, y, z, lx, lz, time, env, 0.65f, grey * 0.65f, shape.alpha(), spin * 1.4f);

        // Wiry satelitarne w EF4-EF5.
        for (int i = 0; i < shape.subVortices(); i++) {
            float a = -time * spin * 0.7f + i * 6.2832f / shape.subVortices();
            float orbit = shape.bottom() * 1.45f;
            funnel(b, pose, TornadoShape.of(0), x + (float) Math.cos(a) * orbit, y, z + (float) Math.sin(a) * orbit,
                    lx, lz, time + i * 37, env, 1.3f, grey, 0.75f * env, spin * 2);
        }

        // Pył i szczątki przy ziemi; pojawiają się, zanim lej dotknie gruntu.
        float dust = Math.max(shape.bottom() * 2.2f, 7);
        for (int i = 0; i < 3; i++) {
            float r = dust * (1 + i * 0.35f);
            wall(b, pose, x, y - 1, z, r, r * 0.7f, 4 + i * 2 + shape.bottom() * 0.25f,
                    time * spin * (1.3f - i * 0.3f), 0.42f * light, 0.31f * light, 0.21f * light, (0.8f - i * 0.2f) * env);
        }

        BufferUploader.drawWithShader(b.buildOrThrow());
    }

    private static void funnel(BufferBuilder b, Matrix4f pose, TornadoShape shape, float x, float y, float z,
                               float lx, float lz, float time, float env, float scale, float grey, float alpha, float spin) {
        // Lej schodzi z chmury w trakcie formowania i unosi się podczas zaniku.
        float lowest = Math.max(0, 1 - env * 1.15f);
        for (int j = 0; j < RINGS; j++) {
            float h0 = lowest + (1 - lowest) * j / RINGS, h1 = lowest + (1 - lowest) * (j + 1) / RINGS;
            for (int i = 0; i < SIDES; i++) {
                int[][] corners = {{i, 0}, {i + 1, 0}, {i + 1, 1}, {i, 1}};
                for (int[] c : corners) {
                    float h = c[1] == 0 ? h0 : h1;
                    float a = c[0] * 6.2832f / SIDES;
                    float ripple = 1 + 0.07f * (float) Math.sin(a * 3 - time * spin * 3 + h * 17);
                    float r = shape.radius(h) * scale * ripple * (0.35f + 0.65f * env);
                    // Wygięcie: góra wyprzedza dół, a lina dodatkowo faluje.
                    float bend = (1 - h) * (1 - h) * shape.wobble() * 4;
                    float sx = lx * bend + (float) Math.sin(time * 0.04f + h * 6) * shape.wobble() * (float) Math.sin(h * 3.1416f);
                    float sz = lz * bend + (float) Math.cos(time * 0.033f + h * 5) * shape.wobble() * (float) Math.sin(h * 3.1416f);
                    float u = c[0] * 2f / SIDES + time * spin / 6.2832f * 2 + h * 0.8f;
                    float v = h * shape.height() / 24f - time * 0.012f;
                    float fade = Math.min(1, 0.45f + (h - lowest) * 4);
                    float g = grey * (1.1f - 0.35f * h);
                    vertex(b, pose, x + sx + (float) Math.cos(a) * r, y + h * shape.height(),
                            z + sz + (float) Math.sin(a) * r, u, v, g, g, g * 1.06f, alpha * fade);
                }
            }
        }
    }

    private static void wall(BufferBuilder b, Matrix4f pose, float x, float y, float z, float low, float high,
                             float height, float angle, float r, float g, float bl, float alpha) {
        for (int i = 0; i < SIDES; i++) {
            float a0 = i * 6.2832f / SIDES, a1 = (i + 1) * 6.2832f / SIDES;
            float u0 = i * 4f / SIDES + angle, u1 = (i + 1) * 4f / SIDES + angle;
            vertex(b, pose, x + (float) Math.cos(a0) * low, y, z + (float) Math.sin(a0) * low, u0, 1, r, g, bl, alpha);
            vertex(b, pose, x + (float) Math.cos(a1) * low, y, z + (float) Math.sin(a1) * low, u1, 1, r, g, bl, alpha);
            vertex(b, pose, x + (float) Math.cos(a1) * high, y + height, z + (float) Math.sin(a1) * high, u1, 0, r, g, bl, 0);
            vertex(b, pose, x + (float) Math.cos(a0) * high, y + height, z + (float) Math.sin(a0) * high, u0, 0, r, g, bl, 0);
        }
    }

    private static void vertex(BufferBuilder b, Matrix4f pose, float x, float y, float z, float u, float v,
                               float r, float g, float bl, float a) {
        b.addVertex(pose, x, y, z).setUv(u, v).setColor(Math.min(1, r), Math.min(1, g), Math.min(1, bl), a);
    }
}
