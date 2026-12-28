package pl.kataklizm.content;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import pl.kataklizm.Kataklizm;
import pl.kataklizm.entity.DebrisEntity;
import pl.kataklizm.entity.FallingTreeEntity;

public final class ModEntities {
    public static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, Kataklizm.MODID);

    public static final DeferredHolder<EntityType<?>, EntityType<DebrisEntity>> DEBRIS = ENTITIES.register("debris",
            () -> EntityType.Builder.<DebrisEntity>of(DebrisEntity::new, MobCategory.MISC).sized(0.8f, 0.8f).clientTrackingRange(8).updateInterval(2).noSummon().build("debris"));
    public static final DeferredHolder<EntityType<?>, EntityType<FallingTreeEntity>> FALLING_TREE = ENTITIES.register("falling_tree",
            () -> EntityType.Builder.<FallingTreeEntity>of(FallingTreeEntity::new, MobCategory.MISC).sized(1, 1).clientTrackingRange(14).updateInterval(1).noSummon().build("falling_tree"));

    private ModEntities() {}
}
