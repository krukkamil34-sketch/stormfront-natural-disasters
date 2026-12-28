package pl.kataklizm.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import pl.kataklizm.Kataklizm;
import pl.kataklizm.sim.Funnel;
import pl.kataklizm.sim.Kind;
import pl.kataklizm.sim.Storm;

/**
 * Chmury, leje, huragany i dym jako prawdziwa objętość (ray marching). Liczone w mniejszej rozdzielczości
 * do osobnego bufora i nakładane na świat z uwzględnieniem głębi, więc zasłaniają je drzewa i budynki.
 */
public final class VolumeRenderer {
    static final ResourceLocation NOISE = Kataklizm.id("textures/effect/noise.png");
    private static RenderTarget volume, depth;
    private static boolean drawn;

    private VolumeRenderer() {}

    /** Kopia głębi świata z tej klatki; korzysta z niej też woda powodziowa. */
    static RenderTarget copyDepth(RenderTarget main) {
        if (depth == null) depth = new TextureTarget(main.width, main.height, true, Minecraft.ON_OSX);
        if (depth.width != main.width || depth.height != main.height) depth.resize(main.width, main.height, Minecraft.ON_OSX);
        if (main.isStencilEnabled() && !depth.isStencilEnabled()) depth.enableStencil();
        depth.copyDepthFrom(main);
        main.bindWrite(false);
        return depth;
    }

