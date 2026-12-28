package pl.kataklizm.net;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.codec.StreamDecoder;
import net.minecraft.network.codec.StreamMemberEncoder;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import pl.kataklizm.Kataklizm;
import pl.kataklizm.client.ClientNet;
import pl.kataklizm.sim.Kind;
import pl.kataklizm.sim.Storm;
import pl.kataklizm.sim.Weather;
import pl.kataklizm.world.ServerNet;

import java.util.ArrayList;
import java.util.List;

/** Wszystkie pakiety moda. */
public final class Net {
    private Net() {}

    private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> type(String id) {
        return new CustomPacketPayload.Type<>(Kataklizm.id(id));
    }

    private static <T extends CustomPacketPayload> StreamCodec<FriendlyByteBuf, T> codec(StreamMemberEncoder<FriendlyByteBuf, T> write, StreamDecoder<FriendlyByteBuf, T> read) {
        return CustomPacketPayload.codec(write, read);
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar r = event.registrar("2");
        r.playToClient(Sky.TYPE, Sky.CODEC, (p, c) -> c.enqueueWork(() -> ClientNet.sky(p)));
        r.playToClient(Torn.TYPE, Torn.CODEC, (p, c) -> c.enqueueWork(() -> ClientNet.torn(p)));
        r.playToClient(Fires.TYPE, Fires.CODEC, (p, c) -> c.enqueueWork(() -> ClientNet.fires(p)));
        r.playToClient(Alert.TYPE, Alert.CODEC, (p, c) -> c.enqueueWork(() -> ClientNet.alert(p)));
        r.playToClient(Shake.TYPE, Shake.CODEC, (p, c) -> c.enqueueWork(() -> ClientNet.shake(p)));
        r.playToClient(Water.TYPE, Water.CODEC, (p, c) -> c.enqueueWork(() -> ClientNet.water(p)));
        r.playToClient(Open.TYPE, Open.CODEC, (p, c) -> c.enqueueWork(() -> ClientNet.open(p)));
        r.playToServer(Summon.TYPE, Summon.CODEC, (p, c) -> c.enqueueWork(() -> ServerNet.summon(p, (ServerPlayer) c.player())));
    }

    /** Pogoda i wszystkie trwające klęski. */
    public record Sky(float[] weather, long dayTime, int yearDays, List<Storm> storms) implements CustomPacketPayload {
        public static final Type<Sky> TYPE = Net.type("sky");
        public static final StreamCodec<FriendlyByteBuf, Sky> CODEC = codec(Sky::write, Sky::read);

        private void write(FriendlyByteBuf b) {
            for (float f : weather) b.writeFloat(f);
            b.writeVarLong(dayTime);
            b.writeVarInt(yearDays);
            b.writeVarInt(storms.size());
            for (Storm s : storms) {
                b.writeByte(s.kind().ordinal());
                b.writeVarInt(s.id());
                b.writeByte(s.level());
                b.writeInt(s.seed());
                b.writeVarInt(s.age());
                b.writeVarInt(s.life());
                b.writeDouble(s.x());
                b.writeDouble(s.y());
                b.writeDouble(s.z());
                for (float f : new float[]{s.vx(), s.vz(), s.size(), s.wind(), s.dirX(), s.dirZ(), s.power(), s.a(), s.b(), s.c()}) b.writeFloat(f);
                b.writeInt(s.tint());
            }
        }

        private static Sky read(FriendlyByteBuf b) {
            float[] w = new float[Weather.SIZE];
            for (int i = 0; i < w.length; i++) w[i] = b.readFloat();
            long day = b.readVarLong();
            int year = b.readVarInt(), n = b.readVarInt();
            List<Storm> list = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                list.add(new Storm(Kind.ALL[b.readByte()], b.readVarInt(), b.readByte(), b.readInt(), b.readVarInt(), b.readVarInt(),
                        b.readDouble(), b.readDouble(), b.readDouble(), b.readFloat(), b.readFloat(), b.readFloat(), b.readFloat(),
                        b.readFloat(), b.readFloat(), b.readFloat(), b.readFloat(), b.readFloat(), b.readFloat(), b.readInt()));
            }
            return new Sky(w, day, year, list);
        }

