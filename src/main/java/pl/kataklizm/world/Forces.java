package pl.kataklizm.world;

import it.unimi.dsi.fastutil.ints.Int2FloatOpenHashMap;
import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.decoration.HangingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import pl.kataklizm.Config;
import pl.kataklizm.entity.DebrisEntity;
import pl.kataklizm.entity.FallingTreeEntity;
import pl.kataklizm.sim.Kind;
import pl.kataklizm.sim.Storm;

/** Wpływ wiatru, mrozu, upału i wody na istoty. Graczem porusza jego własny klient, tu liczą się obrażenia. */
public final class Forces {
    private final WorldWeather world;
    private final Int2FloatOpenHashMap shelter = new Int2FloatOpenHashMap();
    private final Int2IntOpenHashMap heat = new Int2IntOpenHashMap();
    private final float[] w = new float[3];

    Forces(WorldWeather world) { this.world = world; }

    /** 1 = otwarta przestrzeń, blisko 0 = osłona od wiatru. Wspólne dla serwera i klienta. */
    public static float exposure(Entity e, float[] w) {
        float h = (float) Math.hypot(w[0], w[2]);
        if (h < 1) return 1;
        Vec3 eye = e.getEyePosition();
        Vec3 up = eye.add(-w[0] / h * 7, 0.6, -w[2] / h * 7);
        boolean wall = e.level().clip(new ClipContext(eye, up, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, e)).getType() != HitResult.Type.MISS;
        boolean roof = !e.level().canSeeSky(BlockPos.containing(eye));
        return wall ? roof ? 0.03f : 0.28f : roof ? 0.55f : 1;
    }

    /** Przyspieszenie (blok/tick^2) od wiatru dla istoty o danej szerokości. */
    public static Vec3 push(float[] w, float shelter, double width, Vec3 v) {
        double k = 0.0042 / Math.max(0.25, width) * shelter / 400;
        double rx = w[0] - v.x * 20, rz = w[2] - v.z * 20;
        double r = Math.hypot(rx, rz);
        double lift = w[1] > 3 ? k * 3.26 * w[1] * w[1] : 0;
        double ax = k * rx * r, az = k * rz * r, a = Math.hypot(ax, az);
        if (a > 0.3) {
            ax *= 0.3 / a;
            az *= 0.3 / a;
        }
        return new Vec3(ax, Math.min(0.22, lift), az);
    }

    void tick() {
        long time = world.level.getGameTime();
        if (time % 40 == 0) shelter.clear();
        boolean storm = !world.storms().isEmpty() || world.now.speed() > 13;
        if (storm) {
            for (Entity e : world.level.getAllEntities()) wind(e, time);
        }
        if (time % 5 == 0 && Config.BODY.get()) for (ServerPlayer p : world.level.players()) climate(p);
        if (time % 10 == 0 && storm) for (Entity e : world.level.getAllEntities()) if (e instanceof LivingEntity l && !(e instanceof Player)) freeze(l);
    }

    private void wind(Entity e, long time) {
        if (e.isSpectator() || e.isPassenger() || e instanceof HangingEntity || e instanceof DebrisEntity || e instanceof FallingTreeEntity || e.noPhysics) return;
        world.wind(e.getX(), e.getY() + e.getBbHeight() * 0.5, e.getZ(), w);
        float speed = (float) Math.hypot(w[0], w[2]);
        if (speed < 16 && w[1] < 12) return;
        float s = shelter.getOrDefault(e.getId(), -1);
        if (s < 0) {
            s = exposure(e, w);
            shelter.put(e.getId(), s);
        }
        if (!(e instanceof Player)) {
            Vec3 a = push(w, s * 1.6f, e.getBbWidth(), e.getDeltaMovement());
            // Poniżej ok. 17 m/s istota utrzymuje się na nogach.
            if (e.onGround() && speed * s < 17 && a.y < 0.05) return;
            e.setDeltaMovement(e.getDeltaMovement().add(a));
            if (a.y > 0.05) e.resetFallDistance();
            if ((e.getId() + time) % 3 == 0) e.hurtMarked = true;
        }
        // Odłamki niesione wiatrem ranią wszystko, co stoi na odsłoniętym terenie.
        float hit = speed * s;
        if (hit > 38 && e instanceof LivingEntity l && world.random.nextInt(26) == 0) {
            l.hurt(Hurt.debris(world.level), Math.min(9, (hit - 34) / 8));
        }
        if (e instanceof Animal && hit > 14 && world.random.nextInt(60) == 0) flee((PathfinderMob) e, w[0] / speed, w[2] / speed);
    }

