package pl.kataklizm.content;

import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import pl.kataklizm.Kataklizm;

public final class Content {
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(Kataklizm.MODID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Kataklizm.MODID);
    private static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, Kataklizm.MODID);

    public static final DeferredBlock<SurgeWaterBlock> SURGE_WATER = BLOCKS.register("surge_water",
            () -> new SurgeWaterBlock(Fluids.WATER, BlockBehaviour.Properties.ofFullCopy(Blocks.WATER)));
    public static final DeferredBlock<RotatedPillarBlock> CHARRED_LOG = BLOCKS.register("charred_log",
            () -> new RotatedPillarBlock(BlockBehaviour.Properties.of().strength(1.0f).sound(SoundType.WOOD)));
    public static final DeferredBlock<Block> SCORCHED_EARTH = BLOCKS.register("scorched_earth",
            () -> new Block(BlockBehaviour.Properties.of().strength(0.5f).sound(SoundType.GRAVEL)));
    public static final DeferredBlock<SirenBlock> SIREN = BLOCKS.register("siren",
            () -> new SirenBlock(BlockBehaviour.Properties.of().strength(2.0f).sound(SoundType.METAL)));

    public static final DeferredItem<?> CHARRED_LOG_ITEM = ITEMS.registerSimpleBlockItem(CHARRED_LOG);
    public static final DeferredItem<?> SCORCHED_EARTH_ITEM = ITEMS.registerSimpleBlockItem(SCORCHED_EARTH);
    public static final DeferredItem<?> SIREN_ITEM = ITEMS.registerSimpleBlockItem(SIREN);
    public static final DeferredItem<BarometerItem> BAROMETER = ITEMS.register("barometer",
            () -> new BarometerItem(new Item.Properties().stacksTo(1)));

    static {
        TABS.register("main", () -> CreativeModeTab.builder()
                .title(Component.translatable("itemGroup.kataklizm"))
                .icon(() -> BAROMETER.get().getDefaultInstance())
                .displayItems((params, out) -> {
                    out.accept(BAROMETER.get());
                    out.accept(SIREN.get());
                    out.accept(CHARRED_LOG.get());
                    out.accept(SCORCHED_EARTH.get());
                })
                .build());
    }

    public static void register(IEventBus bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        TABS.register(bus);
    }
}
