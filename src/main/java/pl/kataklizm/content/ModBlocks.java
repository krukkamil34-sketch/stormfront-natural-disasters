package pl.kataklizm.content;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour.Properties;
import net.minecraft.world.level.block.state.properties.BlockSetType;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import pl.kataklizm.Kataklizm;

import java.util.function.Function;

/** Bloki moda. Kształty w 1/16 bloku odpowiadają modelom z dev/tools/assets.py. */
public final class ModBlocks {
    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(Kataklizm.MODID);
    public static final DeferredRegister<BlockEntityType<?>> ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, Kataklizm.MODID);

    // ---- ślady klęsk
    public static final DeferredBlock<FlameBlock> FLAME = add("flame", FlameBlock::new, Properties.of().mapColor(MapColor.FIRE).noCollission().instabreak()
            .replaceable().noLootTable().sound(SoundType.WOOL).pushReaction(PushReaction.DESTROY).lightLevel(s -> s.getValue(FlameBlock.BRIGHT) ? 15 : 0));
    public static final DeferredBlock<RotatedPillarBlock> CHARRED_LOG = add("charred_log", RotatedPillarBlock::new, Properties.of().mapColor(MapColor.COLOR_BLACK).strength(1.6f).sound(SoundType.WOOD));
    public static final DeferredBlock<ScorchedEarthBlock> SCORCHED_EARTH = add("scorched_earth", ScorchedEarthBlock::new, Properties.of().mapColor(MapColor.COLOR_BLACK).strength(0.6f).sound(SoundType.GRAVEL).randomTicks());
    public static final DeferredBlock<HailBlock> HAIL = add("hail", HailBlock::new, Properties.of().mapColor(MapColor.ICE).strength(0.1f).replaceable().noOcclusion().noLootTable().sound(SoundType.GLASS).pushReaction(PushReaction.DESTROY));
    public static final DeferredBlock<Block> RUBBLE = add("rubble", Block::new, Properties.of().mapColor(MapColor.STONE).strength(0.9f, 4).sound(SoundType.GRAVEL));

    // ---- ostrzeganie i ochrona
    public static final DeferredBlock<SirenBlock> SIREN = add("siren", SirenBlock::new, metal().lightLevel(s -> s.getValue(SirenBlock.ACTIVE) ? 11 : 0).randomTicks());
    public static final DeferredBlock<StationBlock> WEATHER_STATION = add("weather_station", p -> new StationBlock(p, new double[]{6, 0, 6, 10, 16, 10}), metal().noOcclusion());
    public static final DeferredBlock<Block> REINFORCED_CONCRETE = add("reinforced_concrete", Block::new, Properties.of().mapColor(MapColor.COLOR_LIGHT_GRAY).strength(14, 1200).requiresCorrectToolForDrops().sound(SoundType.STONE));
    public static final DeferredBlock<DoorBlock> SHELTER_DOOR = add("shelter_door", p -> new DoorBlock(BlockSetType.COPPER, p), metal().strength(12, 1200).noOcclusion().pushReaction(PushReaction.DESTROY));
    public static final DeferredBlock<Block> SANDBAG = add("sandbag", Block::new, Properties.of().mapColor(MapColor.SAND).strength(0.8f, 30).sound(SoundType.SAND));

    // ---- drogi
    public static final DeferredBlock<Block> ASPHALT = add("asphalt", Block::new, road());
    public static final DeferredBlock<Block> CRACKED_ASPHALT = add("cracked_asphalt", Block::new, road());
    public static final DeferredBlock<RoadBlock> ASPHALT_DASH = add("asphalt_dash", RoadBlock::new, road());
    public static final DeferredBlock<RoadBlock> ASPHALT_LINE = add("asphalt_line", RoadBlock::new, road());
    public static final DeferredBlock<RoadBlock> ASPHALT_ZEBRA = add("asphalt_zebra", RoadBlock::new, road());
    public static final DeferredBlock<RoadBlock> ASPHALT_PARKING = add("asphalt_parking", RoadBlock::new, road());
    public static final DeferredBlock<Block> SIDEWALK = add("sidewalk", Block::new, Properties.of().mapColor(MapColor.STONE).strength(1.5f, 6).sound(SoundType.STONE));
    public static final DeferredBlock<SlabBlock> SIDEWALK_SLAB = add("sidewalk_slab", SlabBlock::new, Properties.of().mapColor(MapColor.STONE).strength(1.5f, 6).sound(SoundType.STONE));
    public static final DeferredBlock<ShapeBlock> GUARDRAIL = add("guardrail", p -> new ShapeBlock(p, new double[]{0, 6, 6, 16, 13, 10}, new double[]{6, 0, 7, 10, 6, 11}), metal().noOcclusion());
    public static final DeferredBlock<ShapeBlock> CONCRETE_BARRIER = add("concrete_barrier", p -> new ShapeBlock(p, new double[]{0, 0, 3, 16, 5, 13}, new double[]{0, 5, 6, 16, 14, 10}), Properties.of().mapColor(MapColor.STONE).strength(2, 8).noOcclusion().sound(SoundType.STONE));

    // ---- wyposażenie ulic
    public static final DeferredBlock<ShapeBlock> LAMP_POST = add("lamp_post", p -> new ShapeBlock(p, new double[]{6.5, 0, 6.5, 9.5, 16, 9.5}), metal().noOcclusion());
    public static final DeferredBlock<LampBlock> STREET_LAMP = add("street_lamp", p -> new LampBlock(p, new double[]{6.5, 0, 6.5, 9.5, 12, 9.5}, new double[]{5, 11, -8, 11, 14, 10}), metal().noOcclusion().randomTicks().lightLevel(s -> s.getValue(LampBlock.LIT) ? 15 : 0));
    public static final DeferredBlock<TrafficLightBlock> TRAFFIC_LIGHT = add("traffic_light", p -> new TrafficLightBlock(p, new double[]{5, 0, 5, 11, 16, 10}), metal().noOcclusion().randomTicks().lightLevel(s -> s.getValue(TrafficLightBlock.PHASE) == 3 ? 0 : 6));
    public static final DeferredBlock<VariantBlock> ROAD_SIGN = add("road_sign", p -> new VariantBlock(p, new double[]{7, 0, 7, 9, 16, 9}, new double[]{1, 3, 6, 15, 16, 7}), metal().noOcclusion().noCollission());
    public static final DeferredBlock<VariantBlock> SIGN_BOARD = add("sign_board", p -> new VariantBlock(p, new double[]{0, 0, 13, 16, 16, 16}), metal().noOcclusion().lightLevel(s -> 9));
    public static final DeferredBlock<ShapeBlock> HYDRANT = add("hydrant", p -> new ShapeBlock(p, new double[]{5, 0, 5, 11, 12, 11}), metal().noOcclusion());
    public static final DeferredBlock<ShapeBlock> BIN = add("bin", p -> new ShapeBlock(p, new double[]{4, 0, 4, 12, 14, 12}), metal().noOcclusion());
    public static final DeferredBlock<ShapeBlock> BENCH = add("bench", p -> new ShapeBlock(p, new double[]{0, 0, 3, 16, 8, 13}, new double[]{0, 8, 11, 16, 16, 13}), Properties.of().mapColor(MapColor.WOOD).strength(1.5f).noOcclusion().sound(SoundType.WOOD));
    public static final DeferredBlock<FuelPumpBlock> FUEL_PUMP = add("fuel_pump", p -> new FuelPumpBlock(p, new double[]{3, 0, 4, 13, 16, 12}), metal().noOcclusion());
    public static final DeferredBlock<ShapeBlock> AC_UNIT = add("ac_unit", p -> new ShapeBlock(p, new double[]{1, 0, 2, 15, 13, 14}), metal().noOcclusion());

    // ---- energetyka
    public static final DeferredBlock<ShapeBlock> POWER_POLE = add("power_pole", p -> new ShapeBlock(p, new double[]{6, 0, 6, 10, 16, 10}), Properties.of().mapColor(MapColor.WOOD).strength(2).noOcclusion().sound(SoundType.WOOD));
    public static final DeferredBlock<PowerPoleBlock> POWER_POLE_TOP = add("power_pole_top", p -> new PowerPoleBlock(p, new double[]{6, 0, 6, 10, 14, 10}, new double[]{-8, 8, 7, 24, 10, 9}), Properties.of().mapColor(MapColor.WOOD).strength(2).noOcclusion().sound(SoundType.WOOD));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<PowerPoleEntity>> POWER_POLE_ENTITY = ENTITIES.register("power_pole",
            () -> BlockEntityType.Builder.of(PowerPoleEntity::new, POWER_POLE_TOP.get()).build(null));

    private ModBlocks() {}

    private static Properties metal() { return Properties.of().mapColor(MapColor.METAL).strength(2, 6).sound(SoundType.METAL); }

    private static Properties road() { return Properties.of().mapColor(MapColor.COLOR_GRAY).strength(1.8f, 8).sound(SoundType.STONE); }

    private static <T extends Block> DeferredBlock<T> add(String id, Function<Properties, T> make, Properties p) { return BLOCKS.registerBlock(id, make, p); }
}
