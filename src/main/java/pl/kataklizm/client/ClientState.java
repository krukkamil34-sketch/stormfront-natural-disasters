package pl.kataklizm.client;

import pl.kataklizm.SyncPayload;
import pl.kataklizm.physics.Snapshot;

import java.util.List;

/** Ostatni stan klęsk z serwera. */
public final class ClientState {
    private ClientState() {}

    static List<Snapshot> list = List.of();
    static int staleTicks;

    public static void accept(SyncPayload payload) {
        list = payload.list();
        staleTicks = 0;
    }

    static void clear() { list = List.of(); }
}
