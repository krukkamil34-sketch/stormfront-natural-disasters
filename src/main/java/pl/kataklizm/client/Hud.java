package pl.kataklizm.client;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import pl.kataklizm.Kataklizm;
import pl.kataklizm.content.ModSounds;
import pl.kataklizm.net.Net;
import pl.kataklizm.sim.Kind;

/** Pasek ostrzeżenia u góry ekranu i zabarwienie obrazu podczas upału. */
final class Hud {
    static final ResourceLocation ICONS = Kataklizm.id("textures/gui/icons.png");
    private static final int[] COLORS = {0xFFB23A3A, 0xFF7A4FC0, 0xFF1F6FB5, 0xFF2C86B0, 0xFFD9651B, 0xFF6FA8C9, 0xFFC79A1E, 0xFF4F9E94, 0xFFD98A1B};
    private static Net.Alert alert;
    private static int age, impact;

    private Hud() {}

    static int color(Kind k) { return COLORS[k.ordinal()]; }

    static void alert(Net.Alert a) {
        alert = a;
        age = 0;
        impact = a.seconds() * 20;
        if (a.seconds() >= 0) Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(ModSounds.ALERT.get(), 1, 0.7f));
    }

    static void tick() {
        if (alert == null) return;
        age++;
        if (impact > 0) impact--;
        if (age > (alert.seconds() < 0 ? 120 : 300)) alert = null;
    }

    static Component name(Kind k, int level) {
        Component name = Component.translatable("kataklizm.kind." + k.id);
        return Component.translatable("kataklizm.scale." + (k == Kind.TORNADO ? "ef" : k == Kind.HURRICANE ? "cat" : "level"), name, level);
    }

    static void render(GuiGraphics g, DeltaTracker d) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui || mc.player == null || !ClientConfig.HUD.get()) return;
        heat(g, mc);
        if (alert == null) return;
        float t = age + d.getGameTimeDeltaPartialTick(false);
        int life = alert.seconds() < 0 ? 120 : 300;
        float show = Mth.clamp(Math.min(t / 8, (life - t) / 14), 0, 1);
        show = 1 - (1 - show) * (1 - show);
        Kind k = Kind.ALL[alert.kind()];
        Font font = mc.font;
        boolean over = alert.seconds() < 0;
        Component title = over ? Component.translatable("kataklizm.alert.over", name(k, alert.level())) : name(k, alert.level());
        Component text;
        if (over) text = Component.translatable("kataklizm.alert.over.text");
        else {
            Vec3 p = mc.player.position();
            double dx = alert.x() - p.x, dz = alert.z() - p.z;
            int dist = (int) Math.hypot(dx, dz);
            Component where = dist < 30 ? Component.translatable("kataklizm.alert.here") : Component.translatable("kataklizm.alert.where", dist, direction(dx, dz));
            text = impact > 40 ? Component.translatable("kataklizm.alert.eta", where, impact / 20) : where;
        }
        var advice = over ? java.util.List.<FormattedCharSequence>of() : font.split(Component.translatable("kataklizm.advice." + k.id), 210);
        int w = Math.max(230, Math.max(font.width(title) + 48, font.width(text) + 48)), h = 27 + advice.size() * 10 + (advice.isEmpty() ? 0 : 3);
        int x = (g.guiWidth() - w) / 2, y = Math.round(-h + (h + 6) * show);
        int c = over ? 0xFF3E8E57 : color(k);
        g.fill(x, y, x + w, y + h, 0xD8101418);
        g.fill(x, y, x + 3, y + h, c);
        // Obwódka pulsuje, dopóki zagrożenie nie nadeszło.
        if (!over && impact > 0 && age % 20 < 10) g.renderOutline(x, y, w, h, c);
        icon(g, k, x + 9, y + 5, 16);
        g.drawString(font, title, x + 32, y + 5, 0xFFFFFFFF, false);
        g.drawString(font, text, x + 32, y + 16, 0xFFB9C4CC, false);
        for (int i = 0; i < advice.size(); i++) g.drawString(font, advice.get(i), x + 9, y + 28 + i * 10, 0xFFE8D9A8, false);
    }

    static void icon(GuiGraphics g, Kind k, int x, int y, int size) { g.blit(ICONS, x, y, size, size, k.ordinal() * 32, 0, 32, 32, 288, 32); }

    static Component direction(double dx, double dz) {
        String[] names = {"e", "se", "s", "sw", "w", "nw", "n", "ne"};
        return Component.translatable("kataklizm.dir." + names[Math.floorMod((int) Math.round(Math.atan2(dz, dx) / (Math.PI / 4)), 8)]);
    }

    private static void heat(GuiGraphics g, Minecraft mc) {
        float k = Mth.clamp((ClientSky.temperature - 37) / 14, 0, 1) * (mc.level.isDay() ? 1 : 0.3f) * FogFx.outside();
        if (k < 0.02f) return;
        int a = (int) (k * 34 + 5 * Mth.sin(ClientSky.ticks * 0.05f) * k);
        g.fill(0, 0, g.guiWidth(), g.guiHeight(), Math.max(0, a) << 24 | 0xFF9B3A);
        g.fillGradient(0, 0, g.guiWidth(), g.guiHeight() / 4, (int) (k * 70) << 24 | 0xFFB050, 0x00FFB050);
        g.fillGradient(0, g.guiHeight() * 3 / 4, g.guiWidth(), g.guiHeight(), 0x00FF9040, (int) (k * 70) << 24 | 0xFF9040);
    }
}
