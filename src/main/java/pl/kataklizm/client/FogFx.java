package pl.kataklizm.client;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.material.FogType;
import net.neoforged.neoforge.client.event.ViewportEvent;

/** Mgła, śnieżna biel, dym i kolor nieba podczas zjawisk, a także drżenie kamery. */
final class FogFx {
    /** 1 pod gołym niebem, 0 głęboko pod dachem: wewnątrz domu nie ma zamieci. */
    private static float outside = 1;
    private static float shake, quake;
    private static int quakeLeft;

    private FogFx() {}

    static void tick(Minecraft mc) {
        if (mc.level == null) return;
        BlockPos p = mc.gameRenderer.getMainCamera().getBlockPosition();
        float sky = mc.level.getBrightness(LightLayer.SKY, p) / 15f;
        outside += (sky - outside) * 0.08f;
        shake *= 0.86f;
        if (quakeLeft > 0) quakeLeft--;
        quake += ((quakeLeft > 0 ? 1 : 0) - quake) * 0.05f;
    }

    static void shake(float power, int ticks, boolean isQuake) {
        if (isQuake) {
            quakeLeft = Math.max(quakeLeft, ticks);
            quakePower = power;
        } else shake = Math.min(1.2f, shake + power);
    }

    private static float quakePower = 0.5f;

    static float quake() { return quake * quakePower; }

    /** Widoczność w blokach na otwartej przestrzeni. */
    static float visibility() {
        float v = 1000;
        float o = outside * outside;
        v = Math.min(v, limit(ClientSky.white * o, 9, 150));
        v = Math.min(v, limit(ClientSky.smoke * o, 26, 220));
        v = Math.min(v, limit(ClientSky.fog * (0.35f + 0.65f * o), 42, 320));
        return v;
    }

    /** Gęstość 0..1 na zasięg wzroku: zanika wykładniczo. */
    private static float limit(float k, float dense, float thin) { return k < 0.02f ? 1000 : (float) Math.exp(Mth.lerp(Math.min(1, k), Math.log(thin * 3), Math.log(dense))); }

    static void fog(ViewportEvent.RenderFog e) {
        if (e.getType() != FogType.NONE || !ClientSky.active()) return;
        float v = visibility();
        float far = e.getFarPlaneDistance();
        if (e.getMode() == FogRenderer.FogMode.FOG_SKY) {
            if (v < 320) {
                e.setNearPlaneDistance(0);
                e.setFarPlaneDistance(Math.min(far, v * 0.55f));
                e.setCanceled(true);
            }
        } else if (v < far) {
            e.setNearPlaneDistance(Math.min(e.getNearPlaneDistance(), v * 0.06f));
            e.setFarPlaneDistance(v);
            e.setCanceled(true);
        }
    }

    static void color(ViewportEvent.ComputeFogColor e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !ClientSky.active() || e.getCamera().getFluidInCamera() != FogType.NONE) return;
        float day = ClientSky.day(mc.level, (float) e.getPartialTick()), b = Mth.lerp(day, 0.05f, 1);
        float r = e.getRed(), g = e.getGreen(), bl = e.getBlue();
        float d = ClientSky.dark * (1 - ClientSky.eye);
        // Stalowoszare niebo burzowe, przy gradzie i tornadzie z zielonkawym odcieniem.
        float k = d * 0.92f;
        r = Mth.lerp(k, r, (0.44f - 0.05f * ClientSky.green) * b);
        g = Mth.lerp(k, g, (0.485f + 0.02f * ClientSky.green) * b);
        bl = Mth.lerp(k, bl, (0.51f - 0.06f * ClientSky.green) * b);
        float w = Math.min(1, ClientSky.white * 1.3f);
        r = Mth.lerp(w, r, 0.80f * b);
        g = Mth.lerp(w, g, 0.84f * b);
        bl = Mth.lerp(w, bl, 0.89f * b);
        float s = Math.min(0.94f, ClientSky.smoke * 1.2f);
        r = Mth.lerp(s, r, 0.58f * Math.max(b, 0.35f));
        g = Mth.lerp(s, g, 0.34f * Math.max(b, 0.22f));
        bl = Mth.lerp(s, bl, 0.17f * Math.max(b, 0.2f));
        float f = Flashes.glow();
        e.setRed(Math.min(1, r + f));
        e.setGreen(Math.min(1, g + f));
        e.setBlue(Math.min(1, bl + f * 1.1f));
    }

    static void camera(ViewportEvent.ComputeCameraAngles e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.isPaused()) return;
        float wind = Mth.sqrt(ClientSky.wind[0] * ClientSky.wind[0] + ClientSky.wind[2] * ClientSky.wind[2]) * outside;
        float power = (shake * 2.6f + quake() * 1.9f + Math.max(0, wind - 24) * 0.012f + ClientShake.tornado()) * ClientConfig.SHAKE.get().floatValue();
        if (power < 0.01f) return;
        power = Math.min(power, 4.5f);
        double t = (ClientSky.ticks + e.getPartialTick()) * 0.9;
        e.setYaw(e.getYaw() + power * (float) (Math.sin(t * 1.9) * 0.5 + Math.sin(t * 3.7 + 1.3) * 0.32));
        e.setPitch(e.getPitch() + power * (float) (Math.sin(t * 2.3 + 0.7) * 0.5 + Math.sin(t * 4.3) * 0.30));
        e.setRoll(e.getRoll() + power * (float) (Math.sin(t * 1.3 + 2) * 0.6));
    }

    static float outside() { return outside; }

    static Camera camera() { return Minecraft.getInstance().gameRenderer.getMainCamera(); }
}
