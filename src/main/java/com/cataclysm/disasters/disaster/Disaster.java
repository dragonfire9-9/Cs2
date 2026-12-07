package com.cataclysm.disasters.disaster;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

/**
 * Base class for every disaster simulation. Subclasses implement the server-side physical behaviour; clients
 * receive {@link DisasterSnapshot}s produced by {@link #snapshot()} for visuals.
 */
public abstract class Disaster {
    protected DisasterType type;
    protected int intensity = 1;
    protected int id;
    protected Vec3 pos = Vec3.ZERO;
    protected Vec3 motion = Vec3.ZERO;
    protected int age;
    protected int duration = 20 * 60;
    protected boolean natural;
    protected boolean ending;
    protected boolean finished;
    protected final RandomSource random = RandomSource.create();
    /** Free-form values transmitted to the client (wave front, eruption phase, etc). */
    protected final float[] extra = new float[4];
    /** Fusion state: the partner's id and type, and whether this disaster leads (owns the shared centre). */
    protected int fusedId = -1, fusedType = -1, parentId = -1;
    protected boolean fusedLeader;

    public final void init(DisasterType type, int intensity, int id, Vec3 pos, boolean natural) {
        this.type = type;
        this.intensity = Mth.clamp(intensity, 1, 5);
        this.id = id;
        this.pos = pos;
        this.natural = natural;
        this.duration = computeDuration();
    }

    /** Called once on the first server tick, with the world available. */
    protected void onStart(ServerLevel level, DisasterManager manager) {}

    protected abstract int computeDuration();

    /** Main area-of-effect radius in blocks. */
    public abstract float radius();

    protected abstract void tickActive(ServerLevel level, DisasterManager manager);

    /** Clean-up phase after the active duration (draining floods, cooling lava). Return true when complete. */
    protected boolean tickEnding(ServerLevel level, DisasterManager manager) { return true; }

    /** Desired weather while active: 0 none, 1 clear, 2 rain, 3 thunder. */
    public int desiredWeather() { return 0; }

    protected int fadeInTicks() { return 100; }
    protected int fadeOutTicks() { return 160; }

    public float strength() {
        if (ending) return 0f;
        float in = Mth.clamp(age / (float) Math.max(1, fadeInTicks()), 0f, 1f);
        float out = Mth.clamp((duration - age) / (float) Math.max(1, fadeOutTicks()), 0f, 1f);
        return Math.min(in, out);
    }

    public final void tick(ServerLevel level, DisasterManager manager) {
        if (finished) return;
        if (age == 0) onStart(level, manager);
        if (!ending) {
            if (level.isLoaded(BlockPos.containing(pos))) tickActive(level, manager);
            age++;
            if (age >= duration) ending = true;
        } else if (tickEnding(level, manager)) {
            finished = true;
        }
    }

    /** Ends the disaster early (it still performs its clean-up phase). */
    public void stop() { if (!ending) { ending = true; age = Math.max(age, duration); } }

    public boolean isFinished() { return finished; }
    public boolean isEnding() { return ending; }
    public DisasterType type() { return type; }
    public int intensity() { return intensity; }
    public int id() { return id; }
    public Vec3 pos() { return pos; }
    public boolean isNatural() { return natural; }
    public boolean isFused() { return fusedId >= 0; }
    public int fusedId() { return fusedId; }
    public int fusedTypeId() { return fusedType; }
    public boolean isFusedLeader() { return fusedLeader; }
    public float progress() { return Mth.clamp(age / (float) duration, 0f, 1f); }
    public int remainingTicks() { return Math.max(0, duration - age); }

    public DisasterSnapshot snapshot() {
        Vec3 dir = motion.lengthSqr() > 1e-6 ? motion.normalize() : Vec3.ZERO;
        return new DisasterSnapshot(id, type.ordinal(), intensity, (float) pos.x, (float) pos.y, (float) pos.z, radius(), strength(),
                progress(), (float) dir.x, (float) dir.z, extra[0], extra[1], extra[2], extra[3], natural, fusedType, fusedLeader);
    }

