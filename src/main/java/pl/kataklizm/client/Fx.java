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
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import pl.kataklizm.Kataklizm;
import pl.kataklizm.net.Net;
import pl.kataklizm.sim.Kind;
import pl.kataklizm.sim.Storm;

import java.util.ArrayList;
import java.util.List;

/** Szczątki, liście, pył, iskry, popiół i pył wodny. Wszystko porusza się w tym samym polu wiatru co reszta świata. */
final class Fx {
    private static final int CHUNK = 0, LEAF = 1, PUFF = 2, EMBER = 3, ASH = 4, SPRAY = 5, STONE = 6;
    private static final ResourceLocation PUFF_TEXTURE = Kataklizm.id("textures/effect/puff.png");
    private static final RandomSource R = RandomSource.create();
    private static final List<P> live = new ArrayList<>();
    private static final float[] W = new float[3];
    private static int[] spots = {};
    /** Ile dźwięków pękających bloków wolno jeszcze zagrać; odnawia się powoli, żeby nie zapchać kanałów dźwięku. */
    private static float sounds;

    private static final class P {
        int type, age, life, rgb;
        double x, y, z, ox, oy, oz;
        float vx, vy, vz, size, rot, spin, ax, ay, az, alpha, light = 1, stretch = 1;
        TextureAtlasSprite sprite;
        boolean rest;
    }

    private Fx() {}

    static void clear() {
        live.clear();
        spots = new int[0];
    }

    static void spots(int[] s) { spots = s; }

    static int[] spots() { return spots; }

    private static int limit() { return (int) (2400 * ClientConfig.QUALITY.get().particles); }

    private static P add(int type, double x, double y, double z, float size, int life) {
        if (live.size() >= limit()) return null;
        P p = new P();
        p.type = type;
        p.x = p.ox = x;
        p.y = p.oy = y;
        p.z = p.oz = z;
        p.size = size;
        p.life = life;
        p.alpha = 1;
        p.rgb = 0xffffff;
        p.rot = R.nextFloat() * 6.28f;
        p.spin = (R.nextFloat() - 0.5f) * 0.9f;
        p.ax = R.nextFloat() - 0.5f;
        p.ay = R.nextFloat() - 0.5f;
        p.az = R.nextFloat() - 0.5f;
        float n = Mth.sqrt(p.ax * p.ax + p.ay * p.ay + p.az * p.az) + 1e-4f;
        p.ax /= n;
        p.ay /= n;
        p.az /= n;
        light(p);
        live.add(p);
        return p;
    }

