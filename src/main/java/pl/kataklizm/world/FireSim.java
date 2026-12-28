package pl.kataklizm.world;

import it.unimi.dsi.fastutil.longs.Long2IntLinkedOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.network.PacketDistributor;
import pl.kataklizm.Config;
import pl.kataklizm.content.FlameBlock;
import pl.kataklizm.content.ModBlocks;
import pl.kataklizm.net.Net;

/**
 * Ogień jako automat komórkowy. Tempo zależy od paliwa, wiatru, stoku, wilgotności i deszczu, więc front
 * skręca razem z wiatrem, wspina się po zboczach i zatrzymuje na wodzie, drogach i pogorzelisku.
 */
public final class FireSim {
    /** Środek i rozciągłość frontu wzdłuż i w poprzek wiatru. */
    public record Front(double x, double y, double z, float along, float across, int count) {}

    private record Fuel(float chance, int ticks) {}

    private static final int QUIET = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;
    private final WorldWeather world;
    private final ServerLevel level;
    /** Płonący blok -> ile ticków paliwa mu zostało. */
    private final Long2IntLinkedOpenHashMap cells = new Long2IntLinkedOpenHashMap();
    /** Płonący blok -> miejsce, w którym widać jego płomień. */
    private final Long2LongOpenHashMap flames = new Long2LongOpenHashMap();
    private float pushX, pushZ, dry = 1;
    private int pushLeft;
    private boolean sent;

    FireSim(WorldWeather world) {
        this.world = world;
        this.level = world.level;
    }

    private Fuel fuel(BlockState s, BlockPos p) {
        if (s.isAir() || !s.getFluidState().isEmpty() || s.hasBlockEntity() && !Config.CONTAINERS.get()) return null;
        if (s.is(BlockTags.LEAVES)) return new Fuel(0.27f, 70);
        if (s.is(Blocks.SHORT_GRASS) || s.is(Blocks.TALL_GRASS) || s.is(Blocks.FERN) || s.is(Blocks.LARGE_FERN) || s.is(Blocks.DEAD_BUSH)
                || s.is(BlockTags.FLOWERS) || s.is(BlockTags.CROPS) || s.is(BlockTags.SAPLINGS) || s.is(Blocks.VINE)) return new Fuel(0.42f, 36);
        if (s.is(Blocks.GRASS_BLOCK) || s.is(Blocks.PODZOL) || s.is(Blocks.MOSS_BLOCK)) return new Fuel(0.19f, 60);
        if (s.is(BlockTags.LOGS_THAT_BURN)) return new Fuel(0.075f, 460);
        int f = s.getFlammability(level, p, Direction.UP);
        return f <= 0 ? null : new Fuel(Math.min(0.24f, 0.05f + f / 420f), f > 40 ? 90 : 240);
    }

    public int count() { return cells.size(); }

    public boolean burning(BlockPos p) { return cells.containsKey(p.asLong()); }

    /** Wiatr i susza wymuszone przez pożar lasu na czas jego trwania. */
    void push(float x, float z, float dryness, int ticks) {
        pushX = x;
        pushZ = z;
        dry = dryness;
        pushLeft = ticks;
    }

    /** Podpala do count miejsc w pobliżu punktu. Zwraca, ile się udało. */
    public int kindle(BlockPos center, int radius, int count) {
        int lit = 0;
        for (BlockPos p : BlockPos.withinManhattan(center, radius, 10, radius)) {
            if (Terrain.chunk(level, p.getX(), p.getZ()) == null || fuel(level.getBlockState(p), p) == null) continue;
            if (ignite(p.immutable()) && ++lit >= count) break;
        }
        return lit;
    }

    private BlockPos open(BlockPos p) {
        if (level.getBlockState(p.above()).isAir()) return p.above();
        int from = world.random.nextInt(4);
        for (int i = 0; i < 4; i++) {
            BlockPos q = p.relative(Direction.from2DDataValue(from + i & 3));
            if (level.getBlockState(q).isAir()) return q;
        }
        return level.getBlockState(p.below()).isAir() ? p.below() : null;
    }

    public boolean ignite(BlockPos p) {
        long key = p.asLong();
        if (cells.size() >= Config.MAX_FIRE.get() || cells.containsKey(key)) return false;
        BlockState s = level.getBlockState(p);
        Fuel f = fuel(s, p);
        if (f == null) return false;
        BlockPos at = open(p);
        if (at == null) {
            // Trawa zamienia się w ogień sama, bo nad nią może już coś być.
            if (!s.canBeReplaced()) return false;
            at = p;
        }
        cells.put(key, (int) (f.ticks() * (0.8f + 0.5f * world.random.nextFloat())));
        flames.put(key, at.asLong());
        level.setBlock(at, ModBlocks.FLAME.get().defaultBlockState().setValue(FlameBlock.BRIGHT, world.random.nextInt(3) == 0), QUIET);
        return true;
    }

