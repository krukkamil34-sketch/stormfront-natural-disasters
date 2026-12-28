package pl.kataklizm.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.common.NeoForge;
import pl.kataklizm.Kataklizm;
import pl.kataklizm.content.ModBlocks;
import pl.kataklizm.content.ModEntities;
import pl.kataklizm.world.Forces;

/** Wejście moda po stronie gracza. */
@Mod(value = Kataklizm.MODID, dist = Dist.CLIENT)
public class ClientSetup {
    private static float shelter = 1;

    public ClientSetup(IEventBus bus, ModContainer container) {
        container.registerConfig(ModConfig.Type.CLIENT, ClientConfig.SPEC);
        container.registerExtensionPoint(IConfigScreenFactory.class, ConfigurationScreen::new);
        bus.addListener(Shaders::register);
        bus.addListener((EntityRenderersEvent.RegisterRenderers e) -> {
            e.registerEntityRenderer(ModEntities.DEBRIS.get(), DebrisRenderer::new);
            e.registerEntityRenderer(ModEntities.FALLING_TREE.get(), FallingTreeRenderer::new);
            e.registerBlockEntityRenderer(ModBlocks.POWER_POLE_ENTITY.get(), PoleRenderer::new);
        });
        bus.addListener((RegisterGuiLayersEvent e) -> e.registerAboveAll(Kataklizm.id("hud"), Hud::render));

        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post e) -> tick());
        NeoForge.EVENT_BUS.addListener(ClientSetup::render);
        NeoForge.EVENT_BUS.addListener(FogFx::fog);
        NeoForge.EVENT_BUS.addListener(FogFx::color);
        NeoForge.EVENT_BUS.addListener(FogFx::camera);
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut e) -> {
            ClientSky.reset();
            ClientFlood.clear();
            FloodRenderer.forget();
            Fx.clear();
            Ground.forget();
        });
    }

    private static void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            ClientSky.reset();
            return;
        }
        if (mc.isPaused()) return;
        ClientSky.tick(mc);
        FogFx.tick(mc);
        Flashes.tick(mc);
        Hud.tick();
        Ground.tick(mc.level, mc.gameRenderer.getMainCamera().getBlockPosition());
        Precipitation.tick();
        Fx.tick(mc);
        Ambience.tick(mc);
        if (ClientFlood.current() != null) ClientFlood.current().tick();
        if (mc.player != null) push(mc.player);
    }

    /** Wiatr i nurt działające na gracza. Ruch gracza liczy jego klient, dlatego dzieje się to tutaj. */
    private static void push(LocalPlayer p) {
        if (p.isSpectator() || p.getAbilities().flying || p.isPassenger()) return;
        float[] w = new float[3];
        ClientSky.wind(p.getX(), p.getY() + 0.9, p.getZ(), w);
        float speed = (float) Math.hypot(w[0], w[2]);
        if (speed > 13 || w[1] > 10) {
            if (p.tickCount % 5 == 0) shelter += (Forces.exposure(p, w) - shelter) * 0.6f;
            Vec3 a = Forces.push(w, shelter * (p.isCrouching() ? 0.55f : 1), p.getBbWidth(), p.getDeltaMovement());
            if (!p.onGround() || speed * shelter > 15) p.setDeltaMovement(p.getDeltaMovement().add(a));
            if (a.y > 0.05) p.resetFallDistance();
        }
        ClientFlood f = ClientFlood.current();
        if (f == null) return;
        int x = p.getBlockX(), z = p.getBlockZ();
        float s = f.surface(x, z);
        if (Float.isNaN(s) || p.getY() > s) return;
        float vx = f.flowX(x, z), vz = f.flowZ(x, z), v = (float) Math.hypot(vx, vz);
        if (v < 0.3f) return;
        // Po kostki da się stać, po pas nurt już zabiera.
        double deep = Math.min(1, (s - p.getY()) / 1.2), k = 0.05 + 0.15 * deep;
        Vec3 d = p.getDeltaMovement();
        p.setDeltaMovement(d.x + (vx / 20 - d.x) * k, d.y, d.z + (vz / 20 - d.z) * k);
    }

    private static void render(RenderLevelStageEvent e) {
        boolean last = Minecraft.useShaderTransparency() || Compat.shaderPack();
        if (e.getStage() != (last ? RenderLevelStageEvent.Stage.AFTER_LEVEL : RenderLevelStageEvent.Stage.AFTER_PARTICLES)) return;
        FloodRenderer.render(e);
        Fx.render(e);
        Flames.render(e);
        VolumeRenderer.render(e);
        Precipitation.render(e);
    }
}
