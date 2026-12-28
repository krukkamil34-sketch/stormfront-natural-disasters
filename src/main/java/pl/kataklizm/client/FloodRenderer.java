package pl.kataklizm.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL12C;
import org.lwjgl.opengl.GL30C;
import org.lwjgl.system.MemoryUtil;

import java.nio.FloatBuffer;

/** Tafla wody powodziowej: stała siatka, której wysokości, prędkości i pianę czyta z tekstur karta graficzna. */
final class FloodRenderer {
    private static final int[] textures = new int[4];
    private static VertexBuffer mesh;
    private static int meshW, meshH, version = -1;
    private static ClientFlood shown;

    private FloodRenderer() {}

    private static void upload(int slot, float[] data, int w, int h) {
        if (textures[slot] == 0) textures[slot] = GlStateManager._genTexture();
        GlStateManager._bindTexture(textures[slot]);
        GlStateManager._texParameter(GL11C.GL_TEXTURE_2D, GL11C.GL_TEXTURE_MIN_FILTER, GL11C.GL_LINEAR);
        GlStateManager._texParameter(GL11C.GL_TEXTURE_2D, GL11C.GL_TEXTURE_MAG_FILTER, GL11C.GL_LINEAR);
        GlStateManager._texParameter(GL11C.GL_TEXTURE_2D, GL11C.GL_TEXTURE_WRAP_S, GL12C.GL_CLAMP_TO_EDGE);
        GlStateManager._texParameter(GL11C.GL_TEXTURE_2D, GL11C.GL_TEXTURE_WRAP_T, GL12C.GL_CLAMP_TO_EDGE);
        GlStateManager._pixelStore(GL11C.GL_UNPACK_ROW_LENGTH, 0);
        GlStateManager._pixelStore(GL11C.GL_UNPACK_SKIP_ROWS, 0);
        GlStateManager._pixelStore(GL11C.GL_UNPACK_SKIP_PIXELS, 0);
        GlStateManager._pixelStore(GL11C.GL_UNPACK_ALIGNMENT, 4);
        FloatBuffer b = MemoryUtil.memAllocFloat(data.length);
        try {
            b.put(data).flip();
            GL11C.glTexImage2D(GL11C.GL_TEXTURE_2D, 0, GL30C.GL_RGBA32F, w, h, 0, GL11C.GL_RGBA, GL11C.GL_FLOAT, b);
        } finally {
            MemoryUtil.memFree(b);
        }
    }

    private static void grid(int w, int h) {
        if (mesh != null && meshW == w && meshH == h) return;
        if (mesh != null) mesh.close();
        meshW = w;
        meshH = h;
        try (ByteBufferBuilder bytes = new ByteBufferBuilder(w * h * 4 * 12)) {
            BufferBuilder b = new BufferBuilder(bytes, VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION);
            for (int z = 0; z < h; z++) {
                for (int x = 0; x < w; x++) {
                    b.addVertex(x, 0, z);
                    b.addVertex(x, 0, z + 1);
                    b.addVertex(x + 1, 0, z + 1);
                    b.addVertex(x + 1, 0, z);
                }
            }
            mesh = new VertexBuffer(VertexBuffer.Usage.STATIC);
            mesh.bind();
            mesh.upload(b.buildOrThrow());
            VertexBuffer.unbind();
        }
    }

    static void render(RenderLevelStageEvent e) {
        ClientFlood f = ClientFlood.current();
        ShaderInstance s = Shaders.get("flood");
        if (f == null || s == null) return;
        f.poll();
        if (f.newer == null || !f.newer.visible() && !f.older.visible()) return;
        Minecraft mc = Minecraft.getInstance();
        int w = f.w + 1, h = f.h + 1;
        if (shown != f || version != f.version) {
            // Poprzednia nowa klatka staje się starą: wystarczy zamienić uchwyty i wysłać tylko świeże dane.
            boolean chain = shown == f && version == f.version - 1;
            if (chain) {
                int a = textures[0], b = textures[2];
                textures[0] = textures[1];
                textures[2] = textures[3];
                textures[1] = a;
                textures[3] = b;
            } else {
                upload(0, f.older.state(), w, h);
                upload(2, f.older.info(), w, h);
            }
            upload(1, f.newer.state(), w, h);
            upload(3, f.newer.info(), w, h);
            shown = f;
            version = f.version;
        }
        grid(f.w, f.h);

        float partial = e.getPartialTick().getGameTimeDeltaPartialTick(false);
        Vec3 cam = e.getCamera().getPosition();
        RenderTarget main = mc.getMainRenderTarget();
        RenderTarget depth = VolumeRenderer.copyDepth(main);
        VolumeRenderer.Light l = VolumeRenderer.Light.of(mc.level, partial, cam);
        float n = Mth.sqrt(l.sx() * l.sx() + l.sy() * l.sy() + l.sz() * l.sz());
        // Pod chmurami burzowymi słońce nie odbija się w wodzie.
        float clear = 1 - 0.85f * Math.max(ClientSky.dark, ClientSky.now.cloud * 0.6f) * (1 - ClientSky.eye);

        s.setSampler("StateA", textures[0]);
        s.setSampler("StateB", textures[1]);
        s.setSampler("InfoA", textures[2]);
        s.setSampler("InfoB", textures[3]);
        s.setSampler("NoiseSampler", mc.getTextureManager().getTexture(VolumeRenderer.NOISE));
        s.setSampler("DepthSampler", depth.getDepthTextureId());
        s.safeGetUniform("InvViewProj").set(new Matrix4f(e.getProjectionMatrix()).mul(e.getModelViewMatrix()).invert());
        s.safeGetUniform("Origin").set((float) (f.ox - cam.x), (float) (f.ref - cam.y), (float) (f.oz - cam.z));
        s.safeGetUniform("Blend").set(Mth.clamp((f.age + partial) / f.interval, 0, 1));
        s.safeGetUniform("GridSize").set((float) w, (float) h);
        s.safeGetUniform("Time").set((ClientSky.ticks % 72000 + partial) * 0.05f);
        s.safeGetUniform("SunDir").set(l.sx() / n, l.sy() / n, l.sz() / n);
        s.safeGetUniform("SunColor").set(l.r() * clear, l.g() * clear, l.b() * clear, l.day() * clear);
        s.safeGetUniform("SkyLight").set(l.ar(), l.ag(), l.ab());
        int rgb = mc.level.getBiome(BlockPos.containing(cam)).value().getWaterColor();
        s.safeGetUniform("WaterColor").set((rgb >> 16 & 255) / 255f * 0.52f + 0.02f, (rgb >> 8 & 255) / 255f * 0.60f + 0.03f, (rgb & 255) / 255f * 0.56f + 0.02f);

        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(true);
        RenderSystem.disableCull();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        mesh.bind();
        mesh.drawWithShader(e.getModelViewMatrix(), e.getProjectionMatrix(), s);
        VertexBuffer.unbind();
        RenderSystem.enableCull();
        RenderSystem.disableBlend();
    }

    static void forget() {
        shown = null;
        version = -1;
    }
}