    void tick() {
        if (pushLeft > 0 && --pushLeft == 0) dry = 1;
        long time = level.getGameTime();
        if (cells.isEmpty()) {
            if (sent && time % 10 == 0) {
                PacketDistributor.sendToPlayersInDimension(level, new Net.Fires(new int[0]));
                sent = false;
            }
            return;
        }
        for (long key : cells.keySet().toLongArray()) {
            // Każda komórka działa co 10 ticków, rozłożone równo w czasie.
            if (((key * 0x9E3779B97F4A7C15L >>> 40) + time) % 10 != 0) continue;
            BlockPos p = BlockPos.of(key);
            if (Terrain.chunk(level, p.getX(), p.getZ()) == null) continue;
            burn(key, p);
        }
        if (time % 10 == 0) hotspots();
        if (time % 20 == 0) scare();
    }

    private void burn(long key, BlockPos p) {
        BlockState s = level.getBlockState(p);
        if (fuel(s, p) == null && !s.is(ModBlocks.FLAME.get())) {
            // Paliwo zniknęło (zgaszone, zburzone, zalane).
            put(key, false);
            return;
        }
        BlockPos flame = BlockPos.of(flames.get(key));
        if (!level.getFluidState(flame).isEmpty()) {
            put(key, false);
            return;
        }
        float rain = level.canSeeSky(p.above()) ? world.rain(p.getX(), p.getZ()) : 0;
        if (rain < 0.75f) spread(p, rain);
        int left = cells.get(key) - (rain > 0.25f ? 10 + (int) (45 * rain) : 10);
        if (left > 0) cells.put(key, left);
        else {
            put(key, true);
            ash(p, s, rain > 0.4f);
        }
    }

    /** Usuwa komórkę i jej płomień. */
    private void put(long key, boolean burnt) {
        cells.remove(key);
        long at = flames.remove(key);
        BlockPos f = BlockPos.of(at);
        if (level.getBlockState(f).is(ModBlocks.FLAME.get())) level.setBlock(f, Blocks.AIR.defaultBlockState(), QUIET);
    }

    private void spread(BlockPos p, float rain) {
        var random = world.random;
        float[] w = world.windAt(p.getX() + 0.5, p.getY() + 2, p.getZ() + 0.5);
        float wx = w[0] + (pushLeft > 0 ? pushX : 0), wz = w[2] + (pushLeft > 0 ? pushZ : 0);
        float speed = Math.min(26, (float) Math.hypot(wx, wz));
        float ux = speed > 0.1f ? wx / speed : 0, uz = speed > 0.1f ? wz / speed : 0;
        float wet = (1 - 0.65f * world.now.humidity) * (1 - rain) * dry * 1.55f;
        for (int i = 0; i < 4; i++) {
            int ox = random.nextInt(3) - 1, oy = random.nextInt(4) - 1, oz = random.nextInt(3) - 1;
            if (ox == 0 && oy == 0 && oz == 0) continue;
            BlockPos q = p.offset(ox, oy, oz);
            if (Terrain.chunk(level, q.getX(), q.getZ()) == null || cells.containsKey(q.asLong())) continue;
            Fuel f = fuel(level.getBlockState(q), q);
            if (f == null) continue;
            double h = Math.hypot(ox, oz);
            double along = h > 0 ? (ox * ux + oz * uz) / h : 0;
            // Płomienie kładą się na paliwo z wiatrem, a na zboczu ogrzewają to, co wyżej.
            double wind = Math.min(6, Math.exp(0.105 * speed * (along - 0.32)));
            double slope = oy > 0 ? 1.7 : oy < 0 ? 0.5 : 1;
            if (random.nextDouble() < f.chance() * wind * slope * wet) ignite(q);
        }
        // Przerzuty: żar niesiony wiatrem wznieca nowe ogniska daleko przed frontem.
        if (speed > 6 && rain < 0.2f && random.nextInt(2600) < speed * dry) {
            int d = 6 + random.nextInt((int) (speed * 2.2f));
            int x = p.getX() + Math.round(ux * d) + random.nextInt(7) - 3, z = p.getZ() + Math.round(uz * d) + random.nextInt(7) - 3;
            int y = Terrain.aboveAll(level, x, z);
            if (y != Terrain.NONE) ignite(new BlockPos(x, y - 1, z));
        }
    }

    private void ash(BlockPos p, BlockState s, boolean soaked) {
        if (soaked || !Config.BLOCK_DAMAGE.get()) return;
        if (s.is(Blocks.GRASS_BLOCK) || s.is(Blocks.PODZOL) || s.is(Blocks.MOSS_BLOCK)) {
            level.setBlock(p, ModBlocks.SCORCHED_EARTH.get().defaultBlockState(), Block.UPDATE_CLIENTS);
        } else if (s.is(BlockTags.LOGS_THAT_BURN)) {
            BlockState burnt = ModBlocks.CHARRED_LOG.get().defaultBlockState();
            if (s.hasProperty(RotatedPillarBlock.AXIS)) burnt = burnt.setValue(RotatedPillarBlock.AXIS, s.getValue(RotatedPillarBlock.AXIS));
            level.setBlock(p, burnt, Block.UPDATE_CLIENTS);
        } else if (fuel(s, p) != null) {
            boolean structure = s.blocksMotion() && !s.is(BlockTags.LEAVES);
            level.setBlock(p, Blocks.AIR.defaultBlockState(), structure ? Block.UPDATE_ALL : QUIET);
            if (structure) world.damage.shaken(p);
        }
    }

