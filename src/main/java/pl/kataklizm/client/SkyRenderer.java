package pl.kataklizm.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import pl.kataklizm.Kataklizm;
import pl.kataklizm.physics.HurricaneProfile;
import pl.kataklizm.physics.Kind;
import pl.kataklizm.physics.Snapshot;
import pl.kataklizm.physics.TornadoShape;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Kłębiaste chmury i dym z miękkich "obłoków" oraz animowane płomienie. */
final class SkyRenderer {
    private static final ResourceLocation PUFF =
            ResourceLocation.fromNamespaceAndPath(Kataklizm.MODID, "textures/effect/puff.png");
    private static final ResourceLocation FLAME =
            ResourceLocation.fromNamespaceAndPath(Kataklizm.MODID, "textures/effect/flame.png");

    private record Puff(float x, float y, float z, float size, float r, float g, float b, float a, int variant) {}

    private static final List<Puff> puffs = new ArrayList<>();
    private static final List<BlockPos> fires = new ArrayList<>();
    private static long nextScan;

    private SkyRenderer() {}

    static void clear() {
        fires.clear();
        nextScan = 0;
    }

    /** Stała liczba pseudolosowa 0..1, żeby chmury nie migotały. */
    private static float rnd(int i, int salt) {
        double v = Math.sin(i * 12.9898 + salt * 78.233) * 43758.5453;
        return (float) (v - Math.floor(v));
    }

