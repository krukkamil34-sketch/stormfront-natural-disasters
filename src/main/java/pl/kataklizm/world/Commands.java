package pl.kataklizm.world;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import pl.kataklizm.sim.Climate;
import pl.kataklizm.sim.Kind;
import pl.kataklizm.sim.Storm;
import pl.kataklizm.sim.Weather;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

/** /kataklizm start|stop|stan|pogoda */
public final class Commands {
    private Commands() {}

    public static void register(CommandDispatcher<CommandSourceStack> d) {
        LiteralArgumentBuilder<CommandSourceStack> start = literal("start");
        for (Kind k : Kind.ALL) {
            start.then(literal(k.id)
                    .executes(c -> start(c.getSource(), k, 3, 0, Float.NaN))
                    .then(argument("sila", IntegerArgumentType.integer(k.min, 5))
                            .executes(c -> start(c.getSource(), k, IntegerArgumentType.getInteger(c, "sila"), 0, Float.NaN))
                            .then(argument("odleglosc", FloatArgumentType.floatArg(0, 500))
                                    .executes(c -> start(c.getSource(), k, IntegerArgumentType.getInteger(c, "sila"), FloatArgumentType.getFloat(c, "odleglosc"), Float.NaN))
                                    .then(argument("kierunek", FloatArgumentType.floatArg(0, 360))
                                            .executes(c -> start(c.getSource(), k, IntegerArgumentType.getInteger(c, "sila"), FloatArgumentType.getFloat(c, "odleglosc"),
                                                    // Kompas: 0 = na północ, 90 = na wschód.
                                                    (float) Math.toRadians(FloatArgumentType.getFloat(c, "kierunek") - 90)))))));
        }
        LiteralArgumentBuilder<CommandSourceStack> weather = literal("pogoda");
        for (Weather.Regime r : Weather.Regime.values()) {
            weather.then(literal(r.id).executes(c -> {
                world(c.getSource()).setRegime(r, true);
                c.getSource().sendSuccess(() -> Component.translatable("kataklizm.regime." + r.id), true);
                return 1;
            }));
        }
        d.register(literal("kataklizm").requires(s -> s.hasPermission(2))
                .then(start)
                .then(weather)
                .then(literal("stop").executes(c -> {
                    int n = world(c.getSource()).stopAll();
                    c.getSource().sendSuccess(() -> Component.translatable("kataklizm.stopped", n), true);
                    return n;
                }))
                .then(literal("stan").executes(c -> status(c.getSource()))));
    }

    private static WorldWeather world(CommandSourceStack s) throws CommandSyntaxException {
        ServerLevel level = s.getLevel();
        if (!WorldWeather.supports(level)) throw new SimpleCommandExceptionType(Component.translatable("kataklizm.fail.dimension")).create();
        return WorldWeather.get(level);
    }

    private static int start(CommandSourceStack s, Kind k, int level, float distance, float heading) throws CommandSyntaxException {
        String problem = world(s).start(new Disaster.Order(k, level, s.getPosition(), distance, heading));
        if (problem != null) {
            s.sendFailure(Component.translatable("kataklizm.fail." + problem));
            return 0;
        }
        s.sendSuccess(() -> Component.translatable("kataklizm.started", Component.translatable("kataklizm.kind." + k.id), level), true);
        return 1;
    }

    private static int status(CommandSourceStack s) throws CommandSyntaxException {
        WorldWeather w = world(s);
        Vec3 p = s.getPosition();
        float[] v = w.windAt(p.x, p.y + 1.6, p.z);
        s.sendSuccess(() -> Component.translatable("kataklizm.status", Component.translatable("kataklizm.regime." + w.regime().id),
                String.format("%.1f", w.temperature(p.x, p.y, p.z)), Math.round(w.pressure(p.x, p.z)), Math.round(w.now.humidity * 100),
                String.format("%.1f", Math.hypot(v[0], v[2])), Climate.beaufort((float) Math.hypot(v[0], v[2]))), false);
        for (Storm storm : w.storms()) {
            s.sendSuccess(() -> Component.translatable("kataklizm.status.storm", Component.translatable("kataklizm.kind." + storm.kind().id), storm.level(),
                    Math.round(storm.distance(p.x, p.z)), Math.max(0, storm.life() - storm.age()) / 20), false);
        }
        return w.storms().size();
    }
}
