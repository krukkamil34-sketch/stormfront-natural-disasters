package pl.kataklizm.dev;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldDimensions;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Function;

/** Wykonuje scenariusz: tworzy świat, wpisuje komendy, czeka i robi zrzuty ekranu. */
@Mod(value = "kataklizmdev", dist = Dist.CLIENT)
public class DevClient {
    private List<String> script = List.of();
    private int line, wait, chunkWait, idle, frames;
    private String shot;

    public DevClient(IEventBus bus) throws IOException {
        String path = System.getProperty("kataklizm.scenario");
        if (path == null || !Files.exists(Path.of(path))) return;
        script = Files.readAllLines(Path.of(path)).stream().map(String::trim)
                .filter(s -> !s.isEmpty() && !s.startsWith("#")).toList();
        NeoForge.EVENT_BUS.addListener(this::tick);
        NeoForge.EVENT_BUS.addListener(this::frame);
    }

    private void tick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getOverlay() != null || shot != null) return;
        if (wait > 0) {
            wait--;
            return;
        }
        if (chunkWait > 0) {
            chunkWait--;
            idle = mc.levelRenderer.hasRenderedAllSections() ? idle + 1 : 0;
            if (idle > 30) chunkWait = 0;
            if (chunkWait > 0) return;
        }
        if (line >= script.size()) return;
        String[] a = script.get(line).split(" ", 2);
        if (a[0].equals("world")) {
            if (!(mc.screen instanceof TitleScreen)) return;
        } else if (mc.player == null || mc.level == null) {
            return;
        }
        line++;
        DevMod.LOG.info("[TEST] > {}", script.get(line - 1));
        switch (a[0]) {
            case "world" -> world(mc, a[1].split(" "));
            case "wait" -> wait = Integer.parseInt(a[1]);
            case "chunks" -> {
                chunkWait = Integer.parseInt(a[1]);
                idle = 0;
            }
            case "cmd" -> mc.player.connection.sendCommand(a[1]);
            case "hud" -> mc.options.hideGui = a[1].equals("off");
            case "fly" -> {
                mc.player.getAbilities().flying = a[1].equals("on");
                mc.player.onUpdateAbilities();
            }
            case "use" -> mc.gameMode.useItem(mc.player, net.minecraft.world.InteractionHand.MAIN_HAND);
            case "close" -> mc.setScreen(null);
            // click x y: kliknięcie w otwartym oknie, współrzędne w ułamkach okna
            case "click" -> {
                String[] c = a[1].split(" ");
                double x = Double.parseDouble(c[0]) * mc.getWindow().getGuiScaledWidth(), y = Double.parseDouble(c[1]) * mc.getWindow().getGuiScaledHeight();
                if (mc.screen != null) {
                    mc.screen.mouseClicked(x, y, 0);
                    mc.screen.mouseReleased(x, y, 0);
                }
            }
            case "distance" -> mc.options.renderDistance().set(Integer.parseInt(a[1]));
            case "shot" -> {
                shot = a[1];
                frames = 0;
            }
            case "stats" -> {
                var server = mc.getSingleplayerServer();
                if (server != null) DevMod.LOG.info("[TEST] {}: serwer {} ms/tick, fps {}", a.length > 1 ? a[1] : "",
                        String.format("%.2f", server.getAverageTickTimeNanos() / 1e6), mc.getFps());
                if (server != null) DevMod.LOG.info("[TEST] {}", mc.levelRenderer.getEntityStatistics());
            }
            case "quit" -> mc.stop();
            default -> DevMod.LOG.error("[TEST] nieznane polecenie {}", a[0]);
        }
    }

    private void frame(RenderFrameEvent.Post event) {
        if (shot == null || ++frames < 3) return;
        Path dir = Minecraft.getInstance().gameDirectory.toPath().resolve("shots");
        try (NativeImage image = Screenshot.takeScreenshot(Minecraft.getInstance().getMainRenderTarget())) {
            Files.createDirectories(dir);
            image.writeToFile(dir.resolve(shot + ".png"));
            DevMod.LOG.info("[TEST] zrzut {}", shot);
        } catch (IOException e) {
            DevMod.LOG.error("[TEST] zrzut nie wyszedl", e);
        }
        shot = null;
    }

    /** world nazwa seed normal|flat survival|creative|spectator */
    private static void world(Minecraft mc, String[] a) {
        GameRules rules = new GameRules();
        LevelSettings settings = new LevelSettings(a[0], GameType.byName(a[3]), false, Difficulty.NORMAL, true, rules, WorldDataConfiguration.DEFAULT);
        WorldOptions options = new WorldOptions(Long.parseLong(a[1]), true, false);
        Function<RegistryAccess, WorldDimensions> dims = a[2].equals("flat")
                ? r -> r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions()
                : WorldPresets::createNormalWorldDimensions;
        mc.createWorldOpenFlows().createFreshLevel(a[0], settings, options, dims, mc.screen);
    }
}
