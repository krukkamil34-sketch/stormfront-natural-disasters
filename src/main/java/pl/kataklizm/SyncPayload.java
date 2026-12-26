package pl.kataklizm;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import pl.kataklizm.physics.Kind;
import pl.kataklizm.physics.Snapshot;

import java.util.ArrayList;
import java.util.List;

public record SyncPayload(List<Snapshot> list) implements CustomPacketPayload {
    public static final Type<SyncPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(Kataklizm.MODID, "sync"));
    public static final StreamCodec<FriendlyByteBuf, SyncPayload> CODEC = StreamCodec.of(
            (buf, p) -> {
                buf.writeVarInt(p.list.size());
                for (Snapshot s : p.list) {
                    buf.writeEnum(s.kind());
                    buf.writeVarInt(s.id());
                    buf.writeVarInt(s.level());
                    for (double d : new double[]{s.x(), s.y(), s.z(), s.mx(), s.mz(), s.radius(), s.vmax(), s.dx(), s.dz(), s.envelope()}) {
                        buf.writeDouble(d);
                    }
                }
            },
            buf -> {
                int n = buf.readVarInt();
                List<Snapshot> list = new ArrayList<>();
                for (int i = 0; i < n; i++) {
                    Kind kind = buf.readEnum(Kind.class);
                    int id = buf.readVarInt(), level = buf.readVarInt();
                    list.add(new Snapshot(kind, id, level, buf.readDouble(), buf.readDouble(), buf.readDouble(),
                            buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readDouble(),
                            buf.readDouble(), buf.readDouble(), buf.readDouble()));
                }
                return new SyncPayload(list);
            });

    @Override
    public Type<SyncPayload> type() { return TYPE; }
}
