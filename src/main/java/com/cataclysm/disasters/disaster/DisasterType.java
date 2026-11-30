package com.cataclysm.disasters.disaster;

import com.cataclysm.disasters.disaster.impl.*;

import java.util.function.Supplier;

/** Catalogue of every disaster. Order is the network/save id, append only. */
public enum DisasterType {
    TORNADO("tornado", "Tornado", Category.ATMOSPHERIC, 0x9FB4C7, 4, 3, TornadoDisaster::new,
            "A violently rotating column of air extending from a supercell to the ground. Lifts debris, shreds structures and hurls entities.",
            new String[]{"EF0-EF1 rope funnel, strips leaves and crops", "EF2 cone funnel, lifts wood structures", "EF3 wedge, strips soil and tears buildings", "EF4 multi-vortex, levels masonry", "EF5 mile-wide wedge, scours the land to stone"}),
    SUPERCELL("supercell", "Supercell Thunderstorm", Category.ATMOSPHERIC, 0x5D6B8A, 3, 2, SupercellDisaster::new,
            "A rotating thunderstorm with a persistent mesocyclone. Frequent lightning, torrential rain, hail and tornadogenesis.",
            new String[]{"Isolated storm, occasional lightning", "Strong storm, gusts and frequent lightning", "Severe storm, hail and tornado risk", "Tornadic supercell, large hail", "Long-track tornadic outbreak"}),
    HURRICANE("hurricane", "Hurricane", Category.ATMOSPHERIC, 0x6E8FA8, 5, 4, HurricaneDisaster::new,
            "A massive tropical cyclone. Extreme sustained winds, a calm eye, torrential rain and coastal storm surge.",
            new String[]{"Category 1: damaging winds", "Category 2: extensive tree damage", "Category 3: devastating, storm surge", "Category 4: catastrophic structural failure", "Category 5: total destruction of the coast"}),
    FLASH_FLOOD("flash_flood", "Flash Flood", Category.HYDROLOGICAL, 0x3E7CB1, 3, 2, FlashFloodDisaster::new,
            "Rapid flooding of low terrain after extreme rainfall. Water rises within minutes and sweeps entities away.",
            new String[]{"Ankle-deep runoff in valleys", "Rising water, strong currents", "Valleys flood several blocks deep", "Towns submerged, debris-laden torrents", "Catastrophic basin-wide inundation"}),
    TSUNAMI("tsunami", "Tsunami", Category.HYDROLOGICAL, 0x1F5F8B, 5, 5, TsunamiDisaster::new,
            "A series of ocean waves triggered by seismic displacement. A wall of water surges inland, flattening the coast.",
            new String[]{"3 block surge, coastal flooding", "6 block wave, destroys beach structures", "9 block wave, penetrates far inland", "12 block wall, sweeps away towns", "15+ block megatsunami"}),
    EARTHQUAKE("earthquake", "Earthquake", Category.GEOLOGICAL, 0x8A6A4A, 4, 3, EarthquakeDisaster::new,
            "Sudden release of tectonic stress. Violent ground shaking, fissures, collapsing structures and landslides.",
            new String[]{"M4.5 light shaking, cracked stone", "M5.5 moderate, unstable blocks fall", "M6.5 strong, fissures open", "M7.5 major, structures collapse", "M8.5 great quake, the ground tears apart"}),
    VOLCANO("volcano", "Volcanic Eruption", Category.GEOLOGICAL, 0xC2491D, 5, 4, VolcanoDisaster::new,
            "A volcano rises and erupts: lava fountains, volcanic bombs, ash clouds and flowing lava.",
            new String[]{"VEI 1 effusive lava flows", "VEI 2 strombolian bursts", "VEI 3 vulcanian blasts, ash plume", "VEI 4 plinian column, bomb barrages", "VEI 5+ cataclysmic eruption, pyroclastic flows"}),
    WILDFIRE("wildfire", "Wildfire", Category.CLIMATIC, 0xE0661E, 3, 2, WildfireDisaster::new,
            "A fast-moving fire front driven by wind through dry vegetation, leaving scorched earth behind.",
            new String[]{"Brush fire", "Spreading grass and forest fire", "Crown fire, rapid spread", "Firestorm with ember showers", "Mega-fire, unstoppable front"}),
    BLIZZARD("blizzard", "Blizzard", Category.CLIMATIC, 0xD4E6F1, 3, 2, BlizzardDisaster::new,
            "Severe winter storm with whiteout visibility, deep snow accumulation and lethal cold.",
            new String[]{"Heavy snowfall", "Drifting snow, freezing water", "Whiteout, frostbite risk", "Deep accumulation, lethal cold", "Polar vortex collapse"}),
    SANDSTORM("sandstorm", "Sandstorm", Category.CLIMATIC, 0xC9A46B, 2, 2, SandstormDisaster::new,
            "A wall of wind-driven sand and dust. Visibility drops to near zero and dunes migrate.",
            new String[]{"Blowing dust", "Dust storm, reduced visibility", "Haboob wall, sand drifts", "Severe abrasion, blinding sand", "Apocalyptic haboob"}),
    METEOR_SHOWER("meteor_shower", "Meteor Shower", Category.COSMIC, 0xB06AE0, 4, 3, MeteorShowerDisaster::new,
            "Fragments of a comet enter the atmosphere. Burning meteors streak across the sky and impact the surface.",
            new String[]{"Shooting stars, small fragments", "Fireballs, minor impacts", "Bolide impacts, small craters", "Heavy bombardment, large craters", "Extinction-level impactor"}),
    WINDSTORM("windstorm", "Extreme Windstorm", Category.ATMOSPHERIC, 0x9DB5A0, 3, 2, WindstormDisaster::new,
            "A derecho of straight-line winds. Uproots trees, strips roofs and turns loose objects into projectiles.",
            new String[]{"Gale, branches and leaves", "Storm-force winds", "Hurricane-force derecho", "Uprooting winds, flying debris", "Super-derecho"}),
    LANDSLIDE("landslide", "Landslide", Category.GEOLOGICAL, 0x7B5B3A, 3, 2, LandslideDisaster::new,
            "A slope fails and an avalanche of earth and rock slides downhill, burying everything in its path.",
            new String[]{"Shallow soil slip", "Debris flow", "Large earth slide", "Rock avalanche", "Catastrophic mountain collapse"}),
    DROUGHT("drought", "Drought", Category.CLIMATIC, 0xD8B45A, 2, 1, DroughtDisaster::new,
            "An extended heatwave and absence of rain. Water evaporates, vegetation dies and fire risk soars.",
            new String[]{"Dry spell", "Moderate drought, crops wilt", "Severe drought, ponds dry up", "Extreme drought, vegetation dies", "Exceptional megadrought"}),
    HAILSTORM("hailstorm", "Hailstorm", Category.ATMOSPHERIC, 0xA9C8E0, 3, 2, HailstormDisaster::new,
            "Ice stones fall from towering storm clouds, smashing glass, crops and anything caught outside.",
            new String[]{"Pea-sized hail", "Marble-sized hail", "Golf-ball hail, glass shatters", "Baseball hail, roofs damaged", "Giant hail, lethal barrage"});