        @Override
        public Type<Sky> type() { return TYPE; }
    }

    /** Bloki wyrwane przed chwilą. Gracz widzi z nich lecące szczątki. */
    public record Torn(byte cause, long[] pos, int[] state) implements CustomPacketPayload {
        public static final byte WIND = 0, WATER = 1, COLLAPSE = 2, FIRE = 3;
        public static final Type<Torn> TYPE = Net.type("torn");
        public static final StreamCodec<FriendlyByteBuf, Torn> CODEC = codec((p, b) -> {
            b.writeByte(p.cause);
            b.writeVarInt(p.pos.length);
            for (int i = 0; i < p.pos.length; i++) {
                b.writeLong(p.pos[i]);
                b.writeVarInt(p.state[i]);
            }
        }, b -> {
            byte cause = b.readByte();
            int n = b.readVarInt();
            long[] pos = new long[n];
            int[] state = new int[n];
            for (int i = 0; i < n; i++) {
                pos[i] = b.readLong();
                state[i] = b.readVarInt();
            }
            return new Torn(cause, pos, state);
        });

        @Override
        public Type<Torn> type() { return TYPE; }
    }

    /** Ogniska pożaru w polach 4x4: x, y, z i siła, po cztery liczby. */
    public record Fires(int[] spots) implements CustomPacketPayload {
        public static final Type<Fires> TYPE = Net.type("fires");
        public static final StreamCodec<FriendlyByteBuf, Fires> CODEC = codec((p, b) -> b.writeVarIntArray(p.spots), b -> new Fires(b.readVarIntArray()));

        @Override
        public Type<Fires> type() { return TYPE; }
    }

    /** Ostrzeżenie. seconds: przybliżony czas do uderzenia, -1 = odwołanie alarmu. */
    public record Alert(byte kind, byte level, double x, double z, int seconds) implements CustomPacketPayload {
        public static final Type<Alert> TYPE = Net.type("alert");
        public static final StreamCodec<FriendlyByteBuf, Alert> CODEC = codec((p, b) -> {
            b.writeByte(p.kind);
            b.writeByte(p.level);
            b.writeDouble(p.x);
            b.writeDouble(p.z);
            b.writeInt(p.seconds);
        }, b -> new Alert(b.readByte(), b.readByte(), b.readDouble(), b.readDouble(), b.readInt()));

        @Override
        public Type<Alert> type() { return TYPE; }
    }

    /** Drżenie ziemi: siła 0..1 i czas w tickach; quake = trzęsienie z dźwiękiem. */
    public record Shake(float power, int ticks, boolean quake) implements CustomPacketPayload {
        public static final Type<Shake> TYPE = Net.type("shake");
        public static final StreamCodec<FriendlyByteBuf, Shake> CODEC = codec((p, b) -> {
            b.writeFloat(p.power);
            b.writeVarInt(p.ticks);
            b.writeBoolean(p.quake);
        }, b -> new Shake(b.readFloat(), b.readVarInt(), b.readBoolean()));

        @Override
        public Type<Shake> type() { return TYPE; }
    }

    /**
     * Stan wody powodziowej. surf: wysokość lustra względem ref w 1/64 bloku (DRY = sucho),
     * vx, vz: prędkość w 0,2 m/s, mud: błoto 0..100, a z ustawionym najstarszym bitem spokojna woda (nierysowana).
     */
    public record Water(int id, int ox, int oz, int w, int h, float ref, int interval, short[] surf, byte[] vx, byte[] vz, byte[] mud) implements CustomPacketPayload {
        public static final short DRY = Short.MIN_VALUE;
        public static final Type<Water> TYPE = Net.type("water");
        public static final StreamCodec<FriendlyByteBuf, Water> CODEC = codec(Water::write, Water::read);

        private void write(FriendlyByteBuf b) {
            b.writeVarInt(id);
            b.writeInt(ox);
            b.writeInt(oz);
            b.writeVarInt(w);
            b.writeVarInt(h);
            b.writeFloat(ref);
            b.writeVarInt(interval);
            for (int z = 0; z < h; z++) {
                int from = w, to = -1;
                for (int x = 0; x < w; x++) {
                    if (surf[z * w + x] == DRY) continue;
                    if (from == w) from = x;
                    to = x;
                }
                b.writeVarInt(from);
                b.writeVarInt(to + 1);
                int last = 0;
                for (int x = from; x <= to; x++) {
                    int i = z * w + x;
                    if (surf[i] == DRY) {
                        b.writeVarInt(0);
                        continue;
                    }
                    // Różnica względem sąsiada: zwykle jeden bajt.
                    int d = surf[i] - last;
                    last = surf[i];
                    b.writeVarInt(((d << 1) ^ (d >> 31)) + 1);
                    b.writeByte(vx[i]);
                    b.writeByte(vz[i]);
                    b.writeByte(mud[i]);
                }
            }
        }

        private static Water read(FriendlyByteBuf b) {
            int id = b.readVarInt(), ox = b.readInt(), oz = b.readInt(), w = b.readVarInt(), h = b.readVarInt();
            float ref = b.readFloat();
            int interval = b.readVarInt(), n = w * h;
            if (w > 512 || h > 512) throw new IllegalArgumentException("Zbyt duży obszar wody");
            short[] surf = new short[n];
            byte[] vx = new byte[n], vz = new byte[n], mud = new byte[n];
            java.util.Arrays.fill(surf, DRY);
            for (int z = 0; z < h; z++) {
                int from = b.readVarInt(), to = b.readVarInt(), last = 0;
                for (int x = from; x < to; x++) {
                    int i = z * w + x, v = b.readVarInt();
                    if (v == 0) continue;
                    v--;
                    last += (v >>> 1) ^ -(v & 1);
                    surf[i] = (short) last;
                    vx[i] = b.readByte();
                    vz[i] = b.readByte();
                    mud[i] = b.readByte();
                }
            }
            return new Water(id, ox, oz, w, h, ref, interval, surf, vx, vz, mud);
        }

        /** Koniec powodzi. */
        public static Water end(int id) { return new Water(id, 0, 0, 0, 0, 0, 1, new short[0], new byte[0], new byte[0], new byte[0]); }

        @Override
        public Type<Water> type() { return TYPE; }
    }

    /** Otwarcie okna u gracza: 0 konsola, 1 radar. */
    public record Open(byte screen, boolean control) implements CustomPacketPayload {
        public static final Type<Open> TYPE = Net.type("open");
        public static final StreamCodec<FriendlyByteBuf, Open> CODEC = codec((p, b) -> {
            b.writeByte(p.screen);
            b.writeBoolean(p.control);
        }, b -> new Open(b.readByte(), b.readBoolean()));

        @Override
        public Type<Open> type() { return TYPE; }
    }

    /** Polecenie z konsoli. kind = -1 zatrzymuje wszystko. heading w radianach, NaN = losowo. */
    public record Summon(byte kind, byte level, float distance, float heading) implements CustomPacketPayload {
        public static final Type<Summon> TYPE = Net.type("summon");
        public static final StreamCodec<FriendlyByteBuf, Summon> CODEC = codec((p, b) -> {
            b.writeByte(p.kind);
            b.writeByte(p.level);
            b.writeFloat(p.distance);
            b.writeFloat(p.heading);
        }, b -> new Summon(b.readByte(), b.readByte(), b.readFloat(), b.readFloat()));

        @Override
        public Type<Summon> type() { return TYPE; }
    }
}