    /** Opis frontu dla dymu; null, gdy nic nie płonie. */
    Front front(float dx, float dz) {
        if (cells.isEmpty()) return null;
        double sx = 0, sy = 0, sz = 0;
        int n = cells.size();
        for (long k : cells.keySet()) {
            sx += BlockPos.getX(k);
            sy += BlockPos.getY(k);
            sz += BlockPos.getZ(k);
        }
        sx /= n;
        sy /= n;
        sz /= n;
        double al = 0, ac = 0;
        for (long k : cells.keySet()) {
            double rx = BlockPos.getX(k) - sx, rz = BlockPos.getZ(k) - sz;
            double p = rx * dx + rz * dz, q = -rx * dz + rz * dx;
            al += p * p;
            ac += q * q;
        }
        return new Front(sx + 0.5, sy, sz + 0.5, (float) Math.max(4, 1.9 * Math.sqrt(al / n)), (float) Math.max(4, 1.9 * Math.sqrt(ac / n)), n);
    }

    private void hotspots() {
        Long2ObjectOpenHashMap<int[]> map = new Long2ObjectOpenHashMap<>();
        for (long k : cells.keySet()) {
            int x = BlockPos.getX(k), y = BlockPos.getY(k), z = BlockPos.getZ(k);
            int[] s = map.computeIfAbsent((long) (x >> 2) << 32 ^ (z >> 2) & 0xffffffffL, q -> new int[]{0, 0, 0, 0});
            if (s[3] == 0 || y > s[1]) s[1] = y;
            s[0] = x >> 2;
            s[2] = z >> 2;
            s[3]++;
        }
        int[] out = new int[Math.min(700, map.size()) * 4];
        int i = 0;
        for (int[] s : map.values()) {
            if (i >= out.length) break;
            System.arraycopy(s, 0, out, i, 4);
            i += 4;
        }
        sent = true;
        PacketDistributor.sendToPlayersInDimension(level, new Net.Fires(out));
    }

    /** Zwierzęta uciekają od ognia. */
    private void scare() {
        long[] keys = cells.keySet().toLongArray();
        for (int i = 0; i < 6; i++) {
            BlockPos p = BlockPos.of(keys[world.random.nextInt(keys.length)]);
            for (Animal a : level.getEntitiesOfClass(Animal.class, new AABB(p).inflate(12))) {
                double dx = a.getX() - p.getX(), dz = a.getZ() - p.getZ(), d = Math.max(0.5, Math.hypot(dx, dz));
                Forces.flee((PathfinderMob) a, (float) (dx / d), (float) (dz / d));
            }
        }
    }

    /** Gasi ogień w kuli. Zwraca liczbę zgaszonych płomieni. */
    public int extinguish(double x, double y, double z, double r) {
        int n = 0;
        for (long k : cells.keySet().toLongArray()) {
            double dx = BlockPos.getX(k) + 0.5 - x, dy = BlockPos.getY(k) + 0.5 - y, dz = BlockPos.getZ(k) + 0.5 - z;
            if (dx * dx + dy * dy + dz * dz > r * r) continue;
            put(k, false);
            n++;
        }
        return n;
    }

    /** Najbliższy płonący blok w zasięgu albo null. */
    public BlockPos nearest(double x, double y, double z, double range) {
        double best = range * range;
        BlockPos at = null;
        for (long k : cells.keySet()) {
            double dx = BlockPos.getX(k) - x, dy = BlockPos.getY(k) - y, dz = BlockPos.getZ(k) - z, d = dx * dx + dy * dy + dz * dz;
            if (d < best) {
                best = d;
                at = BlockPos.of(k);
            }
        }
        return at;
    }

    void calm() {
        pushLeft = 0;
        dry = 0.35f;
    }

    void extinguishAll() { for (long k : cells.keySet().toLongArray()) put(k, false); }

    void save(CompoundTag tag) {
        tag.putLongArray("fire", cells.keySet().toLongArray());
        tag.putIntArray("fuel", cells.values().toIntArray());
        long[] at = new long[cells.size()];
        int i = 0;
        for (long k : cells.keySet()) at[i++] = flames.get(k);
        tag.putLongArray("flames", at);
        tag.putFloat("fireDry", dry);
    }

    void load(CompoundTag tag) {
        long[] k = tag.getLongArray("fire"), at = tag.getLongArray("flames");
        int[] f = tag.getIntArray("fuel");
        for (int i = 0; i < Math.min(k.length, Math.min(f.length, at.length)); i++) {
            cells.put(k[i], f[i]);
            flames.put(k[i], at[i]);
        }
        dry = tag.contains("fireDry") ? tag.getFloat("fireDry") : 1;
    }
}
