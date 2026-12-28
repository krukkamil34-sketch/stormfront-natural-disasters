package pl.kataklizm.client;

import net.minecraft.client.Minecraft;
import pl.kataklizm.net.Net;

/** Odbiór pakietów u gracza. */
public final class ClientNet {
    private ClientNet() {}

    public static void sky(Net.Sky p) { ClientSky.receive(p); }

    public static void torn(Net.Torn p) { Fx.torn(p); }

    public static void fires(Net.Fires p) { Fx.spots(p.spots()); }

    public static void alert(Net.Alert p) { Hud.alert(p); }

    public static void shake(Net.Shake p) { FogFx.shake(p.power(), p.ticks(), p.quake()); }

    public static void water(Net.Water p) { ClientFlood.receive(p); }

    public static void open(Net.Open p) { Minecraft.getInstance().setScreen(new ConsoleScreen(p.screen() == 1, p.control())); }
}
