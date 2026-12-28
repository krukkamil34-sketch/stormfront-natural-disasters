package pl.kataklizm.world;

import it.unimi.dsi.fastutil.objects.Reference2FloatOpenHashMap;
import it.unimi.dsi.fastutil.objects.Reference2ReferenceOpenHashMap;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BushBlock;
import net.minecraft.world.level.block.CarpetBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.TorchBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.Tags;
import pl.kataklizm.Config;
import pl.kataklizm.Kataklizm;

/**
 * Wytrzymałość bloków: na wiatr (m/s) i na napór wody (kPa). Progi wg skali EF i badań zniszczeń po powodziach.
 * Inne mody i paczki danych mogą nadać blokom własną wytrzymałość tagami kataklizm:wind_30 ... wind_90 i wind_proof.
 */
public final class Materials {
    public static final float NEVER = Float.MAX_VALUE;
    private static final int[] STEPS = {30, 45, 60, 75, 90};
    private static final TagKey<Block>[] WIND_TAGS = tags();
    public static final TagKey<Block> PROOF = tag("wind_proof");
    /** Bloki, po których rozchodzi się prąd, konstrukcje nośne itd. korzystają z tych samych pamięci podręcznych. */
    private static final Reference2FloatOpenHashMap<BlockState> WIND = new Reference2FloatOpenHashMap<>();
    private static final Reference2FloatOpenHashMap<BlockState> WATER = new Reference2FloatOpenHashMap<>();
    private static final Reference2ReferenceOpenHashMap<BlockState, Boolean> TERRAIN = new Reference2ReferenceOpenHashMap<>();

    private Materials() {}

    @SuppressWarnings("unchecked")
    private static TagKey<Block>[] tags() {
        TagKey<Block>[] t = new TagKey[STEPS.length];
        for (int i = 0; i < t.length; i++) t[i] = tag("wind_" + STEPS[i]);
        return t;
    }

    public static TagKey<Block> tag(String id) { return TagKey.create(Registries.BLOCK, Kataklizm.id(id)); }

    /** Po przeładowaniu paczek danych tagi mogą się zmienić. */
    public static void clear() {
        WIND.clear();
        WATER.clear();
        TERRAIN.clear();
    }

    public static boolean isTerrain(BlockState s) {
        Boolean known = TERRAIN.get(s);
        if (known != null) return known;
        boolean t = s.is(BlockTags.DIRT) || s.is(BlockTags.SAND) || s.is(BlockTags.BASE_STONE_OVERWORLD) || s.is(BlockTags.TERRACOTTA)
                || s.is(BlockTags.ICE) || s.is(Tags.Blocks.GRAVELS) || s.is(Tags.Blocks.ORES) || s.is(Blocks.CLAY) || s.is(Blocks.SNOW_BLOCK)
                || s.is(Blocks.POWDER_SNOW) || s.is(Blocks.SANDSTONE) || s.is(Blocks.RED_SANDSTONE) || s.is(Blocks.CALCITE) || s.is(Blocks.DRIPSTONE_BLOCK)
                || s.is(Blocks.SMOOTH_BASALT) || s.is(Blocks.BEDROCK) || s.is(Blocks.MAGMA_BLOCK) || s.is(Blocks.FARMLAND) || s.is(Blocks.DIRT_PATH);
        TERRAIN.put(s, t);
        return t;
    }

    /** Roślina, pochodnia lub inna drobnica, którą zmywa i zwiewa bez oporu. */
    public static boolean isLoose(BlockState s) {
        Block b = s.getBlock();
        return !s.isAir() && s.getFluidState().isEmpty() && (s.canBeReplaced() || b instanceof BushBlock || b instanceof TorchBlock
                || b instanceof CarpetBlock || b instanceof LanternBlock || s.is(BlockTags.RAILS) || s.is(BlockTags.FLOWER_POTS)) && !s.is(Blocks.SNOW);
    }

