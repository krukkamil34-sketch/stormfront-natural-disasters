package pl.kataklizm.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import org.joml.Matrix4f;
import pl.kataklizm.content.PowerPoleBlock;
import pl.kataklizm.content.PowerPoleEntity;

/** Trzy zwisające przewody między słupami; kołyszą się na wietrze. */
class PoleRenderer implements BlockEntityRenderer<PowerPoleEntity> {
    PoleRenderer(BlockEntityRendererProvider.Context c) {}

    @Override
    public void render(PowerPoleEntity e, float partial, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        BlockPos p = e.getBlockPos();
        boolean x = PowerPoleBlock.bar(e.getBlockState()) == Direction.Axis.X;
        float wind = Mth.sqrt(ClientSky.wind[0] * ClientSky.wind[0] + ClientSky.wind[2] * ClientSky.wind[2]);
        float sway = Math.min(0.8f, wind * 0.018f) * (0.7f + 0.5f * Mth.sin((ClientSky.ticks + partial) * 0.16f + p.getX() * 0.3f));
        float sx = wind < 0.5f ? 0 : ClientSky.wind[0] / wind * sway, sz = wind < 0.5f ? 0 : ClientSky.wind[2] / wind * sway;
        VertexConsumer b = buffers.getBuffer(RenderType.leash());
        Matrix4f m = pose.last().pose();
        for (BlockPos q : e.wires()) {
            // Każdą parę słupów rysuje tylko jeden z nich.
            if (p.asLong() > q.asLong()) continue;
            float dx = q.getX() - p.getX(), dy = q.getY() - p.getY(), dz = q.getZ() - p.getZ();
            float n = Mth.sqrt(dx * dx + dz * dz), sag = Math.min(3.2f, n * 0.055f);
            float nx = n < 0.1f ? 0.02f : -dz / n * 0.022f, nz = n < 0.1f ? 0.02f : dx / n * 0.022f;
            for (int w = -1; w <= 1; w++) {
                float ox = 0.5f + (x ? w * 0.85f : 0), oz = 0.5f + (x ? 0 : w * 0.85f);
                int steps = 14;
                for (int i = 0; i <= steps; i++) {
                    float t = i / (float) steps, k = 4 * t * (1 - t);
                    float px = ox + dx * t + sx * k, py = 0.86f + dy * t - sag * k, pz = oz + dz * t + sz * k;
                    b.addVertex(m, px - nx, py, pz - nz).setColor(18, 18, 20, 255).setLight(light);
                    b.addVertex(m, px + nx, py + 0.035f, pz + nz).setColor(30, 30, 33, 255).setLight(light);
                }
                // Przerwa w taśmie trójkątów, żeby przewody się nie łączyły.
                float ex = ox + dx, ez = oz + dz;
                b.addVertex(m, ex, 0.86f + dy, ez).setColor(0, 0, 0, 0).setLight(light);
                b.addVertex(m, ex, 0.86f + dy, ez).setColor(0, 0, 0, 0).setLight(light);
                float bx = 0.5f + (x ? (w + 1) * 0.85f : 0), bz = 0.5f + (x ? 0 : (w + 1) * 0.85f);
                b.addVertex(m, bx, 0.86f, bz).setColor(0, 0, 0, 0).setLight(light);
                b.addVertex(m, bx, 0.86f, bz).setColor(0, 0, 0, 0).setLight(light);
            }
        }
    }

    @Override
    public boolean shouldRenderOffScreen(PowerPoleEntity e) { return true; }

    @Override
    public int getViewDistance() { return 160; }

    @Override
    public AABB getRenderBoundingBox(PowerPoleEntity e) { return new AABB(e.getBlockPos()).inflate(40, 12, 40); }
}
