package pl.kataklizm;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.TagsUpdatedEvent;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import pl.kataklizm.content.ModBlocks;
import pl.kataklizm.content.ModEntities;
import pl.kataklizm.content.ModItems;
import pl.kataklizm.content.ModSounds;
import pl.kataklizm.net.Net;
import pl.kataklizm.world.Commands;
import pl.kataklizm.world.Materials;
import pl.kataklizm.world.WaterOverlay;
import pl.kataklizm.world.WorldWeather;

/** Kataklizm: symulator klęsk żywiołowych. */
@Mod(Kataklizm.MODID)
public class Kataklizm {
    public static final String MODID = "kataklizm";

    public Kataklizm(IEventBus bus, ModContainer container) {
        container.registerConfig(ModConfig.Type.COMMON, Config.SPEC);
        ModBlocks.BLOCKS.register(bus);
        ModBlocks.ENTITIES.register(bus);
        ModItems.ITEMS.register(bus);
        ModItems.TABS.register(bus);
        ModEntities.ENTITIES.register(bus);
        ModSounds.SOUNDS.register(bus);
        bus.addListener(Net::register);

        NeoForge.EVENT_BUS.addListener((LevelTickEvent.Post e) -> {
            if (e.getLevel() instanceof ServerLevel level && WorldWeather.supports(level)) WorldWeather.get(level).tick();
        });
        NeoForge.EVENT_BUS.addListener((RegisterCommandsEvent e) -> Commands.register(e.getDispatcher()));
        NeoForge.EVENT_BUS.addListener((TagsUpdatedEvent e) -> Materials.clear());
        NeoForge.EVENT_BUS.addListener((LevelEvent.Unload e) -> { if (e.getLevel() instanceof Level level) WaterOverlay.forget(level); });
        // Powódź musi wiedzieć o ścianach i workach z piaskiem, które stawia gracz.
        NeoForge.EVENT_BUS.addListener((BlockEvent.EntityPlaceEvent e) -> changed(e));
        NeoForge.EVENT_BUS.addListener((BlockEvent.BreakEvent e) -> changed(e));
        NeoForge.EVENT_BUS.addListener((LivingEntityUseItemEvent.Finish e) -> {
            if (e.getEntity() instanceof ServerPlayer p && e.getItem().is(Items.POTION) && WorldWeather.supports(p.level())) WorldWeather.get(p.serverLevel()).forces.drink(p);
        });
    }

    private static void changed(BlockEvent e) {
        if (e.getLevel() instanceof ServerLevel level && WorldWeather.supports(level)) {
            WorldWeather w = WorldWeather.get(level);
            if (w.flood != null) w.flood.touched(e.getPos());
        }
    }

    public static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath(MODID, path); }
}
