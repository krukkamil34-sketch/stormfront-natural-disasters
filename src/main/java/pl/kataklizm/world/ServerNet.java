package pl.kataklizm.world;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import pl.kataklizm.Config;
import pl.kataklizm.net.Net;
import pl.kataklizm.sim.Kind;

/** Obsługa pakietów od graczy. Serwer sam sprawdza uprawnienia, nie ufa temu, co widać w oknie. */
public final class ServerNet {
    private ServerNet() {}

    public static boolean mayControl(ServerPlayer p) {
        return Config.ANYONE.get() || p.isCreative() || p.hasPermissions(2) || p.getServer() != null && p.getServer().isSingleplayerOwner(p.getGameProfile());
    }

    public static void summon(Net.Summon msg, ServerPlayer p) {
        if (!mayControl(p)) {
            p.displayClientMessage(Component.translatable("kataklizm.no_permission"), true);
            return;
        }
        ServerLevel level = p.serverLevel();
        if (!WorldWeather.supports(level)) {
            p.displayClientMessage(Component.translatable("kataklizm.fail.dimension"), true);
            return;
        }
        WorldWeather world = WorldWeather.get(level);
        if (msg.kind() < 0) {
            p.displayClientMessage(Component.translatable("kataklizm.stopped", world.stopAll()), true);
            return;
        }
        if (msg.kind() >= Kind.ALL.length) return;
        float distance = Float.isFinite(msg.distance()) ? Math.max(0, Math.min(500, msg.distance())) : 0;
        String problem = world.start(new Disaster.Order(Kind.ALL[msg.kind()], msg.level(), p.position(), distance, msg.heading()));
        if (problem != null) p.displayClientMessage(Component.translatable("kataklizm.fail." + problem), false);
    }
}
