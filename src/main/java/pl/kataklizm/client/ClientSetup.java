package pl.kataklizm.client;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.common.NeoForge;
import pl.kataklizm.Kataklizm;
import pl.kataklizm.physics.HurricaneProfile;
import pl.kataklizm.physics.Kind;
import pl.kataklizm.physics.Snapshot;
import pl.kataklizm.physics.TornadoShape;
import pl.kataklizm.server.WindEffects;

@Mod(value = Kataklizm.MODID, dist = Dist.CLIENT)
public class ClientSetup {
    static float heardWind;
    private static boolean inEye;
    private static float fog, shake;
    private static float[] fogColor = {0.5f, 0.5f, 0.5f};
    private static WindSound sound;

    public ClientSetup(IEventBus modBus) {
        modBus.addListener((RegisterGuiLayersEvent e) -> e.registerAboveAll(
                ResourceLocation.fromNamespaceAndPath(Kataklizm.MODID, "hud"), ClientSetup::hud));
        NeoForge.EVENT_BUS.addListener(ClientSetup::tick);
        NeoForge.EVENT_BUS.addListener(TornadoRenderer::render);
        NeoForge.EVENT_BUS.addListener(HurricaneRenderer::render);
        NeoForge.EVENT_BUS.addListener(WaveRenderer::render);
        NeoForge.EVENT_BUS.addListener(SkyRenderer::render);
        NeoForge.EVENT_BUS.addListener(ClientSetup::renderFog);
        NeoForge.EVENT_BUS.addListener(ClientSetup::fogColor);
        NeoForge.EVENT_BUS.addListener(ClientSetup::camera);
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut e) -> {
            ClientState.clear();
            SkyRenderer.clear();
            firstSeen.clear();
        });
    }

    private static void tick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        LocalPlayer player = mc.player;
        if (level == null || player == null || mc.isPaused()) return;
        if (++ClientState.staleTicks > 120) ClientState.clear();

        float wind = 0, newFog = 0, newShake = 0, waterRoar = 0;
        boolean overworld = level.dimension() == net.minecraft.world.level.Level.OVERWORLD;
        for (Snapshot s : overworld ? ClientState.list : java.util.List.<Snapshot>of()) {
            double[] w = s.wind(player.getX(), player.getY(), player.getZ(), level.getGameTime());
            double speed = Math.hypot(w[0], w[2]);
            double exposure = WindEffects.exposure(player, w);
            wind = Math.max(wind, (float) (speed * Math.max(0.35, exposure)));
            push(player, w, speed, exposure);
            double dist = Math.hypot(player.getX() - s.x(), player.getZ() - s.z());
            boolean sky = level.canSeeSky(player.blockPosition().above());
            switch (s.kind()) {
                case TORNADO -> {
                    tornado(level, s);
                    newShake = Math.max(newShake, (float) (Math.max(0, 1 - dist / (s.radius() * 6)) * s.vmax() / 98));
                }
                case HURRICANE -> {
                    HurricaneProfile profile = HurricaneProfile.of(s.level());
                    // W oku cyklonu przestaje padać i wychodzi słońce.
                    if (dist < profile.eye()) {
                        level.setRainLevel(0);
                        level.setThunderLevel(0);
                        inEye = true;
                    } else if (inEye) {
                        level.setRainLevel(1);
                        level.setThunderLevel(1);
                        inEye = false;
                    }
                    if (speed > 30) spray(level, player, w, speed);
                    if (speed > 10) {
                        streaks(level, player, w, ParticleTypes.RAIN, (int) speed);
                        newFog = Math.max(newFog, color((float) Math.min(0.75, speed / 80), 0.35f, 0.38f, 0.42f, newFog));
                        newShake = Math.max(newShake, (float) Math.max(0, speed - 40) / 100);
                    }
                }
                case BLIZZARD -> {
                    if (speed > 1) {
                        streaks(level, player, w, ParticleTypes.SNOWFLAKE, (int) speed * 4);
                        float white = (float) Math.min(0.95, speed / 28) * (sky ? 1f : 0.3f);
                        newFog = Math.max(newFog, color(white, 0.85f, 0.87f, 0.9f, newFog));
                    }
                }
                case WILDFIRE -> {
                    smoke(level, player, s);
                    // Dym snuje się z wiatrem.
                    double along = (player.getX() - s.x()) * s.dx() + (player.getZ() - s.z()) * s.dz();
                    if (dist < s.radius() + 80 && along > -10) {
                        float haze = (float) Math.max(0, 0.7 * (1 - (dist - s.radius()) / 80));
                        newFog = Math.max(newFog, color(Math.min(0.7f, haze), 0.45f, 0.3f, 0.2f, newFog));
                    }
                }
                case TSUNAMI -> {
                    waterRoar = Math.max(waterRoar, WaveRenderer.effects(level, s, player.position()));
                    current(player, s);
                    if (s.envelope() > 0 && dist < 260) newShake = Math.max(newShake, quakeShake(level, s));
                }
            }
        }
        wind = Math.max(wind, waterRoar);
        heardWind = wind > 8 ? wind : 0;
        if (heardWind > 0 && (sound == null || sound.isStopped())) {
            sound = new WindSound();
            mc.getSoundManager().play(sound);
        }
        fog += (newFog - fog) * 0.05f;
        shake += (newShake - shake) * 0.1f;
    }

    private static final java.util.Map<Integer, Long> firstSeen = new java.util.HashMap<>();

    /** Trzęsienie ziemi przez pierwsze 15 sekund od pojawienia się tsunami. */
    private static float quakeShake(ClientLevel level, Snapshot s) {
        long start = firstSeen.computeIfAbsent(s.id(), k -> level.getGameTime());
        return level.getGameTime() - start < 300 && level.getGameTime() >= start ? 0.9f : 0;
    }

    private static float color(float density, float r, float g, float b, float current) {
        if (density > current) fogColor = new float[]{r, g, b};
        return density;
    }

    /** Prąd fali (mx >= 0) i cofka po niej (mx == -2). */
    private static void current(LocalPlayer p, Snapshot s) {
        if (!p.isInWater() || p.isCreative() || p.isSpectator()) return;
        double rx = p.getX() - s.x(), rz = p.getZ() - s.z();
        double along = rx * s.dx() + rz * s.dz(), side = Math.abs(rz * s.dx() - rx * s.dz());
        if (side > s.radius() || along < 0 || along > 205) return;
        double k = s.mx() >= 0 && along < s.mx() + 3 && along > s.mx() - 40 ? 0.07 : s.mx() == -2 ? -0.02 : 0;
        p.setDeltaMovement(p.getDeltaMovement().add(s.dx() * k, k > 0 ? 0.015 : 0, s.dz() * k));
    }

    /** Ruch gracza liczy klient, dlatego tu działa siła wiatru. Kucanie i osłona pomagają. */
    private static void push(LocalPlayer p, double[] w, double speed, double exposure) {
        if (p.isCreative() || p.isSpectator() || (speed < 17 && w[1] < 17)) return;
        double k = 0.000025 * exposure * (p.isShiftKeyDown() ? 0.35 : 1);
        double lift = w[1] > 17 ? Math.min(0.2, 0.000045 * w[1] * w[1] * exposure) : 0;
        p.setDeltaMovement(p.getDeltaMovement().add(k * w[0] * speed, lift, k * w[2] * speed));
    }

    /** Szczątki porwane z gruntu; sam lej rysuje TornadoRenderer. */
    private static void tornado(ClientLevel level, Snapshot s) {
        RandomSource r = level.random;
        TornadoShape shape = TornadoShape.of(s.level());
        for (int i = 0; i < 10 + s.level() * 12; i++) {
            double a = r.nextDouble() * Math.PI * 2;
            double d = shape.bottom() + r.nextDouble() * (shape.bottom() + 6);
            double x = s.x() + Math.cos(a) * d, z = s.z() + Math.sin(a) * d;
            BlockPos ground = BlockPos.containing(x, level.getHeight(Heightmap.Types.WORLD_SURFACE, (int) Math.floor(x), (int) Math.floor(z)) - 1, z);
            var state = level.getBlockState(ground);
            if (state.isAir()) continue;
            level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK, state), true,
                    x, ground.getY() + 1 + r.nextDouble() * 8, z, Math.sin(a) * 8, 4, -Math.cos(a) * 8);
        }
    }

    private static void streaks(ClientLevel level, LocalPlayer p, double[] w,
                                net.minecraft.core.particles.SimpleParticleType type, int count) {
        RandomSource r = level.random;
        for (int i = 0; i < Math.min(count, 140); i++) {
            double x = p.getX() + (r.nextDouble() - 0.5) * 32 - w[0] * 0.15;
            double z = p.getZ() + (r.nextDouble() - 0.5) * 32 - w[2] * 0.15;
            double y = p.getY() + r.nextDouble() * 12 - 2;
            // Bez cząsteczek pod dachem.
            if (y < level.getHeight(Heightmap.Types.MOTION_BLOCKING, (int) Math.floor(x), (int) Math.floor(z))) continue;
            level.addParticle(type, x, y, z, w[0] * 0.04, -0.05, w[2] * 0.04);
        }
    }

    /** Wiatr zrywa wodną mgłę z powierzchni morza i jezior. */
    private static void spray(ClientLevel level, LocalPlayer p, double[] w, double speed) {
        RandomSource r = level.random;
        for (int i = 0; i < (int) speed; i++) {
            int x = p.getBlockX() + r.nextInt(49) - 24, z = p.getBlockZ() + r.nextInt(49) - 24;
            int y = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
            if (level.getFluidState(new BlockPos(x, y - 1, z)).isEmpty()) continue;
            level.addParticle(ParticleTypes.CLOUD, x + r.nextDouble(), y + 0.2, z + r.nextDouble(), w[0] * 0.012, 0.08, w[2] * 0.012);
            level.addParticle(ParticleTypes.SPLASH, x + r.nextDouble(), y + 0.1, z + r.nextDouble(), w[0] * 0.02, 0, w[2] * 0.02);
        }
    }

    private static void smoke(ClientLevel level, LocalPlayer p, Snapshot s) {
        RandomSource r = level.random;
        for (int i = 0; i < 250; i++) {
            BlockPos pos = p.blockPosition().offset(r.nextInt(65) - 32, r.nextInt(25) - 8, r.nextInt(65) - 32);
            if (!level.getBlockState(pos).is(BlockTags.FIRE)) continue;
            level.addParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, true, pos.getX() + r.nextDouble(), pos.getY() + 1,
                    pos.getZ() + r.nextDouble(), s.dx() * 0.04, 0.08, s.dz() * 0.04);
            // Żar niesiony z wiatrem.
            level.addParticle(ParticleTypes.FLAME, true, pos.getX() + r.nextDouble(), pos.getY() + 1 + r.nextDouble() * 3,
                    pos.getZ() + r.nextDouble(), s.dx() * s.vmax() * 0.015, 0.06 + r.nextDouble() * 0.1, s.dz() * s.vmax() * 0.015);
            level.addParticle(ParticleTypes.LAVA, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 0, 0, 0);
        }
    }

    private static void renderFog(ViewportEvent.RenderFog event) {
        if (fog < 0.02f) return;
        float far = event.getFarPlaneDistance();
        float target = 10f + (1 - fog) * (far - 10f) * (1 - fog);
        event.setFarPlaneDistance(Math.min(far, target));
        event.setNearPlaneDistance(Math.min(event.getNearPlaneDistance(), target * 0.1f));
        event.setCanceled(true);
    }

    private static void fogColor(ViewportEvent.ComputeFogColor event) {
        if (fog < 0.02f) return;
        float k = Math.min(1, fog * 1.3f);
        event.setRed(event.getRed() + (fogColor[0] - event.getRed()) * k);
        event.setGreen(event.getGreen() + (fogColor[1] - event.getGreen()) * k);
        event.setBlue(event.getBlue() + (fogColor[2] - event.getBlue()) * k);
    }

    private static void camera(ViewportEvent.ComputeCameraAngles event) {
        Minecraft mc = Minecraft.getInstance();
        if (shake < 0.02f || mc.level == null || mc.isPaused()) return;
        // Respektuje opcję dostępności "efekty zniekształceń".
        float k = shake * mc.options.screenEffectScale().get().floatValue();
        double t = mc.level.getGameTime() + event.getPartialTick();
        event.setRoll(event.getRoll() + (float) Math.sin(t * 1.7) * k * 2f);
        event.setPitch(event.getPitch() + (float) Math.sin(t * 2.3) * k);
    }

    private static void hud(GuiGraphics g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.options.hideGui
                || mc.level.dimension() != net.minecraft.world.level.Level.OVERWORLD) return;
        int line = 6;
        for (Snapshot s : ClientState.list) {
            double ox = s.x() - mc.player.getX(), oz = s.z() - mc.player.getZ();
            double dist = Math.hypot(ox, oz);
            if (dist > 700) continue;
            String[] dirs = {"n", "ne", "e", "se", "s", "sw", "w", "nw"};
            int i = Math.floorMod((int) Math.round(Math.toDegrees(Math.atan2(ox, -oz)) / 45), 8);
            double[] w = s.wind(mc.player.getX(), mc.player.getY(), mc.player.getZ(), mc.level.getGameTime());
            int speed = (int) Math.round(Math.hypot(w[0], w[2]) * 3.6);
            Component name = Component.translatable("kataklizm.name." + s.kind().id, s.level());
            Component text = Component.translatable("kataklizm.hud", name, (int) dist,
                    Component.translatable("kataklizm.dir." + dirs[i]), speed);
            g.drawString(mc.font, text, (g.guiWidth() - mc.font.width(text)) / 2, line, s.kind() == Kind.BLIZZARD ? 0xCCEEFF : 0xFFCC55);
            line += 11;
        }
    }
}
