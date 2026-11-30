package com.cataclysm.disasters.disaster;

import com.cataclysm.disasters.config.DisasterConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BiomeTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;

/**
 * Dimension-wide atmospheric state: a slowly wandering wind field, barometric pressure that drops ahead of
 * storms, accumulated rainfall (drives floods/landslides) and dryness (drives droughts/wildfires).
 */
public class EnvironmentTracker {
    public float windDir;          // radians
    public float windSpeed = 4f;   // m/s at 10 m
    public float pressure = 1013f; // hPa
    public float rainfall;         // 0..1 soil saturation
    public float dryness;          // 0..1 drought index
    private float windTarget = 5f;
    private final RandomSource random = RandomSource.create();

    public void tick(ServerLevel level, float stormBoost) {
        boolean rain = level.isRaining();
        boolean thunder = level.isThundering();
        if (level.getGameTime() % 20 == 0) {
            windDir += (random.nextFloat() - 0.5f) * 0.06f;
            if (random.nextInt(40) == 0) windTarget = 2f + random.nextFloat() * 8f + (rain ? 6f : 0f) + (thunder ? 10f : 0f);
            float target = windTarget + stormBoost;
            windSpeed += (target - windSpeed) * 0.05f;
            float pTarget = 1016f - (rain ? 9f : 0f) - (thunder ? 14f : 0f) - stormBoost * 1.5f;
            pressure += (pTarget - pressure) * 0.02f + (random.nextFloat() - 0.5f) * 0.2f;
            if (rain) {
                rainfall = Math.min(1f, rainfall + (thunder ? 0.0045f : 0.0022f));
                dryness = Math.max(0f, dryness - 0.01f);
            } else {
                rainfall = Math.max(0f, rainfall - 0.0012f);
                boolean day = level.isDay();
                dryness = Math.min(1f, dryness + (day ? 0.0008f : 0.0003f));
            }
        }
    }

    public int season(ServerLevel level) {
        if (!DisasterConfig.get().seasons) return 1;
        long day = level.getDayTime() / 24000L;
        return (int) Math.floorMod(day / Math.max(1, DisasterConfig.get().seasonLengthDays), 4L);
    }

