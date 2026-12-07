package com.cataclysm.disasters.disaster;

import java.util.HashMap;
import java.util.Map;

import static com.cataclysm.disasters.disaster.DisasterType.*;

/** Names for the hybrid catastrophes formed when two disasters collide and fuse. */
public final class Catastrophes {
    private static final Map<Long, String> NAMES = new HashMap<>();

    private static void n(DisasterType a, DisasterType b, String name) { NAMES.put(key(a, b), name); }
    private static long key(DisasterType a, DisasterType b) {
        int x = Math.min(a.ordinal(), b.ordinal()), y = Math.max(a.ordinal(), b.ordinal());
        return (long) x << 32 | y;
    }

    static {
        n(TORNADO, WILDFIRE, "Firenado");
        n(TORNADO, VOLCANO, "Magma Cyclone");
        n(TORNADO, SANDSTORM, "Haboob Vortex");
        n(TORNADO, BLIZZARD, "Cryo Twister");
        n(TORNADO, TSUNAMI, "Waterspout Surge");
        n(TORNADO, FLASH_FLOOD, "Waterspout");
        n(TORNADO, HURRICANE, "Hypercane");
        n(TORNADO, METEOR_SHOWER, "Starfall Vortex");
        n(TORNADO, EARTHQUAKE, "Rending Vortex");
        n(TORNADO, HAILSTORM, "Ice Cannon Vortex");
        n(TORNADO, DROUGHT, "Dust Devil Titan");
        n(TORNADO, LANDSLIDE, "Debris Cyclone");
        n(TORNADO, WINDSTORM, "Twin Gale Vortex");
        n(VOLCANO, TSUNAMI, "Steam Cataclysm");
        n(VOLCANO, FLASH_FLOOD, "Lahar Torrent");
        n(VOLCANO, EARTHQUAKE, "Tectonic Eruption");
        n(VOLCANO, BLIZZARD, "Glacial Eruption");
        n(VOLCANO, METEOR_SHOWER, "Extinction Event");
        n(VOLCANO, WILDFIRE, "Inferno");
        n(VOLCANO, HURRICANE, "Ashen Hurricane");
        n(VOLCANO, SUPERCELL, "Dirty Thunderstorm");
        n(VOLCANO, LANDSLIDE, "Pyroclastic Collapse");
        n(VOLCANO, SANDSTORM, "Ash Desert");
        n(WILDFIRE, DROUGHT, "Megafire");
        n(WILDFIRE, WINDSTORM, "Firestorm");
        n(WILDFIRE, HURRICANE, "Fire Hurricane");
        n(WILDFIRE, SUPERCELL, "Pyrocumulonimbus");
        n(WILDFIRE, METEOR_SHOWER, "Hellfall");
        n(WILDFIRE, SANDSTORM, "Burning Haboob");
        n(WILDFIRE, BLIZZARD, "Fire and Ice");
        n(WILDFIRE, FLASH_FLOOD, "Boiling Flood");
        n(EARTHQUAKE, TSUNAMI, "Megathrust");
        n(EARTHQUAKE, LANDSLIDE, "Mountain Collapse");
        n(EARTHQUAKE, METEOR_SHOWER, "Impact Quake");
        n(EARTHQUAKE, FLASH_FLOOD, "Dam Burst");
        n(METEOR_SHOWER, TSUNAMI, "Impact Tsunami");
        n(METEOR_SHOWER, HURRICANE, "Cosmic Hurricane");
        n(METEOR_SHOWER, BLIZZARD, "Frozen Starfall");
        n(HURRICANE, FLASH_FLOOD, "Storm Surge");
        n(HURRICANE, TSUNAMI, "Superstorm Surge");
        n(HURRICANE, BLIZZARD, "Bomb Cyclone");
        n(HURRICANE, SUPERCELL, "Hyperstorm");
        n(BLIZZARD, HAILSTORM, "Ice Storm");
        n(BLIZZARD, WINDSTORM, "Polar Vortex");
        n(SANDSTORM, DROUGHT, "Dust Bowl");
        n(SANDSTORM, WINDSTORM, "Desert Gale");
        n(LANDSLIDE, FLASH_FLOOD, "Mudflow");
        n(SUPERCELL, HAILSTORM, "Derecho");
        n(SUPERCELL, FLASH_FLOOD, "Deluge");
        n(DROUGHT, WINDSTORM, "Scorched Gale");
    }

    private Catastrophes() {}

    public static String name(DisasterType a, DisasterType b) {
        String s = NAMES.get(key(a, b));
        return s != null ? s : a.displayName + "-" + b.displayName + " Catastrophe";
    }

    /** Stationary disasters anchor a fusion; moving ones are captured by them. */
    public static boolean anchored(DisasterType t) {
        return switch (t) { case VOLCANO, EARTHQUAKE, WILDFIRE, DROUGHT, FLASH_FLOOD, LANDSLIDE, TSUNAMI -> true; default -> false; };
    }
}
