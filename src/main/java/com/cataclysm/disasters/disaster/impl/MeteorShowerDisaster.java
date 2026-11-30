package com.cataclysm.disasters.disaster.impl;

import com.cataclysm.disasters.disaster.*;
import com.cataclysm.disasters.entity.MeteorEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** Meteoroids stream in from a common radiant; most burn up, the rest impact. Level 5 ends with a large impactor. */
public class MeteorShowerDisaster extends Disaster {
    private float radiant;
    private boolean impactor;

    @Override
    protected int computeDuration() { return 20 * (40 + 20 * intensity); }

    @Override
    protected int fadeInTicks() { return 100; }

    @Override
    public float radius() { return 50 + intensity * 20; }

    @Override
    protected void onStart(ServerLevel level, DisasterManager manager) { radiant = random.nextFloat() * Mth.TWO_PI; }

    @Override
    protected void tickActive(ServerLevel level, DisasterManager manager) {
        extra[0] = radiant;
        float rate = (0.05f + 0.07f * intensity) * strength();
        while (rate > 0) {
            if (random.nextFloat() < rate) launch(level, sampleSize(), false);
            rate -= 1;
        }
        if (intensity >= 5 && !impactor && progress() > 0.85f) { impactor = true; launch(level, 7f, true); }
    }

    private float sampleSize() {
        float max = 0.6f + intensity * 0.8f;
        return 0.4f + (float) Math.pow(random.nextFloat(), 2.2) * max;
    }

    private void launch(ServerLevel level, float size, boolean centre) {
        int[] c = centre ? new int[]{Mth.floor(pos.x), Mth.floor(pos.z)} : randomColumnNearPlayers(level, radius(), 50);
        if (c == null) return;
        int ground = DisasterUtil.surfaceY(level, c[0], c[1], false);
        if (ground == Integer.MIN_VALUE) return;
        double vy = -(1.3 + random.nextDouble() * 0.6);
        double vh = 0.35 + random.nextDouble() * 0.45;
        double a = radiant + random.nextGaussian() * 0.15;
        Vec3 v = new Vec3(Math.cos(a) * vh, vy, Math.sin(a) * vh);
        double height = Math.min(level.getMaxBuildHeight() - 4 - ground, 150 + random.nextInt(60));
        double t = height / -vy;
        Vec3 start = new Vec3(c[0] + 0.5 - v.x * t, ground + height, c[1] + 0.5 - v.z * t);
        MeteorEntity m = new MeteorEntity(level, start.x, start.y, start.z, size);
        m.setDeltaMovement(v);
        float burnChance = centre ? 0 : Math.max(0.05f, 0.75f - intensity * 0.14f) * (size < 1.2f ? 1.2f : 0.6f);
        if (random.nextFloat() < burnChance) m.setBurnoutY(ground + 30 + random.nextInt(70));
        level.addFreshEntity(m);
    }

    @Override
    protected void saveExtra(net.minecraft.nbt.CompoundTag tag) { tag.putFloat("radiant", radiant); tag.putBoolean("impactor", impactor); }

    @Override
    protected void loadExtra(net.minecraft.nbt.CompoundTag tag) { radiant = tag.getFloat("radiant"); impactor = tag.getBoolean("impactor"); }
}
