package com.cataclysm.disasters.registry;

import com.cataclysm.disasters.NaturalDisasters;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.sounds.SoundEvent;

public final class ModSounds {
    public static final SoundEvent REMOTE_CLICK = reg("remote.click");
    public static final SoundEvent REMOTE_RELEASE = reg("remote.release");
    public static final SoundEvent REMOTE_BEEP = reg("remote.beep");
    public static final SoundEvent REMOTE_HOVER = reg("remote.hover");
    public static final SoundEvent REMOTE_ACTIVATE = reg("remote.activate");
    public static final SoundEvent REMOTE_COUNTDOWN = reg("remote.countdown");
    public static final SoundEvent REMOTE_POCKET = reg("remote.pocket");
    public static final SoundEvent REMOTE_DENIED = reg("remote.denied");
    public static final SoundEvent ALERT_SIREN = reg("alert.siren");
    public static final SoundEvent TORNADO_ROAR = reg("disaster.tornado");
    public static final SoundEvent WIND_HOWL = reg("disaster.wind");
    public static final SoundEvent HEAVY_RAIN = reg("disaster.rain");
    public static final SoundEvent EARTHQUAKE_RUMBLE = reg("disaster.earthquake");
    public static final SoundEvent VOLCANO_RUMBLE = reg("disaster.volcano_rumble");
    public static final SoundEvent VOLCANO_ERUPT = reg("disaster.volcano_erupt");
    public static final SoundEvent FIRE_ROAR = reg("disaster.fire");
    public static final SoundEvent BLIZZARD = reg("disaster.blizzard");
    public static final SoundEvent SANDSTORM = reg("disaster.sandstorm");
    public static final SoundEvent METEOR_WHOOSH = reg("disaster.meteor_whoosh");
    public static final SoundEvent METEOR_IMPACT = reg("disaster.meteor_impact");
    public static final SoundEvent HAIL = reg("disaster.hail");
    public static final SoundEvent TSUNAMI_ROAR = reg("disaster.tsunami");
    public static final SoundEvent FLOOD = reg("disaster.flood");
    public static final SoundEvent LANDSLIDE = reg("disaster.landslide");
    public static final SoundEvent DROUGHT = reg("disaster.drought");
    public static final SoundEvent THUNDER_DISTANT = reg("disaster.thunder");
    public static final SoundEvent STRUCTURE_CREAK = reg("disaster.creak");
    public static final SoundEvent COUNTDOWN_TICK = reg("ui.countdown_tick");
    public static final SoundEvent COUNTDOWN_RISER = reg("ui.countdown_riser");
    public static final SoundEvent COUNTDOWN_GO = reg("ui.countdown_go");
    public static final SoundEvent ARRIVAL = reg("event.arrival");
    public static final SoundEvent MERGE = reg("event.merge");
    public static final SoundEvent ACC_TORNADO = reg("accent.tornado");
    public static final SoundEvent ACC_THUNDER = reg("accent.thunder");
    public static final SoundEvent ACC_GUST = reg("accent.gust");
    public static final SoundEvent ACC_WAVE = reg("accent.wave");
    public static final SoundEvent ACC_QUAKE = reg("accent.quake");
    public static final SoundEvent ACC_ROCKS = reg("accent.rocks");
    public static final SoundEvent ACC_VOLCANO = reg("accent.volcano");
    public static final SoundEvent ACC_FIRE = reg("accent.fire");
    public static final SoundEvent ACC_METEOR = reg("accent.meteor");
    public static final SoundEvent ACC_BLIZZARD = reg("accent.blizzard");
    public static final SoundEvent ACC_FLOOD = reg("accent.flood");
    public static final SoundEvent ACC_DROUGHT = reg("accent.drought");
    public static final SoundEvent ACC_HAIL = reg("accent.hail");
    public static final SoundEvent ACC_SAND = reg("accent.sand");

    private static SoundEvent reg(String name) {
        var id = NaturalDisasters.id(name);
        return Registry.register(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createVariableRangeEvent(id));
    }

    public static void init() {}
}
