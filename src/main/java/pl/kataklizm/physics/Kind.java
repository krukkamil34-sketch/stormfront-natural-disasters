package pl.kataklizm.physics;

public enum Kind {
    TORNADO("tornado"), HURRICANE("huragan"), WILDFIRE("pozar"), BLIZZARD("zamiec"), TSUNAMI("tsunami");

    public final String id;

    Kind(String id) { this.id = id; }
}
