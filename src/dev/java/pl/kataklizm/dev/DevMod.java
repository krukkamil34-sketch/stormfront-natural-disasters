package pl.kataklizm.dev;

import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.datafixers.util.Pair;
import com.mojang.logging.LogUtils;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import org.slf4j.Logger;
import pl.kataklizm.sim.Storm;
import pl.kataklizm.world.WorldWeather;

import java.util.function.Predicate;

import static com.mojang.brigadier.arguments.FloatArgumentType.floatArg;
import static com.mojang.brigadier.arguments.FloatArgumentType.getFloat;

/** Komendy pomocnicze dla automatycznych testów. */
@Mod("kataklizmdev")
public class DevMod {
    static final Logger LOG = LogUtils.getLogger();

    public DevMod(IEventBus bus) {
        NeoForge.EVENT_BUS.addListener(this::commands);
    }

    private void commands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("dev")
                .then(Commands.literal("biome").then(Commands.argument("id", StringArgumentType.greedyString())
                        .executes(c -> biome(c.getSource(), StringArgumentType.getString(c, "id")))))
                // Równy, otwarty teren z danym biomem w promieniu 90 bloków.
                .then(Commands.literal("open").then(Commands.argument("rough", IntegerArgumentType.integer(1, 60)).then(Commands.argument("id", StringArgumentType.greedyString())
                        .executes(c -> open(c.getSource(), StringArgumentType.getString(c, "id"), IntegerArgumentType.getInteger(c, "rough"))))))
                .then(Commands.literal("coast").executes(c -> coast(c.getSource())))
                // Kamera: odległość od zjawiska, wysokość nad ziemią, strona świata (0 = kamera na północ od niego), wysokość celu nad ziemią.
                .then(Commands.literal("cam").then(Commands.argument("d", floatArg()).then(Commands.argument("h", floatArg()).then(Commands.argument("a", floatArg())
                        .then(Commands.argument("t", floatArg()).executes(c -> camera(c.getSource(), getFloat(c, "d"), getFloat(c, "h"), getFloat(c, "a"), getFloat(c, "t")))))))));
    }

    private static Predicate<Holder<Biome>> matcher(String id) {
        if (id.startsWith("#")) {
            TagKey<Biome> tag = TagKey.create(Registries.BIOME, ResourceLocation.parse(id.substring(1)));
            return b -> b.is(tag);
        }
        ResourceLocation key = ResourceLocation.parse(id);
        return b -> b.is(key);
    }

    private static int go(CommandSourceStack source, String what, int x, int z, float yaw) {
        ServerLevel level = source.getLevel();
        level.getChunk(x >> 4, z >> 4);
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
        LOG.info("[TEST] {} przy {} {} {}", what, x, y, z);
        ServerPlayer player = source.getPlayer();
        if (player != null) player.teleportTo(level, x + 0.5, y, z + 0.5, yaw, 0);
        return 1;
    }

    private static int biome(CommandSourceStack source, String id) {
        Pair<BlockPos, Holder<Biome>> found = source.getLevel().findClosestBiome3d(matcher(id), BlockPos.containing(source.getPosition()), 6400, 32, 64);
        if (found == null) {
            LOG.error("[TEST] nie znaleziono biomu {}", id);
            return 0;
        }
        return go(source, "biom " + id, found.getFirst().getX(), found.getFirst().getZ(), 0);
    }

    private static int height(ServerLevel level, int x, int z) {
        return level.getChunkSource().getGenerator().getBaseHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG, level, level.getChunkSource().randomState());
    }

    private static Holder<Biome> at(ServerLevel level, int x, int z) {
        return level.getUncachedNoiseBiome(x >> 2, 70 >> 2, z >> 2);
    }

    private static int open(CommandSourceStack source, String id, int rough) {
        ServerLevel level = source.getLevel();
        Predicate<Holder<Biome>> test = matcher(id);
        for (int ring = 0; ring < 60; ring++) {
            for (int k = 0; k < Math.max(1, ring * 8); k++) {
                double a = Math.PI * 2 * k / Math.max(1, ring * 8);
                int x = (int) (Math.cos(a) * ring * 90), z = (int) (Math.sin(a) * ring * 90);
                if (!test.test(at(level, x, z))) continue;
                int hits = 0, low = 999, high = -999;
                for (int i = 0; i < 16; i++) {
                    double b = Math.PI * 2 * i / 8;
                    int r = i < 8 ? 50 : 95, px = x + (int) (Math.cos(b) * r), pz = z + (int) (Math.sin(b) * r);
                    if (test.test(at(level, px, pz))) hits++;
                    else if (hits < i - 2) break;
                }
                if (hits < 14) continue;
                for (int i = 0; i < 24; i++) {
                    double b = Math.PI * 2 * i / 8;
                    int r = 30 * (1 + i / 8), h = height(level, x + (int) (Math.cos(b) * r), z + (int) (Math.sin(b) * r));
                    low = Math.min(low, h);
                    high = Math.max(high, h);
                }
                if (low < 63 || high - low > rough) continue;
                return go(source, "teren " + id + " (roznica " + (high - low) + ")", x, z, 0);
            }
        }
        LOG.error("[TEST] nie znaleziono terenu {}", id);
        return 0;
    }

    /** Niski brzeg morza: gracz staje na lądzie twarzą do wody. */
    private static int coast(CommandSourceStack source) {
        ServerLevel level = source.getLevel();
        for (int ring = 0; ring < 80; ring++) {
            for (int k = 0; k < Math.max(1, ring * 6); k++) {
                double a = Math.PI * 2 * k / Math.max(1, ring * 6);
                int x = (int) (Math.cos(a) * ring * 80), z = (int) (Math.sin(a) * ring * 80), h = height(level, x, z);
                if (h < 64 || h > 68) continue;
                for (int i = 0; i < 8; i++) {
                    double b = Math.PI * i / 4, c = Math.cos(b), s = Math.sin(b);
                    if (height(level, x + (int) (c * 100), z + (int) (s * 100)) > 52 || height(level, x + (int) (c * 60), z + (int) (s * 60)) > 58 || height(level, x + (int) (c * 200), z + (int) (s * 200)) > 52) continue;
                    if (!at(level, x + (int) (c * 200), z + (int) (s * 200)).is(BiomeTags.IS_OCEAN)) continue;
                    int in = height(level, x - (int) (c * 60), z - (int) (s * 60)), far = height(level, x - (int) (c * 110), z - (int) (s * 110));
                    if (in < 63 || in > 70 || far < 63 || far > 74) continue;
                    return go(source, "wybrzeze", x, z, (float) Math.toDegrees(b) - 90);
                }
            }
        }
        LOG.error("[TEST] nie znaleziono wybrzeza");
        return 0;
    }

    private static int camera(CommandSourceStack source, float d, float h, float compass, float target) {
        ServerLevel level = source.getLevel();
        ServerPlayer player = source.getPlayer();
        var storms = WorldWeather.get(level).storms();
        if (player == null || storms.isEmpty()) {
            LOG.error("[TEST] kamera: brak zjawiska");
            return 0;
        }
        Storm s = storms.getLast();
        double a = Math.toRadians(compass - 90), x = s.x() + Math.cos(a) * d, z = s.z() + Math.sin(a) * d;
        level.getChunk((int) Math.floor(x) >> 4, (int) Math.floor(z) >> 4);
        int ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, (int) Math.floor(x), (int) Math.floor(z));
        double y = ground + h, dx = s.x() - x, dz = s.z() - z, dy = s.y() + target - y - 1.6;
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz)), pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.max(0.1, Math.hypot(dx, dz))));
        player.teleportTo(level, x, y, z, yaw, Math.max(-89, Math.min(89, pitch)));
        LOG.info("[TEST] {} sila {} moc {} wiek {} przy {} {} {}, kamera {} {} {}", s.kind().id, s.level(), String.format("%.2f", s.power()), s.age(), (int) s.x(), (int) s.y(), (int) s.z(), (int) x, (int) y, (int) z);
        return 1;
    }
}
