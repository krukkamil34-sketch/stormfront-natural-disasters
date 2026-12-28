package pl.kataklizm.world;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BiomeTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import pl.kataklizm.Config;
import pl.kataklizm.net.Net;
import pl.kataklizm.sim.Climate;
import pl.kataklizm.sim.Kind;
import pl.kataklizm.sim.Noise;
import pl.kataklizm.sim.Storm;
import pl.kataklizm.sim.Weather;

import java.util.ArrayList;
import java.util.List;

/** Pogoda i klęski jednego świata. Łączy wszystkie podsystemy i zapisuje się razem ze światem. */
public final class WorldWeather extends SavedData {
    private static final String NAME = "kataklizm_swiat";
    private static final int MAX_ACTIVE = 4;

    public final ServerLevel level;
    public final RandomSource random = RandomSource.create();
    public final Weather now = new Weather();
    public final Damage damage;
    public final FireSim fire;
    public final SnowSim snow;
    public final Forces forces;
    public final Drained drained;
    public FloodSim flood;
    /** Dodatkowe punkty, wokół których działają klęski (używane w testach bez graczy). */
    public final List<Vec3> extraFocus = new ArrayList<>();

    private final Weather target = new Weather();
    private final List<Disaster> active = new ArrayList<>();
    private final List<Disaster> waiting = new ArrayList<>();
    private List<Storm> storms = List.of();
    private List<Vec3> focus = List.of();
    private Weather.Regime regime = Weather.Regime.FAIR;
    private int regimeLeft = 3000, nextId = 1;
    private float windAngle = 0.6f, variation = 0.5f;
    private boolean ticking;
    private Boolean sentRain;

    private WorldWeather(ServerLevel level) {
        this.level = level;
        damage = new Damage(this);
        fire = new FireSim(this);
        snow = new SnowSim(this);
        forces = new Forces(this);
        drained = new Drained(level);
        regime.target(target, windAngle, variation);
    }

