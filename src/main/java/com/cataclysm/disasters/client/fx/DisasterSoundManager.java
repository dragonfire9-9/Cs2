package com.cataclysm.disasters.client.fx;

import com.cataclysm.disasters.client.state.ClientDisasterState;
import com.cataclysm.disasters.config.DisasterConfig;
import com.cataclysm.disasters.registry.ModSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;

/** Looping, distance-mixed soundscapes for every active disaster plus a global storm-wind bed. */
public final class DisasterSoundManager {
    private static final Map<Integer, Loop> LOOPS = new HashMap<>();
    private static Loop windBed, rainBed;

    private DisasterSoundManager() {}

    static final class Loop extends AbstractTickableSoundInstance {
        float target;
        Loop(SoundEvent e) {
            super(e, SoundSource.WEATHER, RandomSource.create());
            looping = true; delay = 0; volume = 0.001f; attenuation = SoundInstance.Attenuation.NONE; relative = false;
        }
        void setPos(Vec3 p) { x = p.x; y = p.y; z = p.z; }
        void setPitch(float p) { pitch = p; }
        void kill() { stop(); }
        @Override public void tick() {
            volume += (target - volume) * 0.08f;
            if (target <= 0 && volume < 0.01f) stop();
        }
        @Override public boolean canStartSilent() { return true; }
    }

    private static SoundEvent eventFor(ClientDisasterState.Tracked t) {
        return switch (t.type()) {
            case TORNADO -> ModSounds.TORNADO_ROAR;
            case HURRICANE, WINDSTORM -> ModSounds.WIND_HOWL;
            case SUPERCELL, HAILSTORM -> ModSounds.HEAVY_RAIN;
            case FLASH_FLOOD -> ModSounds.FLOOD;
            case TSUNAMI -> ModSounds.TSUNAMI_ROAR;
            case EARTHQUAKE, LANDSLIDE -> ModSounds.EARTHQUAKE_RUMBLE;
            case VOLCANO -> ModSounds.VOLCANO_RUMBLE;
            case WILDFIRE -> ModSounds.FIRE_ROAR;
            case BLIZZARD -> ModSounds.BLIZZARD;
            case SANDSTORM -> ModSounds.SANDSTORM;
            case DROUGHT -> ModSounds.DROUGHT;
            case METEOR_SHOWER -> null;
        };
    }

    public static void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || !DisasterConfig.get().disasterSounds) { stopAll(); return; }
        Vec3 p = mc.player.position();
        var sm = mc.getSoundManager();
        for (var t : ClientDisasterState.DISASTERS.values()) {
            SoundEvent ev = eventFor(t);
            if (ev == null) continue;
            Loop l = LOOPS.get(t.cur.id());
            if (l == null || l.isStopped()) {
                l = new Loop(ev);
                LOOPS.put(t.cur.id(), l);
                sm.play(l);
            }
            double d = t.horizontalDistance(p);
            float r = t.radius();
            float range = switch (t.type()) { case TORNADO -> t.e(0, 1) * 12 + 120; case TSUNAMI -> 220; case VOLCANO -> r * 2 + 150; default -> r + 60; };
            float vol;
            if (t.type() == com.cataclysm.disasters.disaster.DisasterType.TSUNAMI) {
                double fx = t.cur.x() + t.cur.dirX() * t.e(0, 1), fz = t.cur.z() + t.cur.dirZ() * t.e(0, 1);
                d = Math.sqrt((fx - p.x) * (fx - p.x) + (fz - p.z) * (fz - p.z));
                l.setPos(new Vec3(fx, t.e(3, 1), fz));
            } else if (t.type() == com.cataclysm.disasters.disaster.DisasterType.TORNADO || t.type() == com.cataclysm.disasters.disaster.DisasterType.VOLCANO) {
                l.setPos(new Vec3(t.cur.x(), p.y, t.cur.z()));
            } else l.setPos(p.add(0, 2, 0));
            vol = (float) Mth.clamp(1 - Math.max(0, d - (t.type().ordinal() <= 1 ? 0 : r * 0.6)) / range, 0, 1);
            float intensityGain = 0.45f + t.intensity() * 0.13f;
            if (t.type() == com.cataclysm.disasters.disaster.DisasterType.EARTHQUAKE) intensityGain *= t.e(1, 1) * 1.4f;
            if (t.type() == com.cataclysm.disasters.disaster.DisasterType.VOLCANO) intensityGain *= 0.4f + t.e(3, 1);
            l.target = Math.min(1.6f, vol * vol * intensityGain * t.smoothStrength * 1.4f);
            l.setPitch(t.type() == com.cataclysm.disasters.disaster.DisasterType.TORNADO ? 0.8f + t.intensity() * 0.03f : 1f);
        }
        LOOPS.entrySet().removeIf(e -> {
            if (!ClientDisasterState.DISASTERS.containsKey(e.getKey())) { e.getValue().target = 0; return e.getValue().isStopped(); }
            return e.getValue().isStopped();
        });
        // wind bed driven by the local wind speed
        float wind = ClientDisasterState.conditions.windSpeed();
        float wTarget = Mth.clamp((wind - 8) / 30f, 0, 0.9f);
        if (windBed == null || windBed.isStopped()) { if (wTarget > 0.02f) { windBed = new Loop(ModSounds.WIND_HOWL); sm.play(windBed); } }
        if (windBed != null) { windBed.target = wTarget; windBed.setPos(p.add(0, 3, 0)); }
    }

    public static void stopAll() {
        LOOPS.values().forEach(Loop::kill);
        LOOPS.clear();
        if (windBed != null) windBed.kill();
        windBed = null;
        rainBed = null;
    }
}
