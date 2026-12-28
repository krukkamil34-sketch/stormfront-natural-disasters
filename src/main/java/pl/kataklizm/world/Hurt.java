package pl.kataklizm.world;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.level.Level;
import pl.kataklizm.Kataklizm;

/** Rodzaje obrażeń z własnymi komunikatami śmierci (data/kataklizm/damage_type). */
public final class Hurt {
    private Hurt() {}

    public static DamageSource of(Level level, String id) {
        return new DamageSource(level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE)
                .getHolderOrThrow(ResourceKey.create(Registries.DAMAGE_TYPE, Kataklizm.id(id))));
    }

    public static DamageSource debris(Level level) { return of(level, "debris"); }
}
