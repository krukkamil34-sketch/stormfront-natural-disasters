package pl.kataklizm.client;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.Vec3;
import pl.kataklizm.Kataklizm;
import pl.kataklizm.sim.Climate;
import pl.kataklizm.sim.Kind;
import pl.kataklizm.sim.Noise;
import pl.kataklizm.sim.Storm;

/** Obraz radaru pogodowego: echo opadów z tego samego modelu, z którego pada deszcz, więc widać hak tornada i oko huraganu. */
final class Radar {
    private static final int SIZE = 128;
    private static final ResourceLocation ID = Kataklizm.id("radar");
    private static DynamicTexture texture;
    private static int row;
    /** Połowa boku mapy w blokach. */
    static int range = 320;

    private Radar() {}

    /** Odświeża obraz wiersz po wierszu, jak obracająca się antena. */
    static void update(Minecraft mc, int rows) {
        if (texture == null) {
            texture = new DynamicTexture(SIZE, SIZE, true);
            mc.getTextureManager().register(ID, texture);
        }
        NativeImage img = texture.getPixels();
        if (img == null || mc.level == null || mc.player == null) return;
        Vec3 c = mc.player.position();
        for (int k = 0; k < rows; k++) {
            row = (row + 1) % SIZE;
            for (int x = 0; x < SIZE; x++) {
                double wx = c.x + (x + 0.5 - SIZE / 2.0) / SIZE * 2 * range, wz = c.z + (row + 0.5 - SIZE / 2.0) / SIZE * 2 * range;
                int rgb = ground(mc, wx, wz);
                float n = Noise.fbm(wx * 0.03, wz * 0.03, 5) - 0.5f;
                float r = ClientSky.rainAt(wx, wz);
                for (Storm s : ClientSky.storms()) if (s.kind() == Kind.WILDFIRE) r = Math.max(r, 0.3f * s.power() * (float) Math.exp(-Math.pow(s.distance(wx, wz) / (s.size() + 20), 2)));
                int echo = r < 0.04f ? 0 : Climate.radar(Mth.clamp(r * 0.88f + n * 0.30f * Math.min(1, r * 3), 0, 1));
                if (echo != 0) rgb = echo & 0xffffff;
                img.setPixelRGBA(x, row, 0xff000000 | (rgb & 255) << 16 | rgb & 0xff00 | rgb >> 16 & 255);
            }
        }
        texture.upload();
    }

    private static int ground(Minecraft mc, double x, double z) {
        int bx = Mth.floor(x), bz = Mth.floor(z);
        if (!mc.level.getChunkSource().hasChunk(bx >> 4, bz >> 4)) return 0x12181d;
        int y = mc.level.getHeight(Heightmap.Types.WORLD_SURFACE, bx, bz) - 1;
        var pos = new net.minecraft.core.BlockPos(bx, y, bz);
        MapColor m = mc.level.getBlockState(pos).getMapColor(mc.level, pos);
        // Przygaszona mapa terenu pod echem.
        int r = (m.col >> 16 & 255) * 34 / 100 + 10, g = (m.col >> 8 & 255) * 34 / 100 + 13, b = (m.col & 255) * 34 / 100 + 16;
        return r << 16 | g << 8 | b;
    }

    static void draw(GuiGraphics g, int x, int y, int size, float partial) {
        Minecraft mc = Minecraft.getInstance();
        if (texture == null) update(mc, SIZE);
        g.blit(ID, x, y, size, size, 0, 0, SIZE, SIZE, SIZE, SIZE);
        int cx = x + size / 2, cy = y + size / 2;
        for (int i = 1; i <= 3; i++) ring(g, cx, cy, size / 2f * i / 3, 0x50CFE3EE);
        g.fill(cx, y, cx + 1, y + size, 0x30CFE3EE);
        g.fill(x, cy, x + size, cy + 1, 0x30CFE3EE);
        // Wskazówka anteny.
        double a = (ClientSky.ticks + partial) * 0.05;
        for (int i = 2; i < size / 2; i += 1) {
            int px = cx + (int) (Math.cos(a) * i), py = cy + (int) (Math.sin(a) * i);
            g.fill(px, py, px + 1, py + 1, 0x906BF0B0);
        }
        Vec3 p = mc.player.position();
        for (Storm s : ClientSky.storms()) {
            int sx = cx + (int) ((s.x() - p.x) / range * size / 2), sy = cy + (int) ((s.z() - p.z) / range * size / 2);
            if (sx < x + 7 || sy < y + 7 || sx > x + size - 7 || sy > y + size - 7) continue;
            Hud.icon(g, s.kind(), sx - 7, sy - 7, 14);
            // Przewidywana droga na najbliższą minutę.
            for (int i = 1; i <= 6; i++) {
                int tx = sx + (int) (s.vx() * i * 200 / range * size / 2), ty = sy + (int) (s.vz() * i * 200 / range * size / 2);
                if (tx > x && ty > y && tx < x + size - 1 && ty < y + size - 1) g.fill(tx, ty, tx + 2, ty + 2, 0xC0FFFFFF);
            }
        }
        g.fill(cx - 1, cy - 1, cx + 2, cy + 2, 0xFFFFFFFF);
        double yaw = Math.toRadians(mc.player.getYRot() + 90);
        for (int i = 2; i < 7; i++) g.fill(cx + (int) (Math.cos(yaw) * i), cy + (int) (Math.sin(yaw) * i), cx + (int) (Math.cos(yaw) * i) + 1, cy + (int) (Math.sin(yaw) * i) + 1, 0xFFFFFFFF);
        g.drawCenteredString(mc.font, "N", cx, y + 2, 0xFFCFE3EE);
    }

    private static void ring(GuiGraphics g, int cx, int cy, float r, int color) {
        int n = Math.max(24, (int) (r * 5));
        for (int i = 0; i < n; i++) {
            double a = i * Math.PI * 2 / n;
            int x = cx + (int) Math.round(Math.cos(a) * r), y = cy + (int) Math.round(Math.sin(a) * r);
            g.fill(x, y, x + 1, y + 1, color);
        }
    }
}