    public final CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putInt("type", type.ordinal());
        t.putInt("intensity", intensity);
        t.putInt("id", id);
        t.putDouble("x", pos.x); t.putDouble("y", pos.y); t.putDouble("z", pos.z);
        t.putDouble("mx", motion.x); t.putDouble("my", motion.y); t.putDouble("mz", motion.z);
        t.putInt("age", age);
        t.putInt("duration", duration);
        t.putBoolean("natural", natural);
        t.putBoolean("ending", ending);
        for (int i = 0; i < extra.length; i++) t.putFloat("e" + i, extra[i]);
        t.putInt("fusedId", fusedId); t.putInt("fusedType", fusedType); t.putBoolean("fusedLeader", fusedLeader); t.putInt("parent", parentId);
        CompoundTag data = new CompoundTag();
        saveExtra(data);
        t.put("data", data);
        return t;
    }

    public static Disaster load(CompoundTag t) {
        DisasterType type = DisasterType.byId(t.getInt("type"));
        Disaster d = type.create();
        d.init(type, t.getInt("intensity"), t.getInt("id"), new Vec3(t.getDouble("x"), t.getDouble("y"), t.getDouble("z")), t.getBoolean("natural"));
        d.motion = new Vec3(t.getDouble("mx"), t.getDouble("my"), t.getDouble("mz"));
        d.age = Math.max(1, t.getInt("age"));
        d.duration = t.getInt("duration");
        d.ending = t.getBoolean("ending");
        for (int i = 0; i < d.extra.length; i++) d.extra[i] = t.getFloat("e" + i);
        d.fusedId = t.contains("fusedId") ? t.getInt("fusedId") : -1;
        d.fusedType = t.contains("fusedType") ? t.getInt("fusedType") : -1;
        d.fusedLeader = t.getBoolean("fusedLeader");
        d.parentId = t.contains("parent") ? t.getInt("parent") : -1;
        d.loadExtra(t.getCompound("data"));
        return d;
    }

    // ------------------------------------------------------------------ shared helpers

    /** A random horizontal point in the disk of the given radius around the centre. */
    protected int[] randomInDisk(double r) {
        double a = random.nextDouble() * Math.PI * 2, d = Math.sqrt(random.nextDouble()) * r;
        return new int[]{Mth.floor(pos.x + Math.cos(a) * d), Mth.floor(pos.z + Math.sin(a) * d)};
    }

    /**
     * A random column inside the disaster area, biased towards players so that work is spent where it is
     * observed and where chunks are guaranteed to be loaded. Returns null if nothing suitable.
     */
    protected int[] randomColumnNearPlayers(ServerLevel level, double radius, double nearRange) {
        var players = level.players();
        if (!players.isEmpty() && random.nextFloat() < 0.75f) {
            var p = players.get(random.nextInt(players.size()));
            if (DisasterUtil.horizontalDist(pos, p.getX(), p.getZ()) < radius + nearRange) {
                for (int tries = 0; tries < 4; tries++) {
                    double a = random.nextDouble() * Math.PI * 2, d = Math.sqrt(random.nextDouble()) * nearRange;
                    int x = Mth.floor(p.getX() + Math.cos(a) * d), z = Mth.floor(p.getZ() + Math.sin(a) * d);
                    if (DisasterUtil.horizontalDist(pos, x, z) <= radius && DisasterUtil.loaded(level, x, z)) return new int[]{x, z};
                }
            }
        }
        int[] c = randomInDisk(radius);
        return DisasterUtil.loaded(level, c[0], c[1]) ? c : null;
    }

    protected net.minecraft.world.phys.AABB area(double r, double down, double up) {
        return new net.minecraft.world.phys.AABB(pos.x - r, pos.y - down, pos.z - r, pos.x + r, pos.y + up, pos.z + r);
    }

    protected void strikeLightning(ServerLevel level, int x, int z) {
        int y = DisasterUtil.surfaceY(level, x, z, false);
        if (y == Integer.MIN_VALUE) return;
        var bolt = net.minecraft.world.entity.EntityType.LIGHTNING_BOLT.create(level);
        if (bolt == null) return;
        bolt.moveTo(x + 0.5, y, z + 0.5);
        bolt.setVisualOnly(!com.cataclysm.disasters.config.DisasterConfig.get().blockDestruction);
        level.addFreshEntity(bolt);
    }

    protected net.minecraft.server.level.ServerPlayer nearestPlayer(ServerLevel level, double range) {
        net.minecraft.server.level.ServerPlayer best = null;
        double bd = range;
        for (var p : level.players()) {
            if (p.isSpectator()) continue;
            double d = DisasterUtil.horizontalDist(pos, p.getX(), p.getZ());
            if (d < bd) { bd = d; best = p; }
        }
        return best;
    }

    protected void saveExtra(CompoundTag tag) {}
    protected void loadExtra(CompoundTag tag) {}
}
