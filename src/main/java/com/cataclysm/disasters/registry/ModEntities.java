package com.cataclysm.disasters.registry;

import com.cataclysm.disasters.NaturalDisasters;
import com.cataclysm.disasters.entity.*;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;

public final class ModEntities {
    public static final EntityType<DebrisEntity> DEBRIS = Registry.register(BuiltInRegistries.ENTITY_TYPE, NaturalDisasters.id("debris"),
            EntityType.Builder.<DebrisEntity>of(DebrisEntity::new, MobCategory.MISC).sized(0.8F, 0.8F).clientTrackingRange(10).updateInterval(2).build("debris"));
    public static final EntityType<MeteorEntity> METEOR = Registry.register(BuiltInRegistries.ENTITY_TYPE, NaturalDisasters.id("meteor"),
            EntityType.Builder.<MeteorEntity>of(MeteorEntity::new, MobCategory.MISC).sized(1.5F, 1.5F).clientTrackingRange(16).updateInterval(1).fireImmune().build("meteor"));
    public static final EntityType<VolcanicBombEntity> VOLCANIC_BOMB = Registry.register(BuiltInRegistries.ENTITY_TYPE, NaturalDisasters.id("volcanic_bomb"),
            EntityType.Builder.<VolcanicBombEntity>of(VolcanicBombEntity::new, MobCategory.MISC).sized(0.9F, 0.9F).clientTrackingRange(12).updateInterval(1).fireImmune().build("volcanic_bomb"));
    public static final EntityType<HailstoneEntity> HAILSTONE = Registry.register(BuiltInRegistries.ENTITY_TYPE, NaturalDisasters.id("hailstone"),
            EntityType.Builder.<HailstoneEntity>of(HailstoneEntity::new, MobCategory.MISC).sized(0.3F, 0.3F).clientTrackingRange(6).updateInterval(2).build("hailstone"));

    public static void init() {}
}
