package pl.kataklizm.world;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import pl.kataklizm.sim.Kind;
import pl.kataklizm.sim.Noise;
import pl.kataklizm.sim.Storm;

/** Jedna trwająca klęska na serwerze. Nowy rodzaj dodaje się przez podklasę i wpis w create(). */
public abstract class Disaster {
    /** Zlecenie: gdzie i skąd ma nadejść. distance <= 0 i heading NaN oznaczają wartości domyślne. */
    public record Order(Kind kind, int level, Vec3 target, float distance, float heading) {}

    public final Kind kind;
    public int id, level, seed, age, life;
    public double x, y, z;
    public float vx, vz, size, wind, dirX = 1, dirZ, a, b, c;
    public int tint = 0x8F7B62;
    protected WorldWeather world;
    protected ServerLevel server;
    protected RandomSource random;

    protected Disaster(Kind kind) { this.kind = kind; }

    public static Disaster create(Kind kind) {
        return switch (kind) {
            case TORNADO -> new Tornado();
            case HURRICANE -> new Hurricane();
            case TSUNAMI -> new Tsunami();
            case FLOOD -> new Deluge();
            case WILDFIRE -> new Wildfire();
            case BLIZZARD -> new Blizzard();
            case STORM -> new Thunderstorm(Kind.STORM);
            case HAIL -> new Thunderstorm(Kind.HAIL);
            case HEAT -> new HeatWave();
        };
    }

    void attach(WorldWeather world) {
        this.world = world;
        this.server = world.level;
        this.random = world.random;
    }

    /** Ustawia parametry nowej klęski. Zwraca null albo końcówkę klucza z powodem odmowy. */
    protected abstract String start(Order order);

    protected abstract void tick();

    /** Sprzątanie po zakończeniu lub zatrzymaniu. */
    protected void end() {}

    /** Czas narastania i zaniku w tickach. */
    protected int fadeIn() { return 400; }

    protected int fadeOut() { return 500; }

    public float power() {
        double up = Storm.smooth((age + 1.0) / fadeIn()), down = Storm.smooth((life - age) / (double) fadeOut());
        return (float) Math.min(up, down);
    }

    public boolean done() { return age >= life; }

    public Storm snapshot() {
        return new Storm(kind, id, level, seed, age, life, x, y, z, vx, vz, size, wind, dirX, dirZ, power(), a, b, c, tint);
    }

    /** Ustawia start po stronie, z której nadciąga zjawisko, tak aby przeszło obok celu. */
    protected void approach(Order o, float distance, float heading, float speed, float miss) {
        float h = Float.isNaN(o.heading()) ? heading : o.heading();
        float d = o.distance() > 0 ? o.distance() : distance;
        dirX = (float) Math.cos(h);
        dirZ = (float) Math.sin(h);
        x = o.target().x - dirX * d - dirZ * miss;
        z = o.target().z - dirZ * d + dirX * miss;
        y = o.target().y;
        vx = dirX * speed;
        vz = dirZ * speed;
    }

    protected float between(float lo, float hi) { return lo + random.nextFloat() * (hi - lo); }

    /** Przesuwa zjawisko i lekko skręca jego tor. */
    protected void move(float wander) {
        float turn = Noise.wave(age * 0.0035, seed) * wander;
        float cos = (float) Math.cos(turn), sin = (float) Math.sin(turn);
        float nx = vx * cos - vz * sin;
        vz = vx * sin + vz * cos;
        vx = nx;
        float speed = (float) Math.hypot(vx, vz);
        if (speed > 1e-5f) {
            dirX = vx / speed;
            dirZ = vz / speed;
        }
        x += vx;
        z += vz;
    }

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putString("kind", kind.id);
        t.putInt("id", id);
        t.putInt("level", level);
        t.putInt("seed", seed);
        t.putInt("age", age);
        t.putInt("life", life);
        t.putInt("tint", tint);
        t.putDouble("x", x);
        t.putDouble("y", y);
        t.putDouble("z", z);
        float[] f = {vx, vz, size, wind, dirX, dirZ, a, b, c};
        for (int i = 0; i < f.length; i++) t.putFloat("f" + i, f[i]);
        return t;
    }

    public void load(CompoundTag t) {
        id = t.getInt("id");
        level = t.getInt("level");
        seed = t.getInt("seed");
        age = t.getInt("age");
        life = t.getInt("life");
        tint = t.getInt("tint");
        x = t.getDouble("x");
        y = t.getDouble("y");
        z = t.getDouble("z");
        float[] f = new float[9];
        for (int i = 0; i < f.length; i++) f[i] = t.getFloat("f" + i);
        vx = f[0]; vz = f[1]; size = f[2]; wind = f[3]; dirX = f[4]; dirZ = f[5]; a = f[6]; b = f[7]; c = f[8];
    }
}
