package pl.kataklizm.client;

import net.minecraft.world.phys.Vec3;
import pl.kataklizm.sim.Kind;
import pl.kataklizm.sim.Storm;

/** Drżenie od bliskiego tornada: rośnie wraz z jego siłą i maleje z odległością. */
final class ClientShake {
    private ClientShake() {}

    static float tornado() {
        Vec3 c = FogFx.camera().getPosition();
        float best = 0;
        for (Storm s : ClientSky.storms()) {
            if (s.kind() != Kind.TORNADO) continue;
            double r = s.distance(c.x, c.z) / (s.size() * 6 + 20);
            if (r < 1) best = Math.max(best, (float) ((1 - r) * (1 - r)) * s.power() * (0.4f + 0.32f * s.level()));
        }
        return best;
    }
}
