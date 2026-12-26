package pl.kataklizm;

import net.neoforged.neoforge.common.ModConfigSpec;

public final class Config {
    private static final ModConfigSpec.Builder B = new ModConfigSpec.Builder();
    public static final ModConfigSpec.BooleanValue NATURAL = B.comment("Czy klęski pojawiają się same").define("naturalDisasters", true);
    public static final ModConfigSpec.DoubleValue DAILY_CHANCE = B.comment("Szansa na klęskę w ciągu jednego dnia gry").defineInRange("dailyChance", 0.2, 0.0, 1.0);
    public static final ModConfigSpec.BooleanValue BLOCK_DAMAGE = B.comment("Niszczenie bloków przez wiatr, ogień i falę").define("blockDamage", true);
    public static final ModConfigSpec.IntValue BLOCK_BUDGET = B.comment("Maks. zniszczonych bloków na tick").defineInRange("blocksPerTick", 60, 1, 1000);
    public static final ModConfigSpec.IntValue MAX_DEBRIS = B.comment("Maks. liczba latających odłamków").defineInRange("maxDebris", 150, 0, 1000);
    public static final ModConfigSpec SPEC = B.build();
}
