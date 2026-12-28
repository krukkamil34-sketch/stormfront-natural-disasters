package pl.kataklizm.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.network.PacketDistributor;
import pl.kataklizm.net.Net;
import pl.kataklizm.sim.Climate;
import pl.kataklizm.sim.Kind;
import pl.kataklizm.sim.Storm;

/** Konsola kataklizmów (wybór klęski, siły, kierunku i odległości) oraz radar pogodowy z odczytami. */
public class ConsoleScreen extends Screen {
    private static final int W = 356, H = 214, INK = 0xFFE9EEF1, SOFT = 0xFF93A2AC, ACCENT = 0xFFF0B429, PANEL = 0xF0151B20, CELL = 0xFF20292F, LINE = 0xFF33404A;
    private static Kind kind = Kind.TORNADO;
    private static int level = 3, distance;
    /** Kierunek ruchu zjawiska: -1 losowy, 0-7 co 45 stopni od północy. */
    private static int heading = -1;

    private final boolean control;
    private boolean radar;
    private int left, top;

    public ConsoleScreen(boolean radar, boolean control) {
        super(Component.translatable(radar ? "kataklizm.radar" : "item.kataklizm.disaster_console"));
        this.radar = radar || !control;
        this.control = control;
    }

    @Override
    protected void init() {
        left = (width - W) / 2;
        top = (height - H) / 2;
        if (control) {
            addRenderableWidget(new Tab(left + 10, top + 8, false));
            addRenderableWidget(new Tab(left + 102, top + 8, true));
        }
        if (radar) {
            addRenderableWidget(new Flat(left + 222, top + H - 28, 60, 18, () -> Component.translatable("kataklizm.radar.range", Radar.range), () -> Radar.range = Radar.range >= 640 ? 160 : Radar.range * 2, CELL));
            return;
        }
        for (Kind k : Kind.ALL) addRenderableWidget(new Tile(k, left + 10 + k.ordinal() % 3 * 62, top + 32 + k.ordinal() / 3 * 50));
        addRenderableWidget(new Level(left + 206, top + 82, 140, 18));
        addRenderableWidget(new Distance(left + 206, top + 104, 140, 18));
        addRenderableWidget(new Flat(left + 206, top + 126, 140, 18, () -> Component.translatable("kataklizm.console.heading", heading < 0 ? Component.translatable("kataklizm.console.random") : Component.translatable("kataklizm.dir." + new String[]{"n", "ne", "e", "se", "s", "sw", "w", "nw"}[heading])),
                () -> heading = heading >= 7 ? -1 : heading + 1, CELL));
        addRenderableWidget(new Flat(left + 206, top + 154, 140, 22, () -> Component.translatable("kataklizm.console.start"), () -> {
            float rad = heading < 0 ? Float.NaN : (float) Math.toRadians(heading * 45 - 90);
            PacketDistributor.sendToServer(new Net.Summon((byte) kind.ordinal(), (byte) level, distance, rad));
            onClose();
        }, 0xFFB23A3A));
        addRenderableWidget(new Flat(left + 206, top + 180, 140, 18, () -> Component.translatable("kataklizm.console.stop"), () -> PacketDistributor.sendToServer(new Net.Summon((byte) -1, (byte) 0, 0, 0)), CELL));
    }

    @Override
    public void tick() { if (radar) Radar.update(Minecraft.getInstance(), 9); }

