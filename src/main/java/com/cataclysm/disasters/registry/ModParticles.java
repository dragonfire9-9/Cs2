package com.cataclysm.disasters.registry;

import com.cataclysm.disasters.NaturalDisasters;
import net.fabricmc.fabric.api.particle.v1.FabricParticleTypes;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.BuiltInRegistries;

public final class ModParticles {
    public static final SimpleParticleType DEBRIS = reg("debris");
    public static final SimpleParticleType DUST = reg("dust_cloud");
    public static final SimpleParticleType ASH = reg("ash");
    public static final SimpleParticleType EMBER = reg("ember");
    public static final SimpleParticleType SMOKE = reg("heavy_smoke");
    public static final SimpleParticleType SNOW = reg("blizzard_snow");
    public static final SimpleParticleType SAND = reg("sand_grain");
    public static final SimpleParticleType HAIL = reg("hail_shard");
    public static final SimpleParticleType RAIN = reg("storm_rain");
    public static final SimpleParticleType SPRAY = reg("water_spray");
    public static final SimpleParticleType LEAF = reg("storm_leaf");
    public static final SimpleParticleType FUNNEL = reg("funnel_cloud");
    public static final SimpleParticleType SHOCKWAVE = reg("shockwave");
    public static final SimpleParticleType FIRE_TONGUE = reg("fire_tongue");
    public static final SimpleParticleType FALLING_ROCK = reg("falling_rock");

    private static SimpleParticleType reg(String name) {
        return Registry.register(BuiltInRegistries.PARTICLE_TYPE, NaturalDisasters.id(name), FabricParticleTypes.simple(true));
    }

    public static void init() {}
}
