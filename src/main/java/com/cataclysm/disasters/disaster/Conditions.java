package com.cataclysm.disasters.disaster;

import net.minecraft.network.FriendlyByteBuf;

/**
 * Local environmental conditions sampled at a position. Risk values (0..1) express how favourable the
 * environment is for each disaster to form; the natural spawner uses exactly these numbers.
 */
public record Conditions(float temperatureC, float humidity, float windSpeed, float windDir, float pressure,
                         float rainfall, float dryness, float instability, int season, int weather, String biome, float[] risk) {

    public static final String[] SEASONS = {"Spring", "Summer", "Autumn", "Winter"};

    public String seasonName() { return SEASONS[Math.floorMod(season, 4)]; }

    /** 0 clear, 1 rain, 2 thunder */
    public String weatherName() { return weather == 2 ? "Thunderstorm" : weather == 1 ? (temperatureC < 0 ? "Snow" : "Rain") : (humidity > 70 ? "Overcast" : "Clear"); }

    public void write(FriendlyByteBuf b) {
        b.writeFloat(temperatureC); b.writeFloat(humidity); b.writeFloat(windSpeed); b.writeFloat(windDir); b.writeFloat(pressure);
        b.writeFloat(rainfall); b.writeFloat(dryness); b.writeFloat(instability); b.writeByte(season); b.writeByte(weather); b.writeUtf(biome, 64);
        b.writeVarInt(risk.length);
        for (float r : risk) b.writeByte(Math.round(Math.max(0, Math.min(1, r)) * 255));
    }

    public static Conditions read(FriendlyByteBuf b) {
        float t = b.readFloat(), h = b.readFloat(), ws = b.readFloat(), wd = b.readFloat(), p = b.readFloat(), rf = b.readFloat(), dr = b.readFloat(), in = b.readFloat();
        int s = b.readByte(), w = b.readByte();
        String biome = b.readUtf(64);
        int n = b.readVarInt();
        float[] r = new float[n];
        for (int i = 0; i < n; i++) r[i] = (b.readByte() & 0xFF) / 255f;
        return new Conditions(t, h, ws, wd, p, rf, dr, in, s, w, biome, r);
    }

    public static Conditions empty() {
        return new Conditions(15, 50, 3, 0, 1013, 0, 0, 0, 0, 0, "unknown", new float[DisasterType.values().length]);
    }
}
