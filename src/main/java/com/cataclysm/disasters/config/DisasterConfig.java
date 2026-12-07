package com.cataclysm.disasters.config;

import com.cataclysm.disasters.NaturalDisasters;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * JSON configuration stored in config/natural_disasters.json. Server-side values control simulation,
 * client-side values control visual fidelity. Missing keys fall back to defaults and the file is
 * re-written so new options appear automatically.
 */
public final class DisasterConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static Data data = new Data();

    public static final class Data {
        // ---------- Simulation (server) ----------
        public boolean naturalDisasters = true;
        /** Multiplier applied to every natural formation probability. 0 disables, 2 doubles. */
        public double naturalFrequency = 1.0;
        /** Minimum ticks between natural disasters anywhere in a dimension. */
        public int globalCooldownTicks = 20 * 60 * 6;
        /** Minimum ticks before the same disaster type may form naturally again. */
        public int typeCooldownTicks = 20 * 60 * 20;
        /** Highest intensity that natural formation can produce (1-5). */
        public int maxNaturalIntensity = 4;
        public int maxActiveDisasters = 6;
        /** Disasters whose areas collide fuse into one hybrid catastrophe (Firenado, Megathrust, ...). */
        public boolean disasterMerging = true;
        public boolean blockDestruction = true;
        /** Hard cap on block modifications per tick per dimension. Disasters queue work beyond this. */
        public int maxBlockChangesPerTick = 700;
        public int maxDebrisEntities = 120;
        /** Debris that lands has this chance to settle as a block (otherwise shatters into particles). */
        public double debrisPlaceChance = 0.35;
        public boolean disastersControlWeather = true;
        public boolean protectBlockEntities = true;
        public boolean dropItemsFromDestroyedBlocks = false;
        /** Whether non-operators may trigger disasters with the remote. */
        public boolean remoteRequiresOp = false;
        public int remoteCountdownSeconds = 3;
        /** How far the remote can designate a target (blocks). */
        public int remoteRange = 160;
        public boolean seasons = true;
        public int seasonLengthDays = 8;
        public boolean naturalAlerts = true;
        public Map<String, Boolean> enabledDisasters = new LinkedHashMap<>();

        // ---------- Visuals (client) ----------
        /** 0.0 - 2.0 multiplier on all disaster particles. */
        public double particleDensity = 1.0;
        public double cameraShakeStrength = 1.0;
        public boolean atmosphericFog = true;
        public boolean colorGrading = true;
        public boolean lightningFlashes = true;
        public boolean renderFunnelMeshes = true;
        public boolean disasterSounds = true;
        public boolean hudAlerts = true;
        public int maxClientParticlesPerTick = 220;
        /** Cinematic post-processing: FULL (bloom, light shafts, haze, grade), LITE (haze and grade only) or OFF. */
        public String cinematicPostFx = "FULL";
        /** Countdown presentation: cinematic bars, giant numerals and the launch stinger. */
        public boolean cinematicCountdown = true;
        /** Film-style soft volumetric sprites for smoke, dust, flame, spray and funnel debris. */
        public boolean softParticles = true;
        public boolean godRays = true;
        public double filmGrain = 0.35;
        /** Widescreen bars that fade in while you are inside a disaster. */
        public boolean letterbox = false;
    }

    public static Data get() { return data; }

    public static boolean isEnabled(String disasterId) {
        return data.enabledDisasters.getOrDefault(disasterId, true);
    }

    private static Path path() { return FabricLoader.getInstance().getConfigDir().resolve("natural_disasters.json"); }

    public static void load() {
        Path p = path();
        try {
            if (Files.exists(p)) {
                try (Reader r = Files.newBufferedReader(p)) {
                    Data d = GSON.fromJson(r, Data.class);
                    if (d != null) data = d;
                }
            }
        } catch (Exception e) {
            NaturalDisasters.LOG.error("Failed to read config, using defaults", e);
            data = new Data();
        }
        for (var t : com.cataclysm.disasters.disaster.DisasterType.values()) data.enabledDisasters.putIfAbsent(t.id, true);
        data.maxNaturalIntensity = Math.max(1, Math.min(5, data.maxNaturalIntensity));
        data.maxBlockChangesPerTick = Math.max(16, data.maxBlockChangesPerTick);
        data.particleDensity = Math.max(0, Math.min(2, data.particleDensity));
        save();
    }

    public static void save() {
        try {
            Files.createDirectories(path().getParent());
            try (Writer w = Files.newBufferedWriter(path())) { GSON.toJson(data, w); }
        } catch (Exception e) {
            NaturalDisasters.LOG.error("Failed to save config", e);
        }
    }
}
