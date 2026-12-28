package pl.kataklizm.world;

import com.mojang.logging.LogUtils;
import it.unimi.dsi.fastutil.ints.IntArrayFIFOQueue;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import org.slf4j.Logger;
import pl.kataklizm.Config;
import pl.kataklizm.net.Net;
import pl.kataklizm.sim.ShallowWater;

import java.util.Arrays;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.Future;

/**
 * Powódź w świecie gry. Woda liczy się w osobnym wątku na siatce 1 blok = 1 komórka, a tu styka się ze światem:
 * czyta teren, wyrywa bloki, niesie istoty, odsłania i oddaje dno morza. Nie stawia bloków wody,
 * więc po powodzi nic nie zostaje do sprzątania.
 */
public final class FloodSim implements WaterOverlay.Field {
    private static final Logger LOG = LogUtils.getLogger();
    private static final int THREADS = Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors() - 2));
    private static final ForkJoinPool POOL = new ForkJoinPool(THREADS);
    private static final int EDGE = 14;
    private static final byte KNOWN = 1, ROOF = 2, SEA = 4;
    private static int nextId = 1;

    private enum Mode { WAVE, SURGE, RIVER }

    private final int id, w, h, ox, oz;
    /** Wysokość spokojnego lustra morza; wszystkie wysokości w symulacji są względem niej. */
    private final float ref;
    private final WorldWeather world;
    private final ServerLevel level;
    private final ShallowWater sim;
    /** Lustro wody sprzed powodzi (NaN = ląd) i Y najwyższego bloku tej wody. */
    private final float[] still;
    private final short[] stillTop;
    private final byte[] flags, gone;
    /** Stan opublikowany dla zapytań z gry: wysokość lustra w świecie (NaN = sucho) i prędkość. */
    private final float[] surface, flowX, flowZ;
    private final IntArrayFIFOQueue dirty = new IntArrayFIFOQueue();

    private final Mode mode;
    private final float dirX, dirZ, height, delay, seconds;
    private float time;
    private int scan, age, calm;
    private boolean ready, receding, closed, failed;
    private Future<?> job;

    private FloodSim(WorldWeather world, Vec3 center, Mode mode, float dirX, float dirZ, float height, float delay, float seconds) {
        this.world = world;
        this.level = world.level;
        this.mode = mode;
        this.dirX = dirX;
        this.dirZ = dirZ;
        this.height = height;
        this.delay = delay;
        this.seconds = seconds;
        id = nextId++;
        w = h = Config.FLOOD_SIZE.get() / 32 * 32;
        ox = ((int) Math.floor(center.x) - w / 2) >> 4 << 4;
        oz = ((int) Math.floor(center.z) - h / 2) >> 4 << 4;
        ref = level.getSeaLevel() - 1 + 8 / 9f;
        int n = w * h;
        sim = new ShallowWater(w, h, POOL, Math.min(THREADS, Config.FLOOD_THREADS.get()));
        still = new float[n];
        stillTop = new short[n];
        flags = new byte[n];
        gone = new byte[n];
        surface = new float[n];
        flowX = new float[n];
        flowZ = new float[n];
        Arrays.fill(still, Float.NaN);
        Arrays.fill(surface, Float.NaN);
        Arrays.fill(sim.bed, 400);
        WaterOverlay.add(level, this);
    }

    static FloodSim tsunami(WorldWeather world, Vec3 center, float dx, float dz, float height, float delay) {
        return new FloodSim(world, center, Mode.WAVE, dx, dz, height, delay, 150);
    }

    static FloodSim surge(WorldWeather world, Vec3 focus, int level, float seconds) {
        return new FloodSim(world, focus, Mode.SURGE, 1, 0, 0.6f + level * 0.85f, 0, Math.min(420, seconds));
    }

    static FloodSim river(WorldWeather world, Vec3 focus, int level, float seconds) {
        return new FloodSim(world, focus, Mode.RIVER, 1, 0, 0.8f + level * 0.95f, 0, seconds);
    }

    // ------------------------------------------------------------------ zapytania

    @Override
    public float surface(int x, int z) {
        x -= ox;
        z -= oz;
        return x < 0 || z < 0 || x >= w || z >= h ? Float.NaN : surface[x + z * w];
    }

    /** Prędkość wody (m/s) do out[0] i out[2]. */
    public void flow(double px, double pz, float[] out) {
        int x = (int) Math.floor(px) - ox, z = (int) Math.floor(pz) - oz;
        out[0] = out[1] = out[2] = 0;
        if (x < 0 || z < 0 || x >= w || z >= h) return;
        out[0] = flowX[x + z * w];
        out[2] = flowZ[x + z * w];
    }

    public boolean finished() { return closed; }

    /** Blok w tej kolumnie się zmienił: trzeba na nowo zmierzyć podłoże. */
    public void touched(BlockPos p) {
        int x = p.getX() - ox, z = p.getZ() - oz;
        if (x >= 0 && z >= 0 && x < w && z < h && dirty.size() < 20000) dirty.enqueue(x + z * w);
    }

    /** Kończy powódź: woda przestaje dopływać i szybko spływa. */
    public void recede() { receding = true; }

    // ------------------------------------------------------------------ przebieg

    void tick() {
        if (job != null) {
            try {
                job.get();
            } catch (Exception e) {
                LOG.error("[Kataklizm] Symulacja wody przerwana", e);
                failed = true;
            }
            job = null;
        }
        if (failed) {
            close();
            return;
        }
        if (!ready) {
            for (int i = 0; i < 5200 && scan < w * h; i++) measure(scan++, true);
            if (scan < w * h) return;
            ready = true;
        }
        age++;
        time = age * 0.05f - delay;
        // Kolumny z wczytanych później chunków i zmienione bloki.
        for (int i = 0; i < 160 && !dirty.isEmpty(); i++) measure(dirty.dequeueInt(), false);
        for (int i = 0; i < 24; i++) {
            int k = world.random.nextInt(w * h);
            measure(k, (flags[k] & KNOWN) == 0);
        }

        force();
        publish();
        bare();
        if (time > -2) {
            wash();
            carry();
        }
        send();
        finishIfCalm();
        if (!closed) job = POOL.submit(this::advance);
    }

    private void advance() {
        // Deszcz dolewa wody, grunt powoli ją wchłania.
        float rain = mode == Mode.WAVE || receding ? 0 : 0.0016f * (mode == Mode.RIVER ? 1 + height * 0.5f : 1.6f);
        float soak = receding ? 0.035f : 0.0009f;
        for (int i = 0; i < w * h; i++) {
            if ((flags[i] & SEA) != 0) continue;
            float d = sim.depth[i];
            if (rain > 0 && (flags[i] & (KNOWN | ROOF)) == KNOWN) d += rain * 0.05f;
            if (d > 0) sim.depth[i] = Math.max(0, d - soak * 0.05f * (receding ? 1 + d : 1));
        }
        sim.advance(0.05f);
    }

    /** Mierzy podłoże kolumny; first: także spokojne lustro wody i jej początkową głębokość. */
    private void measure(int i, boolean first) {
        int x = ox + i % w, z = oz + i / w;
        LevelChunk c = Terrain.chunk(level, x, z);
        if (c == null) return;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        float floor = Terrain.floor(c, x, z, p) - ref;
        if (first) {
            int top = c.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, x & 15, z & 15);
            int y = top;
            FluidState f = c.getBlockState(p.set(x, y, z)).getFluidState();
            // Woda pod mostem albo pod liśćmi.
            for (int k = 0; k < 24 && f.isEmpty(); k++) f = c.getBlockState(p.set(x, --y, z)).getFluidState();
            boolean water = !f.isEmpty() && f.is(net.minecraft.tags.FluidTags.WATER) && y + 1 > floor + ref;
            flags[i] = KNOWN;
            if (water) {
                still[i] = y + 8 / 9f - ref;
                stillTop[i] = (short) y;
                flags[i] |= SEA;
            }
            // Roof: podłoga leży niżej niż najwyższy blok, więc deszcz do środka nie pada.
            if (!water && top + 1 - ref > floor + 1.5f) flags[i] |= ROOF;
            // Głębiny liczą się jak płycizna 16 bloków: fala i tak biegnie po wierzchu.
            sim.bed[i] = water ? Math.max(floor, still[i] - 16) : floor;
            sim.depth[i] = water ? Math.max(0, still[i] - sim.bed[i]) : 0;
            sim.rough[i] = water ? 0.022f : 0.036f;
        } else if ((flags[i] & KNOWN) != 0) {
            float bed = (flags[i] & SEA) != 0 ? Math.max(floor, still[i] - 16) : floor;
            if (Math.abs(bed - sim.bed[i]) > 0.05f) sim.setBed(i, bed);
        }
    }

    // ------------------------------------------------------------------ dopływ wody

    private static float bump(float t, float rise, float hold, float fall) {
        if (t < 0) return 0;
        if (t < rise) {
            float k = t / rise;
            return k * k * (3 - 2 * k);
        }
        t -= rise;
        if (t < hold) return 1;
        t -= hold;
        if (t >= fall) return 0;
        float k = 1 - t / fall;
        return k * k * (3 - 2 * k);
    }

    /** Wychylenie morza na skraju obszaru: cofnięcie, potem trzy fale; druga jest najwyższa. */
    static float tsunamiWave(float t, float height) {
        return height * (-0.50f * bump(t - 1, 8, 9, 3) + 0.82f * bump(t - 21, 2.8f, 9, 15) - 0.28f * bump(t - 50, 5, 3, 3)
                + 1.0f * bump(t - 61, 2.8f, 11, 17) + 0.55f * bump(t - 104, 4, 6, 14));
    }

    private float level(float t) {
        if (receding && mode != Mode.WAVE) return 0;
        return switch (mode) {
            case WAVE -> tsunamiWave(t, height);
            case SURGE -> height * bump(t, 75, Math.max(20, seconds - 170), 90) + 0.30f * (float) Math.sin(t * 1.35f) * bump(t, 40, seconds, 40);
            case RIVER -> height * bump(t, 90, Math.max(20, seconds - 190), 90);
        };
    }

    private void force() {
        if (time < 0) return;
        if (mode == Mode.RIVER) {
            // Wezbranie przychodzi korytem: poziom wszystkich zbiorników rośnie razem.
            float rise = level(time);
            for (int i = 0; i < w * h; i++) {
                if ((flags[i] & SEA) == 0) continue;
                float want = still[i] + rise - sim.bed[i];
                sim.depth[i] += (want - sim.depth[i]) * 0.02f;
            }
            return;
        }
        double start = -(Math.abs(dirX) * w + Math.abs(dirZ) * h) / 2;
        for (int z = 0; z < h; z++) {
            for (int x = 0; x < w; x++) {
                int edge = Math.min(Math.min(x, w - 1 - x), Math.min(z, h - 1 - z));
                if (edge >= EDGE) {
                    x = w - EDGE - 1;
                    continue;
                }
                int i = x + z * w;
                if ((flags[i] & SEA) == 0 || still[i] - sim.bed[i] < 0.8f || Math.abs(still[i]) > 2) continue;
                float lag = mode == Mode.WAVE ? (float) (((x - w / 2.0) * dirX + (z - h / 2.0) * dirZ - start) / 12.5) : 0;
                float rise = level(time - lag), deep = Math.max(3, still[i] - sim.bed[i]);
                float speed = mode == Mode.WAVE ? rise * (float) Math.sqrt(ShallowWater.G / deep) * 0.9f : 0;
                float k = 0.32f * (1 - edge / (float) EDGE);
                sim.relax(x, z, still[i] + rise, dirX * speed, dirZ * speed, k);
            }
        }
    }

    private void publish() {
        for (int z = 0, i = 0; z < h; z++) {
            for (int x = 0; x < w; x++, i++) {
                float d = sim.depth[i];
                boolean sea = (flags[i] & SEA) != 0;
                if ((flags[i] & KNOWN) == 0 || d < 0.07f) {
                    surface[i] = Float.NaN;
                    flowX[i] = flowZ[i] = 0;
                    continue;
                }
                surface[i] = ref + sim.bed[i] + d;
                flowX[i] = sim.velX(x, z);
                flowZ[i] = sim.velZ(x, z);
                if (!sea) sim.mud[i] = Math.min(1, sim.mud[i] + 0.012f * Math.min(3, Math.abs(flowX[i]) + Math.abs(flowZ[i])));
            }
        }
    }

    // ------------------------------------------------------------------ morze cofa się i wraca

    private void bare() {
        int budget = 900;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int z = age % 4; z < h && budget > 0; z += 4) {
            for (int x = 0; x < w && budget > 0; x++) {
                int i = x + z * w;
                if ((flags[i] & SEA) == 0) continue;
                int edge = Math.min(Math.min(x, w - 1 - x), Math.min(z, h - 1 - z));
                float low = still[i] - sim.bed[i] - sim.depth[i];
                // Przy skraju obszaru odsłonięte dno łagodnie dochodzi do nietkniętego morza.
                int want = receding || closed || low < 0.55f ? 0 : (int) Math.min(12, (low + 0.45f) * Math.min(1, edge / 26f));
                if (want > gone[i]) {
                    p.set(ox + x, stillTop[i] - gone[i], oz + z);
                    world.drained.remove(p);
                    gone[i]++;
                    budget--;
                } else if (want < gone[i]) {
                    gone[i]--;
                    p.set(ox + x, stillTop[i] - gone[i], oz + z);
                    world.drained.restore(p);
                    budget--;
                }
            }
        }
    }

    // ------------------------------------------------------------------ niszczenie i znoszenie

    private void wash() {
        if (!Config.BLOCK_DAMAGE.get()) return;
        RandomSource random = world.random;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int n = 0; n < 420 && world.damage.budget > 0; n++) {
            int i = random.nextInt(w * h);
            if (Float.isNaN(surface[i]) || sim.depth[i] < 0.25f) continue;
            int x = ox + i % w, z = oz + i / w;
            float speed = (float) Math.hypot(flowX[i], flowZ[i]), depth = sim.depth[i];
            float force = 0.5f * speed * speed + 3.4f * Math.min(depth, 12);
            int floor = (int) Math.floor(ref + sim.bed[i] + 0.01f), top = (int) Math.floor(surface[i]);
            if (Terrain.chunk(level, x, z) == null) continue;
            if ((flags[i] & SEA) == 0) {
                p.set(x, floor + random.nextInt(Math.max(1, Math.min(3, top - floor + 1))), z);
                BlockState s = level.getBlockState(p);
                if (!s.isAir() && !Materials.stopsWater(s) && s.getFluidState().isEmpty() && force > Materials.water(s) && (speed > 0.6f || depth > 0.8f)) {
                    world.damage.tear(p.immutable(), s, Net.Torn.WATER);
                    continue;
                }
                // Rwący nurt zdziera darń i zostawia muł.
                if (speed > 2.4f && random.nextInt(18) == 0) {
                    p.set(x, floor - 1, z);
                    BlockState g = level.getBlockState(p);
                    if (g.is(Blocks.GRASS_BLOCK) || g.is(Blocks.DIRT)) {
                        level.setBlock(p, (random.nextInt(3) == 0 ? Blocks.COARSE_DIRT : Blocks.MUD).defaultBlockState(), Block.UPDATE_CLIENTS);
                    }
                }
            }
            if (top < floor || force < 6) continue;
            Direction d = random.nextInt(3) == 0 ? Direction.from2DDataValue(random.nextInt(4)) : Direction.getNearest(flowX[i], 0, flowZ[i]);
            if (d.getAxis().isVertical()) continue;
            p.set(x + d.getStepX(), floor + random.nextInt(top - floor + 1), z + d.getStepZ());
            if (Terrain.chunk(level, p.getX(), p.getZ()) == null) continue;
            BlockState s = level.getBlockState(p);
            if (!s.blocksMotion() || Materials.isTerrain(s)) continue;
            float limit = Materials.water(s);
            if (force < limit || random.nextFloat() > 0.06f + (force / limit - 1) * 0.5f) continue;
            if (s.is(BlockTags.LOGS)) {
                float[] f = {flowX[i], 0, flowZ[i]};
                if (world.damage.trees < Config.MAX_TREES.get() && Trees.fell(world, p.immutable(), f, false)) continue;
            }
            world.damage.tear(p.immutable(), s, Net.Torn.WATER);
        }
    }

    private void carry() {
        AABB box = new AABB(ox, level.getMinBuildHeight(), oz, ox + w, ref + 60, oz + h);
        for (Entity e : level.getEntities((Entity) null, box, e -> !(e instanceof Player) && !e.isPassenger())) {
            int i = (int) Math.floor(e.getX()) - ox + ((int) Math.floor(e.getZ()) - oz) * w;
            if (i < 0 || i >= surface.length || Float.isNaN(surface[i]) || e.getY() > surface[i]) continue;
            float speed = (float) Math.hypot(flowX[i], flowZ[i]);
            if (speed < 0.4f) continue;
            Vec3 v = e.getDeltaMovement();
            double k = e instanceof LivingEntity ? 0.16 : 0.12;
            e.setDeltaMovement(v.x + (flowX[i] / 20 - v.x) * k, v.y, v.z + (flowZ[i] / 20 - v.z) * k);
            if ((e.getId() + age) % 4 == 0) e.hurtMarked = true;
            // Rwąca woda pełna szczątków obija i rani.
            if (speed > 5 && e instanceof LivingEntity l && world.random.nextInt(24) == 0) l.hurt(Hurt.of(level, "current"), Math.min(5, (speed - 3) * 0.6f));
        }
        if (age % 12 != 0) return;
        for (ServerPlayer p : level.players()) {
            int x = p.getBlockX() - ox, z = p.getBlockZ() - oz;
            if (x < 0 || z < 0 || x >= w || z >= h || p.isCreative() || p.isSpectator()) continue;
            int i = x + z * w;
            float speed = (float) Math.hypot(flowX[i], flowZ[i]);
            if (!Float.isNaN(surface[i]) && p.getY() < surface[i] - 0.5 && speed > 5 && world.random.nextInt(2) == 0) p.hurt(Hurt.of(level, "current"), Math.min(5, (speed - 3) * 0.5f));
        }
    }

    // ------------------------------------------------------------------ wysyłanie i koniec

    private void send() {
        boolean local = level.getServer().isSingleplayer();
        int every = local ? 2 : Config.FLOOD_SYNC.get();
        if (age % every != 0) return;
        ServerPlayer[] near = level.players().stream().filter(p -> p.getX() > ox - 260 && p.getX() < ox + w + 260 && p.getZ() > oz - 260 && p.getZ() < oz + h + 260).toArray(ServerPlayer[]::new);
        if (near.length == 0) return;
        int n = w * h;
        short[] surf = new short[n];
        byte[] vx = new byte[n], vz = new byte[n], mud = new byte[n];
        for (int i = 0; i < n; i++) {
            if (Float.isNaN(surface[i])) {
                surf[i] = Net.Water.DRY;
                continue;
            }
            float s = surface[i] - ref;
            surf[i] = (short) Math.max(-32000, Math.min(32000, Math.round(s * 64)));
            vx[i] = (byte) Math.max(-127, Math.min(127, Math.round(flowX[i] * 5)));
            vz[i] = (byte) Math.max(-127, Math.min(127, Math.round(flowZ[i] * 5)));
            int m = Math.round(sim.mud[i] * 100);
            // Morze w swoim zwykłym stanie rysuje gra, nie mod.
            if ((flags[i] & SEA) != 0 && Math.abs(s - still[i]) < 0.09f && gone[i] == 0) m |= 0x80;
            mud[i] = (byte) m;
        }
        Net.Water packet = new Net.Water(id, ox, oz, w, h, ref, every, surf, vx, vz, mud);
        for (ServerPlayer p : near) PacketDistributor.sendToPlayer(p, packet);
    }

    private void finishIfCalm() {
        if (!receding && time > seconds) receding = true;
        if (!receding) return;
        calm++;
        if (calm % 20 != 0) return;
        float deepest = 0;
        for (int i = 0; i < w * h; i++) if ((flags[i] & SEA) == 0) deepest = Math.max(deepest, sim.depth[i]);
        if (calm > 20 * 75 || calm > 160 && deepest < 0.12f && world.drained.isEmpty()) close();
    }

    private void close() {
        if (closed) return;
        closed = true;
        WaterOverlay.remove(this);
        PacketDistributor.sendToPlayersInDimension(level, Net.Water.end(id));
        // Reszta morza wraca przez Drained.tick() w kolejnych tickach.
    }
}
