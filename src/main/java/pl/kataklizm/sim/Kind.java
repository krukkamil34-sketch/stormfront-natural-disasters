package pl.kataklizm.sim;

/** Rodzaje klęsk. Nazwy (id) są używane w komendach, plikach językowych i zapisie świata. */
public enum Kind {
    TORNADO("tornado", 0), HURRICANE("huragan", 1), TSUNAMI("tsunami", 1), FLOOD("powodz", 1), WILDFIRE("pozar", 1),
    BLIZZARD("zamiec", 1), STORM("burza", 1), HAIL("grad", 1), HEAT("upal", 1);

    public static final Kind[] ALL = values();
    public final String id;
    /** Najniższy stopień siły; najwyższy to zawsze 5. */
    public final int min;

    Kind(String id, int min) {
        this.id = id;
        this.min = min;
    }

    public int clamp(int level) { return Math.max(min, Math.min(5, level)); }

    public static Kind byId(String id) {
        for (Kind k : ALL) if (k.id.equals(id)) return k;
        return null;
    }
}
