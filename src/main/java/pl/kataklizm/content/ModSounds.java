package pl.kataklizm.content;

import net.minecraft.core.registries.Registries;
import net.minecraft.sounds.SoundEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import pl.kataklizm.Kataklizm;

/** Dźwięki moda (assets/kataklizm/sounds.json). */
public final class ModSounds {
    public static final DeferredRegister<SoundEvent> SOUNDS = DeferredRegister.create(Registries.SOUND_EVENT, Kataklizm.MODID);

    /** Zapętlone tła. */
    public static final DeferredHolder<SoundEvent, SoundEvent> WIND = add("wind"), HOWL = add("howl"), TORNADO = add("tornado"),
            FIRE_ROAR = add("fire_roar"), WATER_ROAR = add("water_roar"), DOWNPOUR = add("downpour"), HAIL = add("hail"), QUAKE = add("quake"),
            ENGINE = add("engine"), ENGINE_DIESEL = add("engine_diesel");
    /** Pojedyncze zdarzenia. */
    public static final DeferredHolder<SoundEvent, SoundEvent> SIREN = add("siren"), TREE_CRACK = add("tree_crack"), TREE_CRASH = add("tree_crash"),
            COLLAPSE = add("collapse"), THUNDER_FAR = add("thunder_far"), ALERT = add("alert"), HORN = add("horn"), POLICE = add("police"),
            AMBULANCE = add("ambulance"), CRASH = add("crash"), SKID = add("skid"), CAR_DOOR = add("car_door"), STARTER = add("starter"),
            SPARK = add("spark"), SPRAY = add("spray");

    private ModSounds() {}

    private static DeferredHolder<SoundEvent, SoundEvent> add(String id) {
        return SOUNDS.register(id, () -> SoundEvent.createVariableRangeEvent(Kataklizm.id(id)));
    }
}
