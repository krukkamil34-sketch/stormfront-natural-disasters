package pl.kataklizm.client;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.ShaderInstance;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import pl.kataklizm.Kataklizm;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

/** Własne shadery (assets/kataklizm/shaders/core). */
public final class Shaders {
    private static final Map<String, ShaderInstance> LOADED = new HashMap<>();

    private Shaders() {}

    static void register(RegisterShadersEvent event) {
        for (String s : new String[]{"tornado", "hurricane", "smoke", "clouds", "composite"}) add(event, s, DefaultVertexFormat.POSITION);
        add(event, "flood", DefaultVertexFormat.POSITION);
        add(event, "flame", DefaultVertexFormat.POSITION_TEX_COLOR);
    }

    private static void add(RegisterShadersEvent event, String id, VertexFormat format) {
        try {
            event.registerShader(new ShaderInstance(event.getResourceProvider(), Kataklizm.id(id), format), s -> LOADED.put(id, s));
        } catch (IOException e) {
            throw new IllegalStateException("Nie wczytano shadera " + id, e);
        }
    }

    static ShaderInstance get(String id) { return LOADED.get(id); }
}