    /** Zwierzę ucieka w podanym kierunku. */
    static void flee(PathfinderMob m, float dx, float dz) {
        m.getNavigation().moveTo(m.getX() + dx * 14, m.getY(), m.getZ() + dz * 14, 1.6);
    }

    private void freeze(LivingEntity e) {
        for (Storm s : world.storms()) {
            if (s.kind() != Kind.BLIZZARD || s.distance(e.getX(), e.getZ()) > s.size() || !e.canFreeze()) continue;
            if (world.level.canSeeSky(e.blockPosition().above()) && !Warmth.near(world.level, e.blockPosition())) {
                e.setTicksFrozen(Math.min(e.getTicksRequiredToFreeze() + 30, e.getTicksFrozen() + 14 + 4 * s.level()));
            }
        }
    }

    /** Wychłodzenie i przegrzanie gracza, liczone z temperatury odczuwalnej. */
    private void climate(ServerPlayer p) {
        if (p.isCreative() || p.isSpectator()) {
            heat.remove(p.getId());
            return;
        }
        world.wind(p.getX(), p.getEyeY(), p.getZ(), w);
        boolean sky = world.level.canSeeSky(BlockPos.containing(p.getEyePosition()));
        float feels = pl.kataklizm.sim.Climate.feels(world.temperature(p.getX(), p.getY(), p.getZ()),
                (float) Math.hypot(w[0], w[2]) * (sky ? 1 : 0.1f), world.now.humidity);
        boolean storm = world.storms().stream().anyMatch(s -> s.kind() == Kind.BLIZZARD && s.distance(p.getX(), p.getZ()) < s.size());
        if (storm && feels < -12 && p.canFreeze() && sky && !Warmth.near(world.level, p.blockPosition())) {
            // Gra odejmuje 2 na tick; pełna skórzana zbroja chroni całkowicie.
            float cold = Math.min(1, (-feels - 12) / 30);
            p.setTicksFrozen(Math.min(p.getTicksRequiredToFreeze() + 20, p.getTicksFrozen() + 11 + Math.round(6 * cold)));
        }
        boolean hot = world.storms().stream().anyMatch(s -> s.kind() == Kind.HEAT && s.distance(p.getX(), p.getZ()) < s.size() && s.power() > 0.4f);
        int h = heat.get(p.getId());
        boolean day = world.level.isDay();
        if (hot && feels > 41 && day && sky && !p.isInWaterRainOrBubble()) h += feels > 50 ? 3 : 2;
        else h -= p.isInWaterRainOrBubble() ? 25 : 6;
        h = Math.max(0, Math.min(1200, h));
        heat.put(p.getId(), h);
        if (h > 500 && h % 60 < 3) p.causeFoodExhaustion(0.4f);
        if (h > 700) p.addEffect(new net.minecraft.world.effect.MobEffectInstance(net.minecraft.world.effect.MobEffects.MOVEMENT_SLOWDOWN, 60, 0, true, false));
        if (h > 1000 && world.level.getGameTime() % 80 == 0) p.hurt(Hurt.of(world.level, "heat"), 1);
    }

    /** Łyk wody obniża przegrzanie. */
    public void drink(ServerPlayer p) { heat.computeIfPresent(p.getId(), (k, v) -> Math.max(0, v - 500)); }

    public int heatOf(Player p) { return heat.get(p.getId()); }
}