    public static WorldWeather get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(new Factory<>(() -> new WorldWeather(level), (tag, registries) -> load(level, tag)), NAME);
    }

    /** Klęski działają w wymiarach z niebem, nie w Netherze ani w Kresie. */
    public static boolean supports(net.minecraft.world.level.Level level) {
        return level.dimensionType().hasSkyLight() && !level.dimensionType().hasCeiling() && level.dimensionType().natural();
    }

    public List<Storm> storms() { return storms; }

    public List<Vec3> focus() { return focus; }

    public Weather.Regime regime() { return regime; }

    // ------------------------------------------------------------------ zapytania o warunki

    public void wind(double x, double y, double z, float[] out) {
        long time = level.getGameTime();
        float g = Storm.gust(time, x, z, 0.32f);
        out[0] = now.windX * g;
        out[1] = 0;
        out[2] = now.windZ * g;
        for (Storm s : storms) s.addWind(x, y, z, time, out);
    }

    public float[] windAt(double x, double y, double z) {
        float[] out = new float[3];
        wind(x, y, z, out);
        return out;
    }

    public float rain(double x, double z) {
        float r = now.rain;
        for (Storm s : storms) {
            if (s.kind() == Kind.HURRICANE && s.distance(x, z) < s.c()) return 0;
            if (s.kind() == Kind.HEAT && s.distance(x, z) < s.size()) r *= 1 - s.power();
            r = Math.max(r, s.rain(x, z));
        }
        return r;
    }

    public float temperature(double x, double y, double z) {
        BlockPos p = BlockPos.containing(x, y, z);
        float base = level.getBiome(p).value().getBaseTemperature();
        long day = level.getDayTime();
        float t = Climate.biome(base) + Climate.seasonal(Climate.season(day, Config.YEAR.get()), 8) + now.temp;
        t += Climate.daily(day, (base > 1 ? 9 : 5) * (1 - 0.6f * now.cloud));
        t -= Math.max(0, (float) y - level.getSeaLevel()) * 0.055f;
        for (Storm s : storms) t += s.warmth(x, z);
        return t;
    }

    public float pressure(double x, double z) {
        float p = now.pressure;
        for (Storm s : storms) p += s.pressure(x, z);
        return p;
    }

    // ------------------------------------------------------------------ sterowanie

    /** Rozpoczyna klęskę. Zwraca null albo końcówkę klucza językowego z powodem odmowy. */
    public String start(Disaster.Order order) {
        if (active.size() + waiting.size() >= MAX_ACTIVE) return "many";
        Disaster d = Disaster.create(order.kind());
        d.attach(this);
        d.id = nextId;
        d.seed = random.nextInt(1 << 20);
        d.level = order.kind().clamp(order.level());
        String problem = d.start(order);
        if (problem != null) return problem;
        nextId++;
        (ticking ? waiting : active).add(d);
        double dist = Math.hypot(d.x - order.target().x, d.z - order.target().z);
        float speed = (float) Math.hypot(d.vx, d.vz);
        int eta = d.kind == Kind.TSUNAMI ? 32 : speed > 0.03f ? (int) (Math.max(0, dist - d.size) / speed / 20) : 5;
        alert(d, eta);
        setDirty();
        return null;
    }

    public int stopAll() {
        int n = active.size() + waiting.size();
        for (Disaster d : active) d.end();
        for (Disaster d : waiting) d.end();
        active.clear();
        waiting.clear();
        fire.extinguishAll();
        if (flood != null) flood.recede();
        storms = List.of();
        send();
        setDirty();
        return n;
    }

    public void setRegime(Weather.Regime r, boolean instantly) {
        regime = r;
        regimeLeft = 20 * 60 * (3 + random.nextInt(5));
        variation = random.nextFloat();
        r.target(target, windAngle, variation);
        if (instantly) now.approach(target, 1);
        setDirty();
    }

    boolean startFlood(FloodSim sim) {
        if (flood != null || sim == null) return false;
        flood = sim;
        return true;
    }

    private void alert(Disaster d, int seconds) {
        Net.Alert p = new Net.Alert((byte) d.kind.ordinal(), (byte) d.level, d.x, d.z, seconds);
        for (ServerPlayer player : level.players()) {
            if (Math.hypot(player.getX() - d.x, player.getZ() - d.z) < 900) PacketDistributor.sendToPlayer(player, p);
        }
    }

    /** Najgroźniejsze zjawisko dla tego miejsca albo null. Używają tego syreny, mieszkańcy i służby. */
    public Storm threat(double x, double z) {
        Storm worst = null;
        double near = Double.MAX_VALUE;
        for (Storm s : storms) {
            double limit = switch (s.kind()) {
                case TORNADO -> 320;
                case HURRICANE -> s.size() * 4.5;
                case TSUNAMI -> 330;
                case FLOOD, BLIZZARD -> s.size();
                case WILDFIRE -> s.size() + 90;
                case STORM -> s.level() >= 4 ? s.size() * 1.6 : 0;
                case HAIL -> s.level() >= 3 ? s.size() * 1.6 : 0;
                case HEAT -> 0;
            };
            double d = s.distance(x, z);
            if (d < limit && d / limit < near) {
                near = d / limit;
                worst = s;
            }
        }
        return worst;
    }

    // ------------------------------------------------------------------ przebieg

    public void tick() {
        List<Vec3> points = new ArrayList<>(extraFocus);
        for (ServerPlayer p : level.players()) points.add(p.position());
        focus = points;
        damage.budget = Config.BLOCK_BUDGET.get();

        long time = level.getGameTime();
        weather(time);
        ticking = true;
        for (Disaster d : active) {
            d.age++;
            d.tick();
        }
        ticking = false;
        active.addAll(waiting);
        waiting.clear();
        for (var it = active.iterator(); it.hasNext(); ) {
            Disaster d = it.next();
            if (d.done()) {
                d.end();
                it.remove();
                alert(d, -1);
            }
        }
        List<Storm> list = new ArrayList<>(active.size());
        for (Disaster d : active) list.add(d.snapshot());
        storms = list;

        forces.tick();
        fire.tick();
        snow.tick();
        damage.tick();
        if (flood != null) {
            flood.tick();
            if (flood.finished()) flood = null;
        } else drained.tick();
        if (time % 5 == 0 && (!active.isEmpty() || time % 20 == 0)) send();
        if (time % 1200 == 0) natural();
        if (!active.isEmpty() || time % 1200 == 0) setDirty();
    }

    private void weather(long time) {
        if (!Config.WEATHER.get()) {
            now.rain = level.isRaining() ? 0.6f : 0;
            now.thunder = level.isThundering() ? 1 : 0;
            now.cloud = level.isRaining() ? 1 : 0.35f;
            now.dark = level.isThundering() ? 0.9f : level.isRaining() ? 0.6f : 0;
            now.humidity = level.isRaining() ? 0.9f : 0.5f;
            return;
        }
        if (time % 20 == 0) {
            // Komenda /weather albo sen w łóżku zmieniają pogodę z zewnątrz.
            boolean raining = level.isRaining();
            if (sentRain != null && raining != sentRain) setRegime(raining ? level.isThundering() ? Weather.Regime.STORM : Weather.Regime.RAIN : Weather.Regime.CLEAR, true);
            if ((regimeLeft -= 20) <= 0) {
                boolean warm = Climate.seasonal(Climate.season(level.getDayTime(), Config.YEAR.get()), 1) > 0.2f;
                long day = level.getDayTime() % 24000;
                setRegime(regime.next(random.nextFloat(), warm, day > 21500 || day < 1500), false);
            }
            windAngle += Noise.wave(time * 0.0004, 77) * 0.02f;
            regime.target(target, windAngle, variation);
            now.approach(target, 0.03f);

            float rain = now.rain;
            float thunder = now.thunder;
            for (Vec3 f : focus) {
                rain = Math.max(rain, rain(f.x, f.z));
                for (Storm s : storms) if ((s.hasCloud() || s.kind() == Kind.HURRICANE) && s.distance(f.x, f.z) < s.reach()) thunder = 1;
            }
            boolean wet = rain > 0.22f, loud = wet && thunder > 0.5f;
            level.setWeatherParameters(wet ? 0 : 24000, wet ? 24000 : 0, wet, loud);
            sentRain = wet;
        }
        if (regime == Weather.Regime.STORM && now.thunder > 0.6f && !focus.isEmpty() && random.nextInt(260) == 0) {
            Vec3 f = focus.get(random.nextInt(focus.size()));
            lightning(f.x, f.z, 110);
        }
    }

    private void send() {
        PacketDistributor.sendToPlayersInDimension(level, new Net.Sky(now.pack(), level.getDayTime(), Config.YEAR.get(), storms));
    }

    /** Piorun: trafia w piorunochron albo w najwyższy z wylosowanych punktów. */
    public void lightning(double x, double z, double range) {
        BlockPos best = null;
        for (int i = 0; i < 7; i++) {
            double a = random.nextDouble() * Math.PI * 2, r = Math.sqrt(random.nextDouble()) * range;
            int px = (int) Math.floor(x + Math.cos(a) * r), pz = (int) Math.floor(z + Math.sin(a) * r);
            int y = Terrain.aboveAll(level, px, pz);
            if (y != Terrain.NONE && (best == null || y > best.getY())) best = new BlockPos(px, y, pz);
        }
        if (best == null) return;
        BlockPos hit = best;
        BlockPos rod = level.getPoiManager().findClosest(h -> h.is(PoiTypes.LIGHTNING_ROD),
                p -> p.getY() == level.getHeight(Heightmap.Types.WORLD_SURFACE, p.getX(), p.getZ()) - 1, hit, 40, PoiManager.Occupancy.ANY).map(BlockPos::above).orElse(hit);
        LightningBolt bolt = EntityType.LIGHTNING_BOLT.create(level);
        if (bolt == null) return;
        bolt.moveTo(Vec3.atBottomCenterOf(rod));
        level.addFreshEntity(bolt);
        // Sucha burza potrafi wzniecić pożar lasu.
        if (rod == hit && rain(hit.getX(), hit.getZ()) < 0.3f && now.humidity < 0.6f) fire.kindle(hit, 3, 2);
    }

    /** Raz na minutę: szansa na klęskę pasującą do biomu, pory roku i pogody. */
    private void natural() {
        if (!Config.NATURAL.get() || !active.isEmpty() || focus.isEmpty() || random.nextDouble() > Config.DAILY_CHANCE.get() / 20) return;
        Vec3 f = focus.get(random.nextInt(focus.size()));
        BlockPos p = BlockPos.containing(f);
        if (Terrain.chunk(level, p.getX(), p.getZ()) == null) return;
        var biome = level.getBiome(p);
        float t = temperature(f.x, f.y, f.z);
        boolean coast = Coast.find(level, f.x, f.z, 130) != null, storm = regime == Weather.Regime.STORM, dry = now.humidity < 0.6f && now.rain < 0.1f;
        boolean forest = biome.is(BiomeTags.IS_FOREST) || biome.is(BiomeTags.IS_TAIGA) || biome.is(BiomeTags.IS_SAVANNA) || biome.is(BiomeTags.IS_JUNGLE);
        float[] w = new float[Kind.ALL.length];
        w[Kind.TORNADO.ordinal()] = t > 13 ? storm ? 5 : 1 : 0;
        w[Kind.STORM.ordinal()] = t > 10 ? 3 : 0;
        w[Kind.HAIL.ordinal()] = t > 12 ? 2 : 0;
        w[Kind.HURRICANE.ordinal()] = coast && t > 16 ? 1.5f : 0;
        w[Kind.TSUNAMI.ordinal()] = coast ? 0.7f : 0;
        w[Kind.FLOOD.ordinal()] = t > 2 && now.humidity > 0.7f ? 2 : 0.4f;
        w[Kind.WILDFIRE.ordinal()] = forest && dry ? t > 22 ? 5 : 1.5f : 0;
        w[Kind.BLIZZARD.ordinal()] = t < 2 ? 5 : 0;
        w[Kind.HEAT.ordinal()] = t > 25 && dry ? 3 : 0;
        float sum = 0;
        for (float v : w) sum += v;
        float pick = random.nextFloat() * sum;
        for (Kind k : Kind.ALL) {
            pick -= w[k.ordinal()];
            if (w[k.ordinal()] <= 0 || pick >= 0) continue;
            // Słabe zjawiska są znacznie częstsze niż skrajne.
            int strength = Math.min(1 + Math.min(random.nextInt(5), random.nextInt(5)), Config.MAX_NATURAL.get());
            start(new Disaster.Order(k, strength, f, 0, Float.NaN));
            return;
        }
    }

    // ------------------------------------------------------------------ zapis

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        // Powodzie i tsunami nie przetrwają wyłączenia serwera: po powrocie woda wraca na swoje miejsce.
        for (Disaster d : active) if (d.kind != Kind.TSUNAMI && d.kind != Kind.FLOOD) list.add(d.save());
        tag.put("active", list);
        tag.putInt("nextId", nextId);
        tag.putString("regime", regime.name());
        tag.putInt("regimeLeft", regimeLeft);
        tag.putFloat("windAngle", windAngle);
        tag.putFloat("variation", variation);
        ListTag w = new ListTag();
        for (float f : now.pack()) w.add(net.minecraft.nbt.FloatTag.valueOf(f));
        tag.put("weather", w);
        fire.save(tag);
        snow.save(tag);
        drained.save(tag);
        return tag;
    }

    private static WorldWeather load(ServerLevel level, CompoundTag tag) {
        WorldWeather w = new WorldWeather(level);
        for (Tag raw : tag.getList("active", Tag.TAG_COMPOUND)) {
            CompoundTag t = (CompoundTag) raw;
            Kind k = Kind.byId(t.getString("kind"));
            if (k == null) continue;
            Disaster d = Disaster.create(k);
            d.attach(w);
            d.load(t);
            w.active.add(d);
        }
        w.nextId = Math.max(1, tag.getInt("nextId"));
        for (Weather.Regime r : Weather.Regime.values()) if (r.name().equals(tag.getString("regime"))) w.regime = r;
        w.regimeLeft = tag.getInt("regimeLeft");
        w.windAngle = tag.getFloat("windAngle");
        w.variation = tag.getFloat("variation");
        ListTag list = tag.getList("weather", Tag.TAG_FLOAT);
        if (list.size() == Weather.SIZE) {
            float[] f = new float[Weather.SIZE];
            for (int i = 0; i < f.length; i++) f[i] = list.getFloat(i);
            w.now.unpack(f);
        }
        w.regime.target(w.target, w.windAngle, w.variation);
        w.fire.load(tag);
        w.snow.load(tag);
        w.drained.load(tag);
        return w;
    }
}
