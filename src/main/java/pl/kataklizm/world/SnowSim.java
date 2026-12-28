package pl.kataklizm.world;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import pl.kataklizm.Config;
import pl.kataklizm.sim.Kind;
import pl.kataklizm.sim.Storm;

/** Śnieg: narastanie warstwami, zaspy za przeszkodami, zamarzanie wody i odwilż. */
public final class SnowSim {
    private static final int QUIET = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
    private static final BlockState LAYER = Blocks.SNOW.defaultBlockState();
    private final WorldWeather world;
    private final ServerLevel level;
    /** Chunki, w których śnieg położył mod: tylko tam działa odwilż. */
    private final LongOpenHashSet touched = new LongOpenHashSet();

    SnowSim(WorldWeather world) {
        this.world = world;
        this.level = world.level;
    }

    void tick() {
        if (!Config.SNOW.get()) return;
        for (Vec3 f : world.focus()) {
            float cold = world.temperature(f.x, f.y, f.z);
            int blizzard = 0;
            float power = 0;
            for (Storm s : world.storms()) {
                if (s.kind() == Kind.BLIZZARD && s.distance(f.x, f.z) < s.size()) {
                    blizzard = s.level();
                    power = s.power();
                }
            }
            float rain = world.rain(f.x, f.z);
            if (cold < 1.5f && rain > 0.1f) {
                int n = blizzard > 0 ? (int) ((14 + blizzard * 13) * power) : (int) (5 * rain) + 1;
                float[] w = world.windAt(f.x, f.y + 2, f.z);
                float speed = (float) Math.hypot(w[0], w[2]);
                for (int i = 0; i < n; i++) {
                    fall(near(f.x), near(f.z), speed > 1 ? w[0] / speed : 1, speed > 1 ? w[2] / speed : 0, speed, blizzard);
                }
            } else if (cold > 2) {
                int n = 2 + (int) Math.min(14, cold * 0.9f);
                for (int i = 0; i < n; i++) thaw(near(f.x), near(f.z));
            }
        }
    }

    private int near(double v) { return (int) Math.floor(v + (world.random.nextDouble() - 0.5) * 116); }

    private void fall(int x, int z, float ux, float uz, float speed, int blizzard) {
        LevelChunk c = Terrain.chunk(level, x, z);
        if (c == null) return;
        BlockPos p = new BlockPos(x, c.getHeight(Heightmap.Types.MOTION_BLOCKING, x & 15, z & 15) + 1, z);
        if (world.temperature(x, p.getY(), z) > 0.8f) return;
        BlockState below = c.getBlockState(p.below());
        if (below.is(Blocks.WATER) && below.getFluidState().isSource()) {
            if (world.temperature(x, p.getY(), z) < -4 && world.random.nextInt(blizzard > 0 ? 2 : 8) == 0 && world.flood == null) {
                level.setBlock(p.below(), Blocks.ICE.defaultBlockState(), QUIET);
                touched.add(ChunkPos.asLong(x >> 4, z >> 4));
            }
            return;
        }
        BlockState s = c.getBlockState(p);
        if (!s.isAir() && !s.is(Blocks.SNOW)) {
            if (!Materials.isLoose(s) || s.is(BlockTags.CROPS)) return;
            if (blizzard < 2) return;
            level.setBlock(p, Blocks.AIR.defaultBlockState(), QUIET);
            s = Blocks.AIR.defaultBlockState();
        }
        // Osłona po stronie nawietrznej: im wyższa przeszkoda, tym głębsza zaspa w jej cieniu.
        int shelter = 0, open = 0;
        for (int k = 1; k <= 4; k++) {
            int h = Terrain.above(level, x - Math.round(ux * k), z - Math.round(uz * k));
            if (h == Terrain.NONE) continue;
            int d = h - p.getY();
            if (d > 0) shelter = Math.max(shelter, Math.min(6, d) * (5 - k) / 3);
            else if (d < -1) open++;
        }
        int max;
        if (blizzard == 0) max = 4;
        else if (speed > 9 && shelter > 0) max = Math.min(8 * 3, 4 + shelter * (3 + blizzard));
        else max = Math.max(1, 2 + blizzard - open * 2);
        int have = s.is(Blocks.SNOW) ? s.getValue(SnowLayerBlock.LAYERS) : 0;
        int packed = 0;
        for (int k = 1; k <= 3 && c.getBlockState(p.below(k)).is(Blocks.SNOW_BLOCK); k++) packed += 8;
        if (have + packed >= max) return;
        if (have == 0) {
            if (!LAYER.canSurvive(level, p)) return;
            level.setBlock(p, LAYER, QUIET);
        } else if (have < 7) level.setBlock(p, s.setValue(SnowLayerBlock.LAYERS, have + 1), QUIET);
        else level.setBlock(p, Blocks.SNOW_BLOCK.defaultBlockState(), QUIET);
        touched.add(ChunkPos.asLong(x >> 4, z >> 4));
    }

    private void thaw(int x, int z) {
        if (!touched.contains(ChunkPos.asLong(x >> 4, z >> 4))) return;
        LevelChunk c = Terrain.chunk(level, x, z);
        if (c == null) return;
        BlockPos p = new BlockPos(x, c.getHeight(Heightmap.Types.WORLD_SURFACE, x & 15, z & 15), z);
        BlockState s = c.getBlockState(p);
        if (s.is(Blocks.SNOW)) {
            int n = s.getValue(SnowLayerBlock.LAYERS);
            level.setBlock(p, n > 1 ? s.setValue(SnowLayerBlock.LAYERS, n - 1) : Blocks.AIR.defaultBlockState(), QUIET);
        } else if (s.is(Blocks.SNOW_BLOCK)) level.setBlock(p, LAYER.setValue(SnowLayerBlock.LAYERS, 7), QUIET);
        else if (s.is(Blocks.ICE)) level.setBlock(p, Blocks.WATER.defaultBlockState(), QUIET);
    }

    void save(CompoundTag tag) { tag.putLongArray("snowChunks", touched.toLongArray()); }

    void load(CompoundTag tag) { for (long l : tag.getLongArray("snowChunks")) touched.add(l); }
}