    static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || level.dimension() != net.minecraft.world.level.Level.OVERWORLD || ClientState.list.isEmpty()) return;

        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        float time = (level.getGameTime() % 240000) + partial;
        float light = 0.2f + 0.8f * level.getSkyDarken(partial);
        Camera camera = event.getCamera();
        Vec3 cam = camera.getPosition();
        Matrix4f pose = event.getPoseStack().last().pose();

        puffs.clear();
        boolean fire = false;
        for (Snapshot s : ClientState.list) {
            float ahead = ClientState.staleTicks + partial;
            float x = (float) (s.x() + s.mx() * ahead - cam.x), y = (float) (s.y() - cam.y);
            float z = (float) (s.z() + s.mz() * ahead - cam.z);
            switch (s.kind()) {
                case TORNADO -> supercell(s, x, y, z, time, light);
                case HURRICANE -> hurricane(s, x, y, z, time, light);
                case BLIZZARD -> blizzard(s, time, light);
                case WILDFIRE -> {
                    fire = true;
                    // Migawka pożaru nie porusza się w sposób ciągły, więc bez ekstrapolacji.
                    smoke(s, (float) (s.x() - cam.x), y, (float) (s.z() - cam.z), time, light);
                }
                case TSUNAMI -> { }
            }
        }

        RenderSystem.enableBlend();
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        RenderSystem.setShaderColor(1, 1, 1, 1);
        RenderSystem.defaultBlendFunc();
        drawPuffs(pose, camera);
        if (fire) {
            if (level.getGameTime() >= nextScan) scan(level, cam);
            drawFlames(pose, cam, time);
        }
        RenderSystem.defaultBlendFunc();
        RenderSystem.enableCull();
        RenderSystem.depthMask(true);
        RenderSystem.disableBlend();
    }

    /** Superkomórka: obniżona chmura stropowa, gruby wał burzowy i jasne kowadło u góry. */
    private static void supercell(Snapshot s, float x, float y, float z, float time, float light) {
        TornadoShape shape = TornadoShape.of(s.level());
        float env = (float) s.envelope();
        float wide = shape.top() * 4 + 45;
        float flash = rnd((int) (time / 3), s.id()) > 0.975f ? 0.45f : 0;
        for (int i = 0; i < 260; i++) {
            float layer = rnd(i, 1);
            boolean anvil = i > 200;
            float r = (float) Math.sqrt(rnd(i, 2)) * wide * (anvil ? 1.5f : 1);
            float a = rnd(i, 3) * 6.2832f - time * (0.0009f + 0.05f / (r + 10));
            float h = shape.height() + (anvil ? 34 + layer * 10 : layer * 22 - (r < shape.top() * 1.6f ? 6 : 0));
            float grey = (anvil ? 0.62f : 0.16f + layer * 0.3f) * light + (i % 9 == 0 ? flash : 0);
            puffs.add(new Puff(x + (float) Math.cos(a) * r, y + h, z + (float) Math.sin(a) * r, 11 + rnd(i, 4) * 15,
                    grey, grey, grey * 1.08f, (anvil ? 0.55f : 0.85f) * env, i & 3));
        }
    }

    /** Huragan: obłoki ułożone w spiralne pasma wokół czystego oka. */
    private static void hurricane(Snapshot s, float x, float y, float z, float time, float light) {
        HurricaneProfile p = HurricaneProfile.of(s.level());
        float env = (float) s.envelope();
        double spin = time * p.wind() / 16000.0;
        for (int i = 0; i < 1100; i++) {
            double r = p.eye() * 1.15 + Math.pow(rnd(i, 5), 1.5) * p.rmax() * 6;
            double a = rnd(i, 6) * Math.PI * 2 + spin * p.rmax() / Math.max(r, p.rmax() * 0.7);
            double band = 0.5 + 0.5 * Math.cos(p.arms() * (a + 1.8 * Math.log(r / p.rmax()) - spin));
            double wall = Math.exp(-Math.pow((r - p.rmax()) / (p.rmax() * 0.55), 2));
            double density = Math.max(wall, band * band * band);
            if (density < 0.12) continue;
            float h = 70 + rnd(i, 7) * 16 + (float) wall * 10;
            float grey = (float) (0.68 - 0.36 * density + rnd(i, 8) * 0.12) * light;
            puffs.add(new Puff(x + (float) (Math.cos(a) * r), y + h, z - (float) (Math.sin(a) * r),
                    (float) (12 + rnd(i, 9) * 14 + density * 8), grey, grey, grey * 1.1f,
                    (float) (p.cloud() * density) * env, i & 3));
        }
    }

    /** Zamieć: ciężkie chmury nad głową i tumany śniegu gnane nisko przy ziemi (wokół kamery). */
    private static void blizzard(Snapshot s, float time, float light) {
        Vec3 cam = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        double[] w = s.wind(cam.x, cam.y, cam.z, (long) time);
        float speed = (float) Math.hypot(w[0], w[2]);
        if (speed < 3) return;
        float strength = Math.min(1, speed / 25);
        for (int i = 0; i < 170; i++) {
            boolean low = i < 60;
            float span = low ? 70 : 300;
            double drift = time * (low ? 0.6 : 0.12) * s.vmax() / 25;
            float x = wrap(rnd(i, 11) * span + (float) (s.dx() * drift - cam.x), span);
            float z = wrap(rnd(i, 12) * span + (float) (s.dz() * drift - cam.z), span);
            float y = (float) (s.y() - cam.y) + (low ? rnd(i, 13) * 6 : 45 + rnd(i, 13) * 15);
            float grey = (low ? 0.92f : 0.55f) * light;
            float alpha = (low ? 0.2f : 0.7f) * strength * Math.min(1, (span / 2 - Math.max(Math.abs(x), Math.abs(z))) / 12);
            puffs.add(new Puff(x, y, z, low ? 4 + rnd(i, 14) * 5 : 22 + rnd(i, 14) * 18,
                    grey, grey, grey * 1.05f, alpha, i & 3));
        }
    }

    private static float wrap(float v, float span) {
        return ((v % span) + span) % span - span / 2;
    }

    /** Kolumna dymu unosząca się i znoszona z wiatrem, zwieńczona chmurą pirokumulusową. */
    private static void smoke(Snapshot s, float x, float y, float z, float time, float light) {
        float spread = (float) Math.min(40, s.radius());
        for (int i = 0; i < 240; i++) {
            float phase = (rnd(i, 21) + time * 0.0011f) % 1;
            float rise = (float) Math.pow(phase, 0.8) * 110;
            float drift = phase * phase * (float) s.vmax() * 6;
            float swirl = (float) Math.sin(time * 0.02f + i) * (2 + phase * 7);
            float px = x + (rnd(i, 22) - 0.5f) * spread * 1.4f + (float) s.dx() * drift + swirl;
            float pz = z + (rnd(i, 23) - 0.5f) * spread * 1.4f + (float) s.dz() * drift + (float) Math.cos(time * 0.017f + i) * phase * 7;
            float grey = (0.09f + phase * 0.45f) * light;
            // Dolna część dymu jest podświetlona ogniem.
            float glow = Math.max(0, 0.22f - phase) * 2.2f;
            float alpha = Math.min(1, phase * 9) * (1 - phase * phase) * 0.8f;
            puffs.add(new Puff(px, y + 3 + rise, pz, 3 + phase * 24, grey + glow, grey * 0.95f + glow * 0.4f, grey * 0.92f, alpha, i & 3));
        }
        if (s.radius() > 24) {
            float top = (float) s.vmax() * 6;
            for (int i = 0; i < 60; i++) {
                float grey = (0.62f + rnd(i, 24) * 0.3f) * light;
                puffs.add(new Puff(x + (float) s.dx() * top + (rnd(i, 25) - 0.5f) * 55, y + 108 + rnd(i, 26) * 28,
                        z + (float) s.dz() * top + (rnd(i, 27) - 0.5f) * 55, 12 + rnd(i, 28) * 14, grey, grey, grey, 0.7f, i & 3));
            }
        }
    }

    private static void drawPuffs(Matrix4f pose, Camera camera) {
        if (puffs.isEmpty()) return;
        // Od najdalszych, żeby przezroczystość mieszała się poprawnie.
        puffs.sort(Comparator.comparingDouble((Puff p) -> -(p.x * p.x + p.y * p.y + p.z * p.z)));
        Vector3f left = camera.getLeftVector(), up = camera.getUpVector();
        RenderSystem.setShaderTexture(0, PUFF);
        BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        for (Puff p : puffs) {
            float u = (p.variant % 2) * 0.5f, v = (p.variant / 2) * 0.5f;
            corner(b, pose, p, left, up, 1, -1, u, v + 0.5f, 0.72f);
            corner(b, pose, p, left, up, -1, -1, u + 0.5f, v + 0.5f, 0.72f);
            corner(b, pose, p, left, up, -1, 1, u + 0.5f, v, 1.12f);
            corner(b, pose, p, left, up, 1, 1, u, v, 1.12f);
        }
        BufferUploader.drawWithShader(b.buildOrThrow());
    }

    private static void corner(BufferBuilder b, Matrix4f pose, Puff p, Vector3f left, Vector3f up, int l, int t,
                               float u, float v, float shade) {
        b.addVertex(pose, p.x + (left.x * l + up.x * t) * p.size, p.y + (left.y * l + up.y * t) * p.size,
                        p.z + (left.z * l + up.z * t) * p.size)
                .setUv(u, v)
                .setColor(Math.min(1, p.r * shade), Math.min(1, p.g * shade), Math.min(1, p.b * shade), Math.max(0, Math.min(1, p.a)));
    }

    /** Raz na sekundę szuka ognia w promieniu 40 bloków. */
    private static void scan(ClientLevel level, Vec3 cam) {
        nextScan = level.getGameTime() + 20;
        fires.clear();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        int cx = (int) Math.floor(cam.x), cz = (int) Math.floor(cam.z);
        for (int ox = -40; ox <= 40; ox++) {
            for (int oz = -40; oz <= 40; oz++) {
                int top = level.getHeight(Heightmap.Types.WORLD_SURFACE, cx + ox, cz + oz);
                for (int y = top; y > top - 16; y--) {
                    p.set(cx + ox, y, cz + oz);
                    if (level.getBlockState(p).is(BlockTags.FIRE)) fires.add(p.immutable());
                }
            }
        }
        fires.sort(Comparator.comparingDouble((BlockPos f) -> f.distToCenterSqr(cam.x, cam.y, cam.z)));
        if (fires.size() > 450) fires.subList(450, fires.size()).clear();
    }

    private static void drawFlames(Matrix4f pose, Vec3 cam, float time) {
        if (fires.isEmpty()) return;
        Snapshot wind = null;
        for (Snapshot s : ClientState.list) if (s.kind() == Kind.WILDFIRE) wind = s;
        if (wind == null) return;
        // Mieszanie addytywne daje efekt świecenia.
        RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
        RenderSystem.setShaderTexture(0, FLAME);
        BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        for (BlockPos pos : fires) {
            int seed = pos.hashCode() & 0xffff;
            for (int k = 0; k < 2; k++) {
                float x = (float) (pos.getX() + 0.2 + rnd(seed, k) * 0.6 - cam.x);
                float y = (float) (pos.getY() - cam.y);
                float z = (float) (pos.getZ() + 0.2 + rnd(seed, k + 5) * 0.6 - cam.z);
                float flicker = 1 + 0.3f * (float) Math.sin(time * 0.6f + seed + k * 2);
                float height = (1.6f + rnd(seed, k + 9) * 2.2f) * flicker;
                float width = 0.55f + rnd(seed, k + 13) * 0.4f;
                float len = Math.max(0.01f, (float) Math.hypot(x, z));
                float sx = -z / len * width, sz = x / len * width;
                float lean = (float) wind.vmax() * 0.07f * flicker;
                float tx = x + (float) wind.dx() * lean, tz = z + (float) wind.dz() * lean;
                float u = (((int) (time / 2) + seed + k) % 4) * 0.25f;
                b.addVertex(pose, x - sx, y, z - sz).setUv(u, 1).setColor(1f, 1f, 1f, 0.9f);
                b.addVertex(pose, x + sx, y, z + sz).setUv(u + 0.25f, 1).setColor(1f, 1f, 1f, 0.9f);
                b.addVertex(pose, tx + sx, y + height, tz + sz).setUv(u + 0.25f, 0).setColor(1f, 0.85f, 0.7f, 0.8f);
                b.addVertex(pose, tx - sx, y + height, tz - sz).setUv(u, 0).setColor(1f, 0.85f, 0.7f, 0.8f);
            }
        }
        BufferUploader.drawWithShader(b.buildOrThrow());
    }
}
