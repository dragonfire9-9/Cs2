package com.cataclysm.disasters.disaster;

/**
 * Footprint, timing and presentation facts for each disaster at each intensity, used by the disaster wheel's
 * to-scale map, its fact plate, the HUD and the ground footprint marker. The numbers mirror the formulas the
 * server simulations use (see each disaster's radius() and computeDuration()).
 */
public final class DisasterSpecs {
    private DisasterSpecs() {}

    /** How the footprint is drawn from above. */
    public enum Shape { CIRCLE, VORTEX, TRACK, SWATH, CONE, FAULTS, SLOPE, SPREAD, IMPACTS }

    /**
     * @param area     radius (blocks) of everything the disaster touches
     * @param damage   radius (blocks) where it destroys or reshapes the land
     * @param core     radius of the core (funnel, eye, cone, crater); 0 when none
     * @param seconds  how long the active phase runs
     */
    public record Footprint(float area, float damage, float core, int seconds, Shape shape) {}

    public static Footprint footprint(DisasterType t, int I) {
        return switch (t) {
            case TORNADO -> { float fr = 2.5f + 2.7f * I; yield new Footprint(fr * 3.2f + 6, fr * 1.1f, fr, 45 + 25 * I, Shape.TRACK); }
            case SUPERCELL -> new Footprint(50 + 18 * I, 50 + 18 * I, (50 + 18 * I) * 0.22f, 150 + 60 * I, Shape.VORTEX);
            case HURRICANE -> new Footprint(110 + 35 * I, (110 + 35 * I) * 0.75f, 10 + 2.5f * I, 220 + 60 * I, Shape.VORTEX);
            case FLASH_FLOOD -> new Footprint(14 + 8 * I, 14 + 8 * I, 0, 90 + 40 * I, Shape.CIRCLE);
            case TSUNAMI -> new Footprint(25 + 22 * I, 18 + 9 * I, 0, 70 + 30 * I, Shape.SWATH);
            case EARTHQUAKE -> new Footprint(24 + 18 * I, 24 + 18 * I, 12 + 7 * I, 16 + 9 * I, Shape.FAULTS);
            case VOLCANO -> { float base = (10 + 5 * I) * 1.35f; yield new Footprint(base * 2 + 20, base, 2 + 0.7f * I, 190 + 30 * I, Shape.CONE); }
            case WILDFIRE -> new Footprint(20 + 18 * I, 20 + 18 * I, 4, 120 + 60 * I, Shape.SPREAD);
            case BLIZZARD -> new Footprint(45 + 22 * I, 45 + 22 * I, 0, 150 + 60 * I, Shape.CIRCLE);
            case SANDSTORM -> new Footprint(50 + 20 * I, 50 + 20 * I, 0, 110 + 50 * I, Shape.SWATH);
            case METEOR_SHOWER -> new Footprint(50 + 20 * I, 50 + 20 * I, I >= 5 ? 11 : 1.5f + I * 1.1f, 40 + 20 * I, Shape.IMPACTS);
            case WINDSTORM -> new Footprint(70 + 30 * I, 70 + 30 * I, 0, 100 + 40 * I, Shape.SWATH);
            case LANDSLIDE -> new Footprint(14 + 8 * I + 10, 4 + 2 * I, 14 + 8 * I, 30 + 10 * I, Shape.SLOPE);
            case DROUGHT -> new Footprint(60 + 30 * I, 60 + 30 * I, 0, 240 + 120 * I, Shape.CIRCLE);
            case HAILSTORM -> new Footprint(35 + 15 * I, 35 + 15 * I, 0, 90 + 40 * I, Shape.IMPACTS);
        };
    }

    public static String shortName(DisasterType t) {
        return switch (t) {
            case SUPERCELL -> "SUPERCELL";
            case FLASH_FLOOD -> "FLASH FLOOD";
            case VOLCANO -> "VOLCANO";
            case METEOR_SHOWER -> "METEORS";
            case WINDSTORM -> "WINDSTORM";
            default -> t.displayName.toUpperCase();
        };
    }

    /** What it does to the player, shown on the wheel's plate. */
    public static String effectOnYou(DisasterType t) {
        return switch (t) {
            case TORNADO -> "LIFTS YOU, HURLS DEBRIS";
            case SUPERCELL -> "LIGHTNING, HAIL";
            case HURRICANE -> "PUSHES YOU, FLOODS COASTS";
            case FLASH_FLOOD -> "CARRIES YOU";
            case TSUNAMI -> "SWEEPS YOU AWAY";
            case EARTHQUAKE -> "SHAKES YOU, OPENS THE GROUND";
            case VOLCANO -> "BURNS YOU, RAINS BOMBS";
            case WILDFIRE -> "BURNS YOU";
            case BLIZZARD -> "FREEZES YOU";
            case SANDSTORM -> "BLINDS YOU, SLOWS YOU";
            case METEOR_SHOWER -> "IMPACTS, CRATERS";
            case WINDSTORM -> "PUSHES YOU, UPROOTS TREES";
            case LANDSLIDE -> "BURIES YOU";
            case DROUGHT -> "DEHYDRATES YOU";
            case HAILSTORM -> "PELTS YOU";
        };
    }

    /** Words shown while the remote charges to fire this disaster. */
    public static String chargeWords(DisasterType t) {
        return switch (t) {
            case TORNADO -> "SPINNING UP THE MESOCYCLONE";
            case SUPERCELL -> "SEEDING THE UPDRAFT";
            case HURRICANE -> "WARMING THE SEA";
            case FLASH_FLOOD -> "SATURATING THE BASIN";
            case TSUNAMI -> "DISPLACING THE SEABED";
            case EARTHQUAKE -> "LOADING THE FAULT";
            case VOLCANO -> "RAISING MAGMA";
            case WILDFIRE -> "DRYING THE FUEL";
            case BLIZZARD -> "DROPPING THE PRESSURE";
            case SANDSTORM -> "LIFTING THE DUST";
            case METEOR_SHOWER -> "PLOTTING THE ORBIT";
            case WINDSTORM -> "STEEPENING THE GRADIENT";
            case LANDSLIDE -> "LOOSENING THE SLOPE";
            case DROUGHT -> "STALLING THE RAIN";
            case HAILSTORM -> "FREEZING THE UPDRAFT";
        };
    }

    /** Typical spot to stand when it forms, for disasters that should not start on top of you. */
    public static float standOff(DisasterType t, int I) {
        Footprint f = footprint(t, I);
        return switch (t) {
            case TORNADO, VOLCANO, WILDFIRE, LANDSLIDE -> f.area() * 1.15f;
            default -> f.area() * 0.4f;
        };
    }

    public static String duration(int seconds) {
        return seconds >= 60 ? (seconds / 60) + ":" + String.format("%02d", seconds % 60) : "0:" + String.format("%02d", seconds);
    }
}
