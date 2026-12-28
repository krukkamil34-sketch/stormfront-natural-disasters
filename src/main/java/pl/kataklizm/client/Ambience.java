package pl.kataklizm.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.registries.DeferredHolder;
import pl.kataklizm.content.ModSounds;
import pl.kataklizm.sim.Kind;
import pl.kataklizm.sim.Storm;

import java.util.ArrayList;
import java.util.List;

/** Zapętlone tła dźwiękowe: głośność, wysokość i kierunek wynikają z tego, co dzieje się wokół gracza. */
final class Ambience {
    /** Wynik pomiaru: głośność, wysokość dźwięku i kierunek do źródła (0,0 = zewsząd). */
    private static final class Mix {
        float volume, pitch = 1;
        double x, z;

        void set(double volume, double pitch) {
            this.volume = (float) Math.max(0, Math.min(1.6, volume));
            this.pitch = (float) pitch;
            x = z = 0;
        }

        void from(double dx, double dz) {
            double d = Math.max(1, Math.hypot(dx, dz));
            x = dx / d * 3;
            z = dz / d * 3;
        }
    }

    private interface Source { void measure(Mix m, Vec3 c); }

    private static final class Loop extends AbstractTickableSoundInstance {
        private final Source source;
        private final Mix mix = new Mix();
        private int silent;

        Loop(SoundEvent event, Source source) {
            super(event, SoundSource.WEATHER, SoundInstance.createUnseededRandom());
            this.source = source;
            looping = true;
            delay = 0;
            relative = true;
            attenuation = Attenuation.NONE;
            volume = 0.001f;
        }

        @Override
        public void tick() {
            Minecraft mc = Minecraft.getInstance();
            if (mc.level == null) {
                stop();
                return;
            }
            source.measure(mix, FogFx.camera().getPosition());
            volume += (mix.volume - volume) * 0.09f;
            pitch += (mix.pitch - pitch) * 0.08f;
            x += (mix.x - x) * 0.2;
            z += (mix.z - z) * 0.2;
            silent = mix.volume < 0.01f && volume < 0.012f ? silent + 1 : 0;
            if (silent > 40) stop();
        }

        @Override
        public boolean canStartSilent() { return true; }
    }

    private record Track(DeferredHolder<SoundEvent, SoundEvent> sound, Source source, Mix mix) {}

    private static final List<Track> TRACKS = new ArrayList<>();
    private static final Loop[] PLAYING = new Loop[16];

    private Ambience() {}

    private static void add(DeferredHolder<SoundEvent, SoundEvent> sound, Source s) { TRACKS.add(new Track(sound, s, new Mix())); }

    private static float speed() { return Mth.sqrt(ClientSky.wind[0] * ClientSky.wind[0] + ClientSky.wind[2] * ClientSky.wind[2]); }

    /** Ile dźwięku dociera przez ściany. */
    private static float open() { return 0.28f + 0.72f * FogFx.outside(); }

    static {
        add(ModSounds.WIND, (m, c) -> m.set((speed() - 6) / 26 * open(), 0.75 + speed() / 90));
        add(ModSounds.HOWL, (m, c) -> m.set((speed() - 19) / 30 * open(), 0.75 + speed() / 110));
        add(ModSounds.DOWNPOUR, (m, c) -> m.set(Math.max(0, ClientSky.rain - 0.25f) * 1.1 * open(), 1));
        add(ModSounds.HAIL, (m, c) -> m.set(ClientSky.hail * 1.1 * open(), 1));
        add(ModSounds.QUAKE, (m, c) -> m.set(FogFx.quake() * 1.5, 1));
        add(ModSounds.TORNADO, (m, c) -> {
            m.set(0, 1);
            for (Storm s : ClientSky.storms()) {
                if (s.kind() != Kind.TORNADO) continue;
                double range = 170 + s.level() * 45, k = 1 - Math.max(0, s.distance(c.x, c.z) - s.size() * 2) / range;
                if (k <= 0) continue;
                double v = k * k * (0.55 + 0.17 * s.level()) * Math.min(1, s.power() * 1.6) * (0.5 + 0.5 * open());
                if (v > m.volume) {
                    m.set(v, 1.12 - 0.06 * s.level());
                    m.from(s.x() - c.x, s.z() - c.z);
                }
            }
        });
        add(ModSounds.FIRE_ROAR, (m, c) -> {
            int[] s = Fx.spots();
            double sum = 0, dx = 0, dz = 0;
            for (int i = 0; i < s.length; i += 4) {
                double x = s[i] * 4 + 2 - c.x, z = s[i + 2] * 4 + 2 - c.z, w = s[i + 3] / (60 + x * x + z * z);
                sum += w;
                dx += x * w;
                dz += z * w;
            }
            m.set(Math.sqrt(sum) * 0.95, 1);
            if (sum > 0) m.from(dx, dz);
        });
        add(ModSounds.WATER_ROAR, (m, c) -> {
            ClientFlood f = ClientFlood.current();
            double sum = 0, dx = 0, dz = 0;
            if (f != null) {
                for (int i = -5; i <= 5; i++) {
                    for (int j = -5; j <= 5; j++) {
                        int x = (int) c.x + i * 14, z = (int) c.z + j * 14;
                        if (Float.isNaN(f.surface(x, z))) continue;
                        double v = Math.hypot(f.flowX(x, z), f.flowZ(x, z)), w = Math.max(0, v - 1.4) / (90 + (i * i + j * j) * 196) * 14;
                        sum += w;
                        dx += i * w;
                        dz += j * w;
                    }
                }
            }
            m.set(Math.sqrt(sum) * 0.62, 0.95);
            if (sum > 0) m.from(dx, dz);
        });
    }

    static void tick(Minecraft mc) {
        if (mc.level == null || mc.player == null || mc.isPaused()) return;
        Vec3 c = FogFx.camera().getPosition();
        for (int i = 0; i < TRACKS.size(); i++) {
            Loop l = PLAYING[i];
            if (l != null && !l.isStopped() && mc.getSoundManager().isActive(l)) continue;
            Track t = TRACKS.get(i);
            t.source.measure(t.mix, c);
            if (t.mix.volume < 0.03f || ClientSky.ticks % 10 != 0) continue;
            PLAYING[i] = new Loop(t.sound.get(), t.source);
            mc.getSoundManager().play(PLAYING[i]);
        }
    }
}