    @Override
    public boolean isPauseScreen() { return false; }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float partial) {
        g.fill(left, top, left + W, top + H, PANEL);
        g.renderOutline(left, top, W, H, LINE);
        if (!control) g.drawString(font, title, left + 12, top + 12, INK, false);
        g.fill(left, top + 27, left + W, top + 28, LINE);
        if (radar) radar(g, partial);
        else details(g);
    }

    private void details(GuiGraphics g) {
        Hud.icon(g, kind, left + 206, top + 34, 20);
        g.drawString(font, Component.translatable("kataklizm.kind." + kind.id), left + 231, top + 34, INK, false);
        g.drawString(font, strength(), left + 231, top + 45, ACCENT, false);
        g.drawWordWrap(font, Component.translatable("kataklizm.about." + kind.id), left + 206, top + 58, 142, SOFT);
    }

    private static Component strength() { return Component.translatable("kataklizm.strength." + kind.id + "." + level); }

    private void radar(GuiGraphics g, float partial) {
        Radar.draw(g, left + 12, top + 36, 168, partial);
        g.renderOutline(left + 11, top + 35, 170, 170, LINE);
        int x = left + 194, y = top + 36;
        float wind = Mth.sqrt(ClientSky.wind[0] * ClientSky.wind[0] + ClientSky.wind[2] * ClientSky.wind[2]);
        y = row(g, x, y, "temperature", String.format("%.1f °C", ClientSky.temperature));
        y = row(g, x, y, "feels", String.format("%.0f °C", Climate.feels(ClientSky.temperature, wind, ClientSky.now.humidity)));
        y = row(g, x, y, "pressure", Math.round(ClientSky.pressure) + " hPa");
        y = row(g, x, y, "humidity", Math.round(ClientSky.now.humidity * 100) + " %");
        y = row(g, x, y, "wind", String.format("%.0f km/h", wind * 3.6f));
        g.drawString(font, Component.translatable("kataklizm.beaufort", Climate.beaufort(wind), Hud.direction(-ClientSky.wind[0], -ClientSky.wind[2])), x, y, SOFT, false);
        y += 15;
        g.fill(x, y - 3, left + W - 10, y - 2, LINE);
        if (ClientSky.storms().isEmpty()) g.drawWordWrap(font, Component.translatable("kataklizm.radar.calm"), x, y, 150, SOFT);
        for (Storm s : ClientSky.storms()) {
            double dx = s.x() - minecraft.player.getX(), dz = s.z() - minecraft.player.getZ();
            Hud.icon(g, s.kind(), x, y, 12);
            g.drawString(font, Hud.name(s.kind(), s.level()), x + 16, y, INK, false);
            g.drawString(font, Component.translatable("kataklizm.alert.where", (int) Math.hypot(dx, dz), Hud.direction(dx, dz)), x + 16, y + 10, SOFT, false);
            y += 23;
            if (y > top + H - 46) break;
        }
    }

    private int row(GuiGraphics g, int x, int y, String key, String value) {
        g.drawString(font, Component.translatable("kataklizm.reading." + key), x, y, SOFT, false);
        g.drawString(font, value, left + W - 12 - font.width(value), y, INK, false);
        return y + 12;
    }

    // ------------------------------------------------------------------ elementy

    /** Kafelek z ikoną klęski. */
    private class Tile extends AbstractWidget {
        private final Kind k;

        Tile(Kind k, int x, int y) {
            super(x, y, 58, 46, Component.translatable("kataklizm.kind." + k.id));
            this.k = k;
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mx, int my, float partial) {
            boolean on = kind == k;
            g.fill(getX(), getY(), getX() + width, getY() + height, on ? 0xFF2E3B44 : isHovered() ? 0xFF27323A : CELL);
            if (on) g.renderOutline(getX(), getY(), width, height, Hud.color(k));
            Hud.icon(g, k, getX() + 17, getY() + 4, 24);
            Component text = getMessage();
            float s = Math.min(1, 54f / font.width(text));
            g.pose().pushPose();
            g.pose().translate(getX() + width / 2f, getY() + 34, 0);
            g.pose().scale(s, s, 1);
            g.drawCenteredString(font, text, 0, 0, on ? INK : SOFT);
            g.pose().popPose();
        }

        @Override
        public void onClick(double mx, double my) {
            kind = k;
            level = k.clamp(level);
            rebuildWidgets();
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput out) { defaultButtonNarrationText(out); }
    }

    private class Flat extends AbstractWidget {
        private final java.util.function.Supplier<Component> text;
        private final Runnable action;
        private final int color;

        Flat(int x, int y, int w, int h, java.util.function.Supplier<Component> text, Runnable action, int color) {
            super(x, y, w, h, text.get());
            this.text = text;
            this.action = action;
            this.color = color;
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mx, int my, float partial) {
            g.fill(getX(), getY(), getX() + width, getY() + height, color);
            if (isHoveredOrFocused()) g.renderOutline(getX(), getY(), width, height, 0xFFB9C4CC);
            g.drawCenteredString(font, text.get(), getX() + width / 2, getY() + (height - 8) / 2, INK);
        }

        @Override
        public void onClick(double mx, double my) { action.run(); }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput out) {
            setMessage(text.get());
            defaultButtonNarrationText(out);
        }
    }

    private class Tab extends Flat {
        private final boolean mine;

        Tab(int x, int y, boolean radarTab) {
            super(x, y, 88, 16, () -> Component.translatable(radarTab ? "kataklizm.radar" : "kataklizm.console.control"), () -> {
                radar = radarTab;
                rebuildWidgets();
            }, radar == radarTab ? 0xFF2E3B44 : 0xFF182025);
            mine = radarTab;
        }

        @Override
        protected void renderWidget(GuiGraphics g, int mx, int my, float partial) {
            super.renderWidget(g, mx, my, partial);
            if (radar == mine) g.fill(getX(), getY() + height, getX() + width, getY() + height + 2, ACCENT);
        }
    }

    private abstract static class Bar extends AbstractSliderButton {
        Bar(int x, int y, int w, int h, double v) {
            super(x, y, w, h, Component.empty(), v);
            updateMessage();
        }

        @Override
        public void renderWidget(GuiGraphics g, int mx, int my, float partial) {
            g.fill(getX(), getY(), getX() + width, getY() + height, CELL);
            g.fill(getX(), getY(), getX() + (int) (value * width), getY() + height, 0xFF3A4A55);
            int k = getX() + (int) (value * (width - 4));
            g.fill(k, getY(), k + 4, getY() + height, isHoveredOrFocused() ? 0xFFFFD36B : ACCENT);
            g.drawCenteredString(Minecraft.getInstance().font, getMessage(), getX() + width / 2, getY() + (height - 8) / 2, INK);
        }
    }

    private static class Level extends Bar {
        Level(int x, int y, int w, int h) { super(x, y, w, h, (level - kind.min) / (double) (5 - kind.min)); }

        @Override
        protected void updateMessage() { setMessage(Component.translatable("kataklizm.console.level", level)); }

        @Override
        protected void applyValue() {
            level = kind.min + (int) Math.round(value * (5 - kind.min));
            value = (level - kind.min) / (double) (5 - kind.min);
        }
    }

    private static class Distance extends Bar {
        Distance(int x, int y, int w, int h) { super(x, y, w, h, distance / 400.0); }

        @Override
        protected void updateMessage() {
            setMessage(distance == 0 ? Component.translatable("kataklizm.console.distance.auto") : Component.translatable("kataklizm.console.distance", distance));
        }

        @Override
        protected void applyValue() { distance = (int) Math.round(value * 40) * 10; }
    }
}