    private static void light(P p) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        BlockPos b = BlockPos.containing(p.x, p.y + 0.3, p.z);
        float sky = level.getBrightness(LightLayer.SKY, b) / 15f * Mth.lerp(ClientSky.day(level, 0), 0.14f, 1 - 0.35f * ClientSky.dark);
        p.light = Math.max(0.1f, Math.max(sky, level.getBrightness(LightLayer.BLOCK, b) / 15f * 0.9f));
    }

    private static float rnd(float a) { return (R.nextFloat() - 0.5f) * 2 * a; }

    /** Kawałki bloku lecące z miejsca, w którym został zniszczony. */
    static void torn(Net.Torn p) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        for (int i = 0; i < p.pos().length; i++) {
            BlockPos pos = BlockPos.of(p.pos()[i]);
            double d = Math.sqrt(pos.distToCenterSqr(mc.player.position()));
            if (d > 200) continue;
            BlockState s = Block.stateById(p.state()[i]);
            int pieces = d > 110 ? 1 : 2 + R.nextInt(2);
            boolean leaf = s.is(BlockTags.LEAVES) || !s.blocksMotion();
            for (int k = 0; k < pieces; k++) piece(s, pos, leaf, p.cause());
            if (!leaf && d < 90 && R.nextInt(2) == 0) dust(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, s.getMapColor(mc.level, pos).col, 0.9f + R.nextFloat());
            if (d < 40 && sounds > 0) {
                sounds--;
                mc.level.playLocalSound(pos, s.getSoundType().getBreakSound(), net.minecraft.sounds.SoundSource.BLOCKS, 0.9f, 0.7f + R.nextFloat() * 0.3f, false);
            }
        }
    }

    private static void piece(BlockState s, BlockPos pos, boolean leaf, byte cause) {
        Minecraft mc = Minecraft.getInstance();
        P c = add(leaf ? LEAF : CHUNK, pos.getX() + R.nextDouble(), pos.getY() + R.nextDouble(), pos.getZ() + R.nextDouble(), leaf ? 0.16f + 0.14f * R.nextFloat() : 0.16f + 0.30f * R.nextFloat(), 160 + R.nextInt(420));
        if (c == null) return;
        look(c, s, pos);
        if (!leaf && (s.is(BlockTags.PLANKS) || s.is(BlockTags.LOGS) || s.is(BlockTags.WOODEN_STAIRS) || s.is(BlockTags.WOODEN_SLABS))) c.stretch = 1.8f + R.nextFloat() * 1.8f;
        ClientSky.wind(c.x, c.y, c.z, W);
        float k = cause == Net.Torn.COLLAPSE ? 0.004f : 0.016f;
        c.vx = W[0] * k + rnd(0.10f);
        c.vy = Math.max(0, W[1]) * 0.016f + (cause == Net.Torn.COLLAPSE ? 0 : 0.14f) + rnd(0.08f);
        c.vz = W[2] * k + rnd(0.10f);
    }

    private static void look(P c, BlockState s, BlockPos pos) {
        Minecraft mc = Minecraft.getInstance();
        c.sprite = mc.getBlockRenderer().getBlockModelShaper().getParticleIcon(s);
        int tint = s.is(Blocks.GRASS_BLOCK) ? -1 : mc.getBlockColors().getColor(s, mc.level, pos, 0);
        c.rgb = tint == -1 ? 0xffffff : tint;
    }

    static void dust(double x, double y, double z, int rgb, float size) {
        P d = add(PUFF, x, y, z, size, 50 + R.nextInt(60));
        if (d == null) return;
        d.rgb = rgb;
        d.alpha = 0.34f;
        d.vy = 0.03f;
    }

    // ------------------------------------------------------------------ ciągłe źródła

    static void tick(Minecraft mc) {
        ClientLevel level = mc.level;
        if (level == null) {
            live.clear();
            return;
        }
        Vec3 c = mc.gameRenderer.getMainCamera().getPosition();
        sources(level, c);
        sounds = Math.min(4, sounds + 0.7f);
        for (int i = live.size() - 1; i >= 0; i--) {
            P p = live.get(i);
            if (++p.age >= p.life || c.distanceToSqr(p.x, p.y, p.z) > 260 * 260) {
                live.set(i, live.getLast());
                live.removeLast();
                continue;
            }
            step(p);
        }
    }

    private static void step(P p) {
        p.ox = p.x;
        p.oy = p.y;
        p.oz = p.z;
        if (p.rest) return;
        ClientSky.wind(p.x, p.y, p.z, W);
        float wx = W[0] / 20, wy = W[1] / 20, wz = W[2] / 20;
        switch (p.type) {
            case CHUNK -> {
                float rx = wx - p.vx, ry = wy - p.vy, rz = wz - p.vz, r = Mth.sqrt(rx * rx + ry * ry + rz * rz), k = Math.min(0.22f, 0.085f * r / (0.4f + p.size));
                p.vx += rx * k;
                p.vy += (wy > 0.2f ? ry * k * 1.6f : 0) - 0.045f;
                p.vz += rz * k;
            }
            case LEAF -> {
                p.vx += (wx - p.vx) * 0.13f + rnd(0.012f);
                p.vy += (wy - 0.045f - p.vy) * 0.13f + rnd(0.018f);
                p.vz += (wz - p.vz) * 0.13f + rnd(0.012f);
            }
            case PUFF -> {
                p.vx += (wx - p.vx) * 0.16f;
                p.vy += (wy + 0.012f - p.vy) * 0.12f;
                p.vz += (wz - p.vz) * 0.16f;
                p.size *= 1.014f;
            }
            case EMBER -> {
                p.vx += (wx - p.vx) * 0.12f + rnd(0.02f);
                p.vy += (wy + 0.10f * (1 - p.age / (float) p.life) - 0.02f - p.vy) * 0.10f + rnd(0.02f);
                p.vz += (wz - p.vz) * 0.12f + rnd(0.02f);
            }
            case ASH -> {
                p.vx += (wx - p.vx) * 0.10f + rnd(0.01f);
                p.vy += (-0.05f - p.vy) * 0.10f;
                p.vz += (wz - p.vz) * 0.10f + rnd(0.01f);
            }
            default -> {
                p.vx += (wx - p.vx) * 0.02f;
                p.vy -= p.type == SPRAY ? 0.028f : 0.05f;
                p.vz += (wz - p.vz) * 0.02f;
            }
        }
        p.x += p.vx;
        p.y += p.vy;
        p.z += p.vz;
        p.rot += p.spin * Math.min(1, 0.25f + Mth.sqrt(p.vx * p.vx + p.vy * p.vy + p.vz * p.vz));
        int top = Ground.top(p.x, p.z);
        if (p.type != PUFF && p.type != EMBER && p.y < top && p.oy > top - 3) {
            p.y = top + 0.02;
            if (p.type == SPRAY) p.age = p.life;
            else if (p.type == STONE && p.vy < -0.1f) {
                p.vy *= -0.32f;
                p.vx += rnd(0.08f);
                p.vz += rnd(0.08f);
            } else {
                p.vy = p.type == CHUNK && p.vy < -0.2f ? -p.vy * 0.25f : 0;
                p.vx *= 0.55f;
                p.vz *= 0.55f;
                p.spin *= 0.6f;
                if (Math.abs(p.vx) + Math.abs(p.vz) < 0.02f && p.vy == 0) {
                    p.rest = true;
                    p.life = Math.min(p.life, p.age + 100);
                }
            }
        }
        if (p.age % 12 == 0) light(p);
    }

    private static void sources(ClientLevel level, Vec3 c) {
        float amount = ClientConfig.QUALITY.get().particles;
        for (Storm s : ClientSky.storms()) {
            double d = s.distance(c.x, c.z);
            if (s.kind() == Kind.TORNADO && d < 240 && s.power() > 0.35f) orbit(level, s, amount);
        }
        float wind = Mth.sqrt(ClientSky.wind[0] * ClientSky.wind[0] + ClientSky.wind[2] * ClientSky.wind[2]);
        // Wiatr zrywa pojedyncze liście i podrywa kurz.
        if (wind > 11) {
            for (int i = 0; i < Math.min(5, wind * 0.09f) * amount; i++) {
                double x = c.x - ClientSky.wind[0] / wind * 16 + rnd(20), z = c.z - ClientSky.wind[2] / wind * 16 + rnd(20);
                BlockPos p = BlockPos.containing(x, c.y + rnd(9), z);
                BlockState s = level.getBlockState(p);
                if (s.is(BlockTags.LEAVES)) {
                    P l = add(LEAF, x, p.getY() + 0.5, z, 0.10f + 0.08f * R.nextFloat(), 130);
                    if (l != null) look(l, s, p);
                }
            }
        }
        if (ClientSky.snow > 0.3f && wind > 8) {
            // Śnieg wędrujący tuż nad ziemią.
            for (int i = 0; i < 3 * amount; i++) {
                double x = c.x + rnd(16), z = c.z + rnd(16);
                int top = Ground.top(x, z);
                if (Math.abs(top - c.y) > 9) continue;
                P p = add(PUFF, x, top + 0.25, z, 0.7f + R.nextFloat(), 26);
                if (p != null) {
                    p.alpha = 0.20f;
                    p.vx = ClientSky.wind[0] * 0.03f;
                    p.vz = ClientSky.wind[2] * 0.03f;
                }
            }
        }
        if (ClientSky.hail > 0.1f) {
            for (int i = 0; i < 9 * ClientSky.hail * amount; i++) {
                double x = c.x + rnd(15), z = c.z + rnd(15);
                int top = Ground.top(x, z);
                if (top < c.y - 18 || top > c.y + 10) continue;
                P p = add(STONE, x, top + 0.05, z, 0.045f + 0.05f * R.nextFloat(), 60);
                if (p != null) {
                    p.vy = 0.16f + R.nextFloat() * 0.16f;
                    p.vx = rnd(0.07f);
                    p.vz = rnd(0.07f);
                    p.sprite = Minecraft.getInstance().getBlockRenderer().getBlockModelShaper().getParticleIcon(Blocks.SNOW_BLOCK.defaultBlockState());
                }
            }
        }
        fire(c, amount);
        water(c, amount);
    }

    /** Szczątki krążące wokół tornada: podkład, do którego dochodzą prawdziwe wyrwane bloki. */
    private static void orbit(ClientLevel level, Storm s, float amount) {
        int n = Math.round((2 + s.level() * 1.5f) * s.power() * amount);
        for (int i = 0; i < n; i++) {
            double a = R.nextDouble() * Math.PI * 2, r = s.size() * (0.5 + 1.8 * R.nextDouble());
            double x = s.x() + Math.cos(a) * r, z = s.z() + Math.sin(a) * r, y = s.y() + R.nextDouble() * R.nextDouble() * (14 + s.level() * 9);
            BlockPos ground = BlockPos.containing(x, s.y() - 1, z);
            BlockState b = level.getBlockState(ground);
            if (b.isAir() || !b.getFluidState().isEmpty()) {
                if (!b.getFluidState().isEmpty()) spray(x, y, z, 0.8f);
                continue;
            }
            boolean leaf = R.nextInt(3) == 0;
            P p = add(leaf ? LEAF : CHUNK, x, y, z, leaf ? 0.22f : 0.14f + 0.22f * R.nextFloat(), 90 + R.nextInt(160));
            if (p == null) return;
            BlockState shown = leaf ? Blocks.OAK_LEAVES.defaultBlockState() : R.nextInt(5) == 0 ? Blocks.OAK_PLANKS.defaultBlockState() : b.is(Blocks.GRASS_BLOCK) ? Blocks.DIRT.defaultBlockState() : b;
            look(p, shown, ground);
            ClientSky.wind(x, y, z, W);
            p.vx = W[0] / 20 * 0.8f;
            p.vy = W[1] / 20 * 0.6f;
            p.vz = W[2] / 20 * 0.8f;
        }
        for (int i = 0; i < n / 2; i++) {
            double a = R.nextDouble() * Math.PI * 2, r = s.size() * (1 + 2.6 * R.nextDouble());
            dust(s.x() + Math.cos(a) * r, s.y() + 0.5 + R.nextDouble() * 4, s.z() + Math.sin(a) * r, s.tint(), 2 + 2.5f * R.nextFloat());
        }
    }

    private static void fire(Vec3 c, float amount) {
        int n = spots.length / 4;
        if (n == 0) return;
        for (int i = 0; i < Math.min(26, n) * amount; i++) {
            int k = R.nextInt(n) * 4;
            double x = spots[k] * 4 + R.nextDouble() * 4, y = spots[k + 1] + 1 + R.nextDouble() * 3, z = spots[k + 2] * 4 + R.nextDouble() * 4;
            double d = c.distanceToSqr(x, y, z);
            if (d > 110 * 110) continue;
            if (R.nextInt(3) != 0) {
                P p = add(EMBER, x, y, z, 0.035f + 0.05f * R.nextFloat(), 40 + R.nextInt(110));
                if (p != null) {
                    p.vy = 0.12f + R.nextFloat() * 0.25f;
                    p.vx = rnd(0.08f);
                    p.vz = rnd(0.08f);
                }
            } else {
                P p = add(PUFF, x, y + 1, z, 1.3f + R.nextFloat() * 1.6f, 70 + R.nextInt(60));
                if (p != null) {
                    p.rgb = R.nextBoolean() ? 0x2a2724 : 0x47423c;
                    p.alpha = 0.42f;
                    p.vy = 0.16f;
                }
            }
        }
        if (ClientSky.smoke > 0.1f) {
            for (int i = 0; i < 3 * amount; i++) {
                P p = add(ASH, c.x + rnd(16), c.y + 6 + rnd(6), c.z + rnd(16), 0.05f + 0.05f * R.nextFloat(), 200);
                if (p != null) p.rgb = R.nextInt(4) == 0 ? 0x2f2d2b : 0x9a958f;
            }
        }
    }

    private static void spray(double x, double y, double z, float up) {
        P p = add(PUFF, x, y, z, 0.8f + R.nextFloat() * 1.2f, 26 + R.nextInt(22));
        if (p != null) {
            p.rgb = 0xeef4f7;
            p.alpha = 0.30f;
            p.vy = 0.12f * up;
        }
    }

    /** Pył wodny i krople nad łamiącym się czołem fali. */
    private static void water(Vec3 c, float amount) {
        ClientFlood f = ClientFlood.current();
        if (f == null) return;
        int tries = (int) (420 * amount), made = 0;
        for (int i = 0; i < tries && made < 22 * amount; i++) {
            int x = (int) Math.floor(c.x + rnd(74)), z = (int) Math.floor(c.z + rnd(74));
            float s = f.surface(x, z);
            if (Float.isNaN(s)) continue;
            float foam = f.foamAt(x - f.ox + (z - f.oz) * f.w);
            if (foam < 0.5f || R.nextFloat() > foam * 0.6f) continue;
            made++;
            float vx = f.flowX(x, z) / 20, vz = f.flowZ(x, z) / 20;
            if (R.nextInt(3) == 0) {
                spray(x + 0.5, s + 0.4, z + 0.5, 1.2f);
                continue;
            }
            P p = add(SPRAY, x + R.nextDouble(), s + 0.1, z + R.nextDouble(), 0.05f + 0.06f * R.nextFloat(), 40);
            if (p == null) return;
            p.vx = vx * 1.15f + rnd(0.09f);
            p.vz = vz * 1.15f + rnd(0.09f);
            p.vy = 0.14f + R.nextFloat() * 0.30f * foam;
            p.rgb = 0xe6eef2;
            p.alpha = 0.8f;
        }
    }

    // ------------------------------------------------------------------ rysowanie

    static void render(RenderLevelStageEvent e) {
        if (live.isEmpty()) return;
        Vec3 cam = e.getCamera().getPosition();
        float partial = e.getPartialTick().getGameTimeDeltaPartialTick(false);
        Matrix4fStack stack = RenderSystem.getModelViewStack();
        stack.pushMatrix();
        stack.set(new Matrix4f(e.getModelViewMatrix()));
        RenderSystem.applyModelViewMatrix();
        RenderSystem.disableCull();
        RenderSystem.enableDepthTest();

        // Kawałki bloków i liście.
        RenderSystem.disableBlend();
        RenderSystem.depthMask(true);
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        RenderSystem.setShaderTexture(0, TextureAtlas.LOCATION_BLOCKS);
        BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        Quaternionf q = new Quaternionf();
        Vector3f v = new Vector3f();
        for (P p : live) {
            if (p.sprite == null) continue;
            float x = (float) (Mth.lerp(partial, p.ox, p.x) - cam.x), y = (float) (Mth.lerp(partial, p.oy, p.y) - cam.y), z = (float) (Mth.lerp(partial, p.oz, p.z) - cam.z);
            q.rotationAxis(p.rot + (p.rest ? 0 : p.spin * partial), p.ax, p.ay, p.az);
            float shrink = Math.min(1, (p.life - p.age) / 12f) * p.size;
            if (p.type == LEAF) leaf(b, p, q, v, x, y, z, shrink);
            else cube(b, p, q, v, x, y, z, shrink);
        }
        draw(b);

        // Pył, dym, pył wodny.
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.depthMask(false);
        RenderSystem.setShaderTexture(0, PUFF_TEXTURE);
        Quaternionf view = e.getCamera().rotation();
        Vector3f right = new Vector3f(1, 0, 0).rotate(view), up = new Vector3f(0, 1, 0).rotate(view);
        b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        for (P p : live) {
            if (p.type != PUFF && p.type != ASH && p.type != SPRAY) continue;
            float a = p.alpha * (p.type == PUFF ? Mth.sin(Mth.PI * Math.min(1, (p.age + partial) / p.life)) : Math.min(1, (p.life - p.age) / 10f));
            billboard(b, p, right, up, cam, partial, a, p.light);
        }
        draw(b);

        RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
        b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
        for (P p : live) {
            if (p.type != EMBER) continue;
            float k = 1 - p.age / (float) p.life;
            p.rgb = 0xff000000 | 255 << 16 | (int) (70 + 130 * k) << 8 | (int) (20 + 50 * k * k);
            billboard(b, p, right, up, cam, partial, Math.min(1, k * 2.2f), 1);
        }
        draw(b);
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
        RenderSystem.depthMask(true);
        RenderSystem.enableCull();
        stack.popMatrix();
        RenderSystem.applyModelViewMatrix();
    }

    private static void draw(BufferBuilder b) {
        MeshData m = b.build();
        if (m != null) BufferUploader.drawWithShader(m);
    }

    private static void billboard(BufferBuilder b, P p, Vector3f right, Vector3f up, Vec3 cam, float partial, float alpha, float light) {
        float x = (float) (Mth.lerp(partial, p.ox, p.x) - cam.x), y = (float) (Mth.lerp(partial, p.oy, p.y) - cam.y), z = (float) (Mth.lerp(partial, p.oz, p.z) - cam.z);
        float d = Mth.sqrt(x * x + y * y + z * z);
        // Tuż przed okiem cząsteczka zniknęłaby jak zasłona, więc blednie wcześniej.
        alpha *= Mth.clamp((d - 0.8f) / 2.2f, 0, 1);
        if (alpha < 0.01f) return;
        float c = Mth.cos(p.rot) * p.size, s = Mth.sin(p.rot) * p.size;
        float ax = right.x * c + up.x * s, ay = right.y * c + up.y * s, az = right.z * c + up.z * s;
        float bx = -right.x * s + up.x * c, by = -right.y * s + up.y * c, bz = -right.z * s + up.z * c;
        float r = (p.rgb >> 16 & 255) / 255f * light, g = (p.rgb >> 8 & 255) / 255f * light, bl = (p.rgb & 255) / 255f * light;
        b.addVertex(x - ax - bx, y - ay - by, z - az - bz).setUv(0, 1).setColor(r, g, bl, alpha);
        b.addVertex(x + ax - bx, y + ay - by, z + az - bz).setUv(1, 1).setColor(r, g, bl, alpha);
        b.addVertex(x + ax + bx, y + ay + by, z + az + bz).setUv(1, 0).setColor(r, g, bl, alpha);
        b.addVertex(x - ax + bx, y - ay + by, z - az + bz).setUv(0, 0).setColor(r, g, bl, alpha);
    }

    private static void leaf(BufferBuilder b, P p, Quaternionf q, Vector3f v, float x, float y, float z, float s) {
        float r = (p.rgb >> 16 & 255) / 255f * p.light, g = (p.rgb >> 8 & 255) / 255f * p.light, bl = (p.rgb & 255) / 255f * p.light;
        for (int i = 0; i < 4; i++) {
            float u = i == 1 || i == 2 ? 1 : 0, w = i >= 2 ? 1 : 0;
            v.set((u - 0.5f) * s * 1.6f, 0, (w - 0.5f) * s * 1.6f).rotate(q);
            b.addVertex(x + v.x, y + v.y, z + v.z).setUv(p.sprite.getU(0.25f + u * 0.5f), p.sprite.getV(0.25f + w * 0.5f)).setColor(r, g, bl, 1);
        }
    }

    private static final float[][] FACES = {
            {0, 1, 0, 1, 0, 0, 0, 0, 1}, {0, -1, 0, 1, 0, 0, 0, 0, -1}, {1, 0, 0, 0, 0, -1, 0, 1, 0}, {-1, 0, 0, 0, 0, 1, 0, 1, 0}, {0, 0, 1, 1, 0, 0, 0, 1, 0}, {0, 0, -1, -1, 0, 0, 0, 1, 0}
    };

    private static void cube(BufferBuilder b, P p, Quaternionf q, Vector3f v, float x, float y, float z, float s) {
        float h = s * 0.5f, hx = h * p.stretch, t = Math.min(0.5f, s);
        for (float[] f : FACES) {
            v.set(f[0], f[1], f[2]).rotate(q);
            float shade = p.light * (0.68f + 0.32f * v.y * 0.5f + 0.16f * Math.abs(v.x));
            float r = (p.rgb >> 16 & 255) / 255f * shade, g = (p.rgb >> 8 & 255) / 255f * shade, bl = (p.rgb & 255) / 255f * shade;
            for (int i = 0; i < 4; i++) {
                float a = i == 1 || i == 2 ? 1 : -1, c = i >= 2 ? 1 : -1;
                v.set((f[0] + f[3] * a + f[6] * c) * hx, (f[1] + f[4] * a + f[7] * c) * h, (f[2] + f[5] * a + f[8] * c) * h).rotate(q);
                b.addVertex(x + v.x, y + v.y, z + v.z).setUv(p.sprite.getU(0.5f + a * t * 0.5f), p.sprite.getV(0.5f - c * t * 0.5f)).setColor(r, g, bl, 1);
            }
        }
    }
}