    static void quad() {
        BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION);
        b.addVertex(-1, -1, 0);
        b.addVertex(1, -1, 0);
        b.addVertex(1, 1, 0);
        b.addVertex(-1, 1, 0);
        BufferUploader.drawWithShader(b.buildOrThrow());
    }

    static void render(RenderLevelStageEvent e) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null || !ClientSky.active() || Shaders.get("composite") == null) return;
        float partial = e.getPartialTick().getGameTimeDeltaPartialTick(false);
        Vec3 cam = e.getCamera().getPosition();
        ClientConfig.Quality q = ClientConfig.QUALITY.get();
        RenderTarget main = mc.getMainRenderTarget();

        Matrix4f inv = new Matrix4f(e.getProjectionMatrix()).mul(e.getModelViewMatrix()).invert();
        Light light = Light.of(level, partial, cam);

        int w = Math.max(1, main.width / q.divide), h = Math.max(1, main.height / q.divide);
        if (volume == null) volume = new TextureTarget(w, h, false, Minecraft.ON_OSX);
        if (volume.width != w || volume.height != h) volume.resize(w, h, Minecraft.ON_OSX);
        volume.setFilterMode(9729);
        volume.setClearColor(0, 0, 0, 0);
        volume.clear(Minecraft.ON_OSX);
        volume.bindWrite(true);

        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.enableBlend();
        RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA, GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
        drawn = false;

        Pass pass = new Pass(main, inv, light, q, partial);
        if (ClientConfig.CLOUDS.get()) clouds(pass, cam, partial, q);
        for (Storm raw : ClientSky.storms()) {
            Storm s = raw.ahead(partial);
            if (s.distance(cam.x, cam.z) > 1900) continue;
            if (s.kind() == Kind.HURRICANE) hurricane(pass, s, cam, partial);
        }
        for (Storm raw : ClientSky.storms()) {
            Storm s = raw.ahead(partial);
            if (s.hasCloud() && s.distance(cam.x, cam.z) < 1700) storm(pass, s, cam, partial);
        }
        for (Storm raw : ClientSky.storms()) {
            Storm s = raw.ahead(partial);
            if (s.kind() == Kind.WILDFIRE && s.distance(cam.x, cam.z) < 1100) smoke(pass, s, cam);
        }

        main.bindWrite(true);
        if (drawn) {
            RenderTarget copy = copyDepth(main);
            ShaderInstance c = Shaders.get("composite");
            c.setSampler("VolumeSampler", volume.getColorTextureId());
            c.setSampler("DepthSampler", copy.getDepthTextureId());
            c.safeGetUniform("VolumeSize").set((float) volume.width, (float) volume.height);
            c.safeGetUniform("InvViewProj").set(inv);
            RenderSystem.setShader(() -> c);
            main.bindWrite(true);
            quad();
        }
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
        RenderSystem.enableCull();
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
    }

    /** Światło sceny wspólne dla wszystkich efektów. */
    record Light(float sx, float sy, float sz, float r, float g, float b, float day, float ar, float ag, float ab, float hr, float hg, float hb, float haze) {
        static Light of(ClientLevel level, float partial, Vec3 cam) {
            float t = level.getTimeOfDay(partial) * Mth.TWO_PI;
            float x = -Mth.sin(t), y = Mth.cos(t);
            float day = ClientSky.day(level, partial);
            float low = Mth.clamp(1 - Math.abs(y) * 3.2f, 0, 1);
            boolean moon = y < -0.05f;
            if (moon) {
                x = -x;
                y = -y;
            }
            float m = 0.10f + 0.09f * level.getMoonBrightness();
            float r = moon ? 0.55f * m : 1, g = moon ? 0.68f * m : 0.95f - 0.33f * low, b = moon ? m : 0.86f - 0.50f * low;
            float k = moon ? 1 : Math.max(0.05f, day);
            Vec3 sky = level.getSkyColor(cam, partial);
            float amb = Mth.lerp(day, 0.05f, 1);
            float[] fog = RenderSystem.getShaderFogColor();
            // W gęstej mgle dalekie chmury i leje giną tak samo jak teren.
            float haze = Math.max(0.0011f, FogFx.visibility() < 260 ? 1.7f / FogFx.visibility() : 0);
            return new Light(x, y, 0.12f, r * k, g * k, b * k, moon ? 0.25f : day,
                    (0.50f + 0.16f * (float) sky.x) * amb, (0.56f + 0.16f * (float) sky.y) * amb, (0.61f + 0.18f * (float) sky.z) * amb, fog[0], fog[1], fog[2], haze);
        }
    }

    /** Ustawia to, co wspólne dla wszystkich przebiegów, i rysuje pełny ekran. */
    record Pass(RenderTarget main, Matrix4f inv, Light l, ClientConfig.Quality q, float partial) {
        ShaderInstance begin(String id, int steps) {
            ShaderInstance s = Shaders.get(id);
            s.setSampler("NoiseSampler", Minecraft.getInstance().getTextureManager().getTexture(NOISE));
            s.setSampler("DepthSampler", main.getDepthTextureId());
            s.safeGetUniform("InvViewProj").set(inv);
            s.safeGetUniform("Time").set((ClientSky.ticks % 72000 + partial) * 0.05f);
            float n = Mth.sqrt(l.sx * l.sx + l.sy * l.sy + l.sz * l.sz);
            s.safeGetUniform("SunDir").set(l.sx / n, l.sy / n, l.sz / n);
            s.safeGetUniform("SunColor").set(l.r, l.g, l.b, l.day);
            s.safeGetUniform("SkyLight").set(l.ar, l.ag, l.ab);
            s.safeGetUniform("Haze").set(l.hr, l.hg, l.hb, l.haze);
            s.safeGetUniform("Quality").set((float) steps, 0f, 0f, 0f);
            return s;
        }

        void draw(ShaderInstance s) {
            RenderSystem.setShader(() -> s);
            quad();
            drawn = true;
        }
    }

    private static void clouds(Pass pass, Vec3 cam, float partial, ClientConfig.Quality q) {
        float cover = ClientSky.now.cloud;
        if (cover < 0.04f) return;
        Storm hole = null;
        for (Storm s : ClientSky.storms()) if (s.kind() == Kind.HURRICANE || s.hasCloud()) hole = s;
        float dark = Math.max(ClientSky.now.dark, ClientSky.dark * 0.6f);
        ShaderInstance s = pass.begin("clouds", Math.max(18, q.steps / 2));
        s.safeGetUniform("Layer").set((float) (188 - 14 * dark - cam.y), 58 + 34 * dark, cover, dark);
        s.safeGetUniform("Drift").set((float) (Mth.lerp(partial, ClientSky.oldDriftX, ClientSky.driftX) - cam.x) % 200000, ClientSky.ticks % 100000 * 0.0002f + 3,
                (float) (Mth.lerp(partial, ClientSky.oldDriftZ, ClientSky.driftZ) - cam.z) % 200000, 1f);
        if (hole != null) {
            float r = (hole.kind() == Kind.HURRICANE ? hole.reach() * 0.86f : 640) * Mth.clamp(hole.power() * 2, 0.05f, 1);
            s.safeGetUniform("Hole").set((float) (hole.x() - cam.x), r, (float) (hole.z() - cam.z), 110f);
        } else s.safeGetUniform("Hole").set(0f, 0f, 0f, 1f);
        Flashes.uniform(s, null, cam);
        pass.draw(s);
    }

    private static void storm(Pass pass, Storm s, Vec3 cam, float partial) {
        boolean tornado = s.kind() == Kind.TORNADO;
        ShaderInstance p = pass.begin("tornado", pass.q.steps);
        float power = s.power();
        float wind = s.wind() * power;
        float cond = tornado ? Funnel.condensation(wind) : 0;
        float visible = Math.max(1, Funnel.radius(1, cond, 0.3f));
        float[] bend = new float[4];
        Funnel.bend(s.seed(), s.level(), s.a(), s.vx(), s.vz(), (ClientSky.ticks + partial) * 0.05, bend);
        p.safeGetUniform("Center").set((float) (s.x() - cam.x), (float) (s.y() - cam.y), (float) (s.z() - cam.z));
        p.safeGetUniform("Funnel").set(tornado ? s.size() : 6f, cond, Funnel.BASE, 0.38f * s.wind() / (Math.max(1, s.size()) * visible));
        p.safeGetUniform("Bend").set(bend[0], bend[1], bend[2], bend[3]);
        float dust = tornado ? (float) Storm.smooth((power - 0.30) / 0.4) * s.b() : 0;
        p.safeGetUniform("Dust").set(s.size() * 2.3f + 6, 8 + s.size() * 1.25f, dust, tornado && s.level() >= 4 && power > 0.8f ? s.level() - 1f : 0f);
        p.safeGetUniform("DustColor").set((s.tint() >> 16 & 255) / 255f, (s.tint() >> 8 & 255) / 255f, (s.tint() & 255) / 255f);
        float cell = tornado ? 105 : s.size();
        float show = (float) Storm.smooth(power * 2.4 + 0.12);
        p.safeGetUniform("Storm").set(820f, 175f, cell, show);
        p.safeGetUniform("Rain").set(s.rainX(), (tornado ? 1.0f : 1.6f) * show, s.rainZ(), 0.45f + 0.09f * s.level());
        Flashes.uniform(p, s, cam);
        pass.draw(p);
    }

    private static void hurricane(Pass pass, Storm s, Vec3 cam, float partial) {
        ShaderInstance p = pass.begin("hurricane", pass.q.steps);
        p.safeGetUniform("Center").set((float) (s.x() - cam.x), (float) (s.y() - cam.y), (float) (s.z() - cam.z));
        p.safeGetUniform("Eye").set(s.c(), s.size(), s.reach(), 0.18f + 0.03f * s.level());
        p.safeGetUniform("Deck").set(88f, 122f, s.level() < 4 ? 2f : 3f, (float) Storm.smooth(s.power() * 2.2));
        p.safeGetUniform("Rain").set(0.5f, (s.age() + partial) * 0.004f, 0.25f + 0.07f * s.level(), 0f);
        Flashes.uniform(p, s, cam);
        pass.draw(p);
    }

    private static void smoke(Pass pass, Storm s, Vec3 cam) {
        ShaderInstance p = pass.begin("smoke", pass.q.steps);
        float n = Math.max(0.01f, Mth.sqrt(s.dirX() * s.dirX() + s.dirZ() * s.dirZ()));
        float heat = Math.min(1, s.c() + 0.12f);
        float[] w = {0, 0, 0};
        ClientSky.wind(s.x(), s.y() + 25, s.z(), w);
        float speed = Math.max(5, Mth.sqrt(w[0] * w[0] + w[2] * w[2]));
        p.safeGetUniform("Center").set((float) (s.x() - cam.x), (float) (s.y() - cam.y), (float) (s.z() - cam.z));
        p.safeGetUniform("Wind").set(s.dirX() / n, speed, s.dirZ() / n, 0f);
        p.safeGetUniform("Area").set(s.a(), s.b(), heat, s.power());
        p.safeGetUniform("Plume").set(3.2f + 4.2f * heat * 7 / speed, 70 + 75 * heat, 260 + 220 * heat, 0.10f + 0.09f * heat);
        p.safeGetUniform("SmokeColor").set(0.20f, 0.18f, 0.165f);
        pass.draw(p);
    }
}