    /** Najsłabszy wiatr (m/s), który niszczy odsłonięty blok. */
    public static float wind(BlockState s) {
        float v = WIND.getOrDefault(s, -1);
        if (v < 0) {
            v = computeWind(s);
            WIND.put(s, v);
        }
        return s.hasBlockEntity() && !Config.CONTAINERS.get() ? NEVER : v;
    }

    private static float computeWind(BlockState s) {
        if (s.isAir() || s.is(PROOF)) return NEVER;
        for (int i = 0; i < STEPS.length; i++) if (s.is(WIND_TAGS[i])) return STEPS[i];
        float hard = s.getBlock().defaultDestroyTime();
        if (hard < 0 || !s.getFluidState().isEmpty() && !s.blocksMotion()) return NEVER;
        if (s.is(BlockTags.LEAVES)) return 31;
        if (isLoose(s)) return 28;
        if (isTerrain(s) || s.is(Blocks.SNOW) || s.is(BlockTags.FIRE)) return NEVER;
        if (s.is(Tags.Blocks.GLASS_PANES)) return 35;
        if (s.is(Tags.Blocks.GLASS_BLOCKS)) return 38;
        if (s.is(BlockTags.WOOL)) return 37;
        if (s.is(BlockTags.ALL_SIGNS) || s.is(BlockTags.WOODEN_FENCES) || s.is(BlockTags.FENCE_GATES)) return 43;
        if (s.is(BlockTags.WOODEN_DOORS) || s.is(BlockTags.WOODEN_TRAPDOORS)) return 46;
        if (s.is(BlockTags.WOODEN_STAIRS) || s.is(BlockTags.WOODEN_SLABS)) return 48;
        if (s.is(BlockTags.PLANKS)) return 55;
        if (s.is(BlockTags.LOGS)) return 67;
        if (s.getSoundType() == SoundType.METAL) return 84;
        if (hard >= 20) return NEVER;
        if (hard <= 0.8f) return 52;
        return hard <= 1.7f ? 86 : 93;
    }

    /** Najsłabszy napór wody (kPa), który niszczy blok. */
    public static float water(BlockState s) {
        float v = WATER.getOrDefault(s, -1);
        if (v < 0) {
            float w = computeWind(s);
            if (w == NEVER) v = s.is(PROOF) || isTerrain(s) || s.isAir() ? NEVER : 160;
            else if (isLoose(s)) v = 0.4f;
            else if (s.is(BlockTags.LEAVES)) v = 6;
            else if (s.is(Tags.Blocks.GLASS_PANES)) v = 7;
            else if (s.is(Tags.Blocks.GLASS_BLOCKS)) v = 10;
            else if (s.getBlock() instanceof DoorBlock || s.getBlock() instanceof TrapDoorBlock) v = s.is(BlockTags.WOODEN_DOORS) || s.is(BlockTags.WOODEN_TRAPDOORS) ? 9 : 40;
            else if (w <= 45) v = 11;
            else if (w <= 60) v = 26;
            else if (w <= 75) v = 42;
            else v = w <= 88 ? 66 : 88;
            WATER.put(s, v);
        }
        return s.hasBlockEntity() && !Config.CONTAINERS.get() ? NEVER : v;
    }

    /** Czy blok zatrzymuje wodę (ściana, zamknięte drzwi, worek z piaskiem), a nie przepuszcza jej jak liście czy płot. */
    public static boolean stopsWater(BlockState s) {
        if (!s.blocksMotion() || s.is(BlockTags.LEAVES) || s.is(BlockTags.FENCES) || s.is(BlockTags.FENCE_GATES) || s.is(BlockTags.ALL_SIGNS)) return false;
        if (s.getBlock() instanceof DoorBlock) return !s.getValue(DoorBlock.OPEN);
        return !(s.getBlock() instanceof TrapDoorBlock);
    }

    /** Najdłuższy wspornik w blokach, jaki utrzyma materiał bez podparcia. */
    public static int span(BlockState s) {
        float w = wind(s);
        return w <= 40 ? 3 : w <= 70 ? 5 : w <= 88 ? 6 : 9;
    }
}