    public Conditions sample(ServerLevel level, BlockPos pos, DisasterManager manager) {
        Holder<Biome> holder = level.getBiome(pos);
        Biome biome = holder.value();
        float baseTemp = biome.getBaseTemperature();
        float downfall = biome.climateSettings.downfall();
        int season = season(level);
        float seasonOffset = switch (season) { case 0 -> 0f; case 1 -> 7f; case 2 -> -2f; default -> -11f; };
        long time = level.getDayTime() % 24000L;
        float diurnal = Mth.cos((float) ((time - 6000) / 24000.0 * Math.PI * 2)) * 4.5f;
        float altitude = Math.max(0, pos.getY() - 64) * 0.065f;
        float tempC = baseTemp * 28f - 4f + seasonOffset + diurnal - altitude + dryness * 6f - (level.isRaining() ? 3f : 0f);
        float humidity = Mth.clamp(downfall * 85f + (level.isRaining() ? 25f : 0f) - dryness * 35f + rainfall * 10f, 3f, 100f);
        boolean rain = level.isRaining(), thunder = level.isThundering();
        int weather = thunder ? 2 : rain ? 1 : 0;
        float wind = windSpeed + manager.localWindBoost(pos);
        // Convective instability: warm, humid air under falling pressure.
        float instability = Mth.clamp(((tempC - 12f) / 20f) * (humidity / 100f) * (1f + (1013f - pressure) / 15f) + (thunder ? 0.35f : 0f), 0f, 1f);

        boolean ocean = holder.is(BiomeTags.IS_OCEAN) || holder.is(BiomeTags.IS_BEACH);
        boolean nearOcean = ocean || isNearOcean(level, pos);
        boolean mountain = holder.is(BiomeTags.IS_MOUNTAIN) || holder.is(BiomeTags.IS_HILL) || pos.getY() > 110;
        boolean desert = holder.is(Biomes.DESERT) || holder.is(BiomeTags.IS_BADLANDS);
        boolean forest = holder.is(BiomeTags.IS_FOREST) || holder.is(BiomeTags.IS_TAIGA) || holder.is(BiomeTags.IS_SAVANNA);
        boolean river = holder.is(BiomeTags.IS_RIVER);
        boolean cold = biome.coldEnoughToSnow(pos) || tempC < -1f;
        boolean night = !level.isDay();
        float[] r = new float[DisasterType.values().length];
        float springSummer = season == 0 || season == 1 ? 1f : 0.5f;
        r[DisasterType.SUPERCELL.ordinal()] = clamp(instability * (thunder ? 1f : rain ? 0.45f : 0.1f) * springSummer * (cold ? 0.1f : 1f));
        r[DisasterType.TORNADO.ordinal()] = clamp(instability * (thunder ? 0.85f : 0.05f) * (season == 0 ? 1.2f : springSummer) * (mountain ? 0.3f : 1f) * (manager.hasActive(DisasterType.SUPERCELL) ? 1.6f : 1f) * (cold ? 0f : 1f));
        r[DisasterType.HURRICANE.ordinal()] = clamp((tempC > 24 ? (tempC - 22f) / 10f : 0f) * (nearOcean ? 1f : 0.05f) * (rain ? 1f : 0.3f) * (season == 1 || season == 2 ? 1f : 0.2f));
        r[DisasterType.FLASH_FLOOD.ordinal()] = clamp((rainfall - 0.25f) * 1.6f * (river || pos.getY() < 70 ? 1.2f : 0.6f) * (rain ? 1f : 0.3f) * (cold ? 0.2f : 1f));
        r[DisasterType.TSUNAMI.ordinal()] = clamp((nearOcean ? 0.08f : 0f) + (nearOcean && manager.hasActive(DisasterType.EARTHQUAKE) ? 0.8f : 0f));
        r[DisasterType.EARTHQUAKE.ordinal()] = clamp(0.12f + (mountain ? 0.12f : 0f) + (manager.hasActive(DisasterType.VOLCANO) ? 0.5f : 0f));
        r[DisasterType.VOLCANO.ordinal()] = clamp(0.03f + (mountain ? 0.1f : 0f) + (baseTemp >= 1.5f ? 0.08f : 0f) + (manager.hasActive(DisasterType.EARTHQUAKE) ? 0.15f : 0f));
        r[DisasterType.WILDFIRE.ordinal()] = clamp((dryness - 0.2f) * 1.4f * (tempC > 18 ? 1f + (tempC - 18) / 15f : 0.3f) * (forest || holder.is(BiomeTags.IS_SAVANNA) ? 1.3f : 0.6f) * (rain ? 0f : 1f) * (humidity < 40 ? 1.3f : 0.7f) * (manager.hasActive(DisasterType.DROUGHT) ? 1.8f : 1f));
        r[DisasterType.BLIZZARD.ordinal()] = clamp((cold ? 0.55f : 0f) * (rain ? 1.4f : 0.15f) * (season == 3 ? 1.5f : 0.6f) + (season == 3 && rain && tempC < 3 ? 0.25f : 0f));
        r[DisasterType.SANDSTORM.ordinal()] = clamp((desert ? 0.5f : 0f) * (rain ? 0.05f : 1f) * (0.4f + wind / 18f) * (1f + dryness));
        r[DisasterType.METEOR_SHOWER.ordinal()] = clamp((night ? 0.12f : 0.01f) * (rain ? 0.2f : 1f) + (night && level.getMoonPhase() == 4 ? 0.1f : 0f));
        r[DisasterType.WINDSTORM.ordinal()] = clamp((wind - 9f) / 14f + (thunder ? 0.15f : 0f));
        r[DisasterType.LANDSLIDE.ordinal()] = clamp((mountain ? 0.35f : 0.03f) * (0.3f + rainfall * 1.6f) + (manager.hasActive(DisasterType.EARTHQUAKE) ? 0.3f : 0f));
        r[DisasterType.DROUGHT.ordinal()] = clamp((dryness - 0.35f) * 1.5f * (tempC > 20 ? 1.3f : 0.4f) * (season == 1 ? 1.4f : 0.7f) * (rain ? 0f : 1f));
        r[DisasterType.HAILSTORM.ordinal()] = clamp(instability * (thunder ? 0.75f : rain ? 0.25f : 0f) * (tempC < 28 && tempC > 2 ? 1f : 0.3f));
        String biomeName = holder.unwrapKey().map(k -> k.location().getPath().replace('_', ' ')).orElse("unknown");
        return new Conditions(tempC, humidity, wind, windDir, pressure, rainfall, dryness, instability, season, weather, biomeName, r);
    }

    private static boolean isNearOcean(ServerLevel level, BlockPos pos) {
        for (int i = 0; i < 8; i++) {
            double a = i / 8.0 * Math.PI * 2;
            BlockPos p = pos.offset((int) (Math.cos(a) * 64), 0, (int) (Math.sin(a) * 64));
            if (level.getBiome(p).is(BiomeTags.IS_OCEAN)) return true;
        }
        return false;
    }

    private static float clamp(float v) { return Mth.clamp(v, 0f, 1f); }

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putFloat("windDir", windDir); t.putFloat("windSpeed", windSpeed); t.putFloat("pressure", pressure);
        t.putFloat("rainfall", rainfall); t.putFloat("dryness", dryness);
        return t;
    }

    public void load(CompoundTag t) {
        windDir = t.getFloat("windDir"); windSpeed = t.contains("windSpeed") ? t.getFloat("windSpeed") : 4f;
        pressure = t.contains("pressure") ? t.getFloat("pressure") : 1013f; rainfall = t.getFloat("rainfall"); dryness = t.getFloat("dryness");
    }
}