    public enum Category { ATMOSPHERIC, HYDROLOGICAL, GEOLOGICAL, CLIMATIC, COSMIC }

    public final String id;
    public final String displayName;
    public final Category category;
    public final int color;
    public final int baseThreat;
    public final int difficulty;
    public final String description;
    public final String[] intensityNotes;
    private final Supplier<Disaster> factory;

    DisasterType(String id, String name, Category category, int color, int threat, int difficulty, Supplier<Disaster> factory, String description, String[] notes) {
        this.id = id; this.displayName = name; this.category = category; this.color = color; this.baseThreat = threat;
        this.difficulty = difficulty; this.factory = factory; this.description = description; this.intensityNotes = notes;
    }

    public Disaster create() { return factory.get(); }

    public static DisasterType byId(int ordinal) {
        DisasterType[] v = values();
        return ordinal >= 0 && ordinal < v.length ? v[ordinal] : TORNADO;
    }

    public static DisasterType byName(String name) {
        for (DisasterType t : values()) if (t.id.equalsIgnoreCase(name)) return t;
        return null;
    }

    public static String intensityName(int level) {
        return switch (level) { case 1 -> "Minor"; case 2 -> "Moderate"; case 3 -> "Severe"; case 4 -> "Extreme"; default -> "Catastrophic"; };
    }
}
