package pl.kataklizm;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Ustawienia świata (plik config/kataklizm-common.toml, dostępne też w grze: Mody > Kataklizm > Konfiguracja). */
public final class Config {
    private static final ModConfigSpec.Builder B = new ModConfigSpec.Builder();

    static { B.push("kleski"); }

    public static final ModConfigSpec.BooleanValue NATURAL = B.comment("Czy klęski pojawiają się same, zależnie od pogody i biomu").define("naturalDisasters", true);
    public static final ModConfigSpec.DoubleValue DAILY_CHANCE = B.comment("Szansa na klęskę w ciągu jednego dnia gry").defineInRange("dailyChance", 0.18, 0.0, 1.0);
    public static final ModConfigSpec.IntValue MAX_NATURAL = B.comment("Najwyższy stopień siły klęsk pojawiających się samoistnie").defineInRange("maxNaturalLevel", 5, 1, 5);
    public static final ModConfigSpec.BooleanValue ANYONE = B.comment("Czy każdy gracz może przywoływać klęski konsolą (domyślnie tylko operatorzy i tryb kreatywny)").define("anyoneCanSummon", false);

    static { B.pop(); B.push("zniszczenia"); }

    public static final ModConfigSpec.BooleanValue BLOCK_DAMAGE = B.comment("Niszczenie bloków przez wiatr, ogień, wodę i grad").define("blockDamage", true);
    public static final ModConfigSpec.BooleanValue CONTAINERS = B.comment("Czy niszczyć też skrzynie, piece i inne bloki z zawartością").define("destroyContainers", false);
    public static final ModConfigSpec.BooleanValue COLLAPSE = B.comment("Czy części budynków bez podparcia zawalają się").define("collapse", true);
    public static final ModConfigSpec.IntValue BLOCK_BUDGET = B.comment("Maks. zniszczonych bloków na tick").defineInRange("blocksPerTick", 90, 1, 2000);
    public static final ModConfigSpec.IntValue MAX_DEBRIS = B.comment("Maks. liczba latających szczątków, które mogą kogoś zranić").defineInRange("maxDebris", 120, 0, 1000);
    public static final ModConfigSpec.IntValue MAX_TREES = B.comment("Maks. liczba jednocześnie przewracających się drzew").defineInRange("maxFallingTrees", 14, 0, 100);
    public static final ModConfigSpec.IntValue MAX_FIRE = B.comment("Maks. liczba jednocześnie płonących bloków").defineInRange("maxBurningBlocks", 1600, 50, 10000);

    static { B.pop(); B.push("pogoda"); }

    public static final ModConfigSpec.BooleanValue WEATHER = B.comment("Realistyczna pogoda zamiast zwykłej").define("realWeather", true);
    public static final ModConfigSpec.IntValue YEAR = B.comment("Długość roku w dniach gry (0 wyłącza pory roku)").defineInRange("yearDays", 32, 0, 1000);
    public static final ModConfigSpec.BooleanValue SNOW = B.comment("Czy śnieg narasta w zaspy, a woda zamarza").define("snowAccumulation", true);
    public static final ModConfigSpec.BooleanValue BODY = B.comment("Czy mróz i upał szkodzą graczom").define("temperatureHurts", true);

    static { B.pop(); B.push("woda"); }

    public static final ModConfigSpec.IntValue FLOOD_SIZE = B.comment("Bok obszaru symulacji wody w blokach (wielokrotność 32)").defineInRange("floodArea", 256, 128, 384);
    public static final ModConfigSpec.IntValue FLOOD_THREADS = B.comment("Ile wątków liczy wodę").defineInRange("floodThreads", 2, 1, 8);
    public static final ModConfigSpec.IntValue FLOOD_SYNC = B.comment("Co ile ticków wysyłać stan wody graczom na serwerze").defineInRange("floodSyncTicks", 4, 1, 20);

    static { B.pop(); B.push("miasta_i_pojazdy"); }

    public static final ModConfigSpec.BooleanValue CITIES = B.comment("Czy miasta powstają same w nowych terenach").define("generateCities", true);
    public static final ModConfigSpec.IntValue PEOPLE = B.comment("Maks. liczba mieszkańców wokół jednego gracza").defineInRange("maxCitizens", 28, 0, 200);
    public static final ModConfigSpec.BooleanValue FUEL = B.comment("Czy pojazdy zużywają paliwo").define("vehiclesUseFuel", true);
    public static final ModConfigSpec.BooleanValue SERVICES = B.comment("Czy służby ratunkowe same wyjeżdżają do zdarzeń").define("emergencyServices", true);

    static { B.pop(); }

    public static final ModConfigSpec SPEC = B.build();

    private Config() {}
}
