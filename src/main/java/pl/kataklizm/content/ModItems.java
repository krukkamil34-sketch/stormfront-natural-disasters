package pl.kataklizm.content;

import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.DoubleHighBlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import pl.kataklizm.Kataklizm;

import java.util.List;

/** Przedmioty i zakładka w trybie kreatywnym. */
public final class ModItems {
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Kataklizm.MODID);
    public static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, Kataklizm.MODID);

    public static final DeferredItem<ConsoleItem> CONSOLE = ITEMS.registerItem("disaster_console", p -> new ConsoleItem(p, true), new Item.Properties().stacksTo(1));
    /** Id zostało z poprzedniej wersji moda, żeby barometry graczy nie przepadły. */
    public static final DeferredItem<ConsoleItem> TABLET = ITEMS.registerItem("barometer", p -> new ConsoleItem(p, false), new Item.Properties().stacksTo(1));
    public static final DeferredItem<ExtinguisherItem> EXTINGUISHER = ITEMS.registerItem("fire_extinguisher", ExtinguisherItem::new, new Item.Properties().durability(160));

    private static final List<DeferredBlock<? extends Block>> BLOCKS = List.of(ModBlocks.SIREN, ModBlocks.WEATHER_STATION, ModBlocks.SANDBAG, ModBlocks.REINFORCED_CONCRETE,
            ModBlocks.ASPHALT, ModBlocks.ASPHALT_DASH, ModBlocks.ASPHALT_LINE, ModBlocks.ASPHALT_ZEBRA, ModBlocks.ASPHALT_PARKING, ModBlocks.CRACKED_ASPHALT,
            ModBlocks.SIDEWALK, ModBlocks.SIDEWALK_SLAB, ModBlocks.LAMP_POST, ModBlocks.STREET_LAMP, ModBlocks.TRAFFIC_LIGHT, ModBlocks.ROAD_SIGN, ModBlocks.SIGN_BOARD,
            ModBlocks.GUARDRAIL, ModBlocks.CONCRETE_BARRIER, ModBlocks.HYDRANT, ModBlocks.BIN, ModBlocks.BENCH, ModBlocks.FUEL_PUMP, ModBlocks.AC_UNIT,
            ModBlocks.POWER_POLE, ModBlocks.POWER_POLE_TOP, ModBlocks.RUBBLE, ModBlocks.CHARRED_LOG, ModBlocks.SCORCHED_EARTH, ModBlocks.HAIL);

    static {
        BLOCKS.forEach(ITEMS::registerSimpleBlockItem);
        ITEMS.register("shelter_door", () -> new DoubleHighBlockItem(ModBlocks.SHELTER_DOOR.get(), new Item.Properties()));
    }

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> TAB = TABS.register("kataklizm", () -> CreativeModeTab.builder()
            .title(Component.translatable("itemGroup.kataklizm")).icon(() -> CONSOLE.get().getDefaultInstance())
            .displayItems((params, out) -> ITEMS.getEntries().forEach(i -> out.accept(i.get()))).build());

    private ModItems() {}
}
