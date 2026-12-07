package com.cataclysm.disasters.disaster;

import com.cataclysm.disasters.NaturalDisasters;
import com.cataclysm.disasters.config.DisasterConfig;
import com.cataclysm.disasters.entity.DebrisEntity;
import com.cataclysm.disasters.network.ModNetwork;
import com.cataclysm.disasters.registry.ModEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;

import java.util.*;

/**
 * Per-dimension disaster state, persisted with the world. Owns active disasters, the environment model,
 * remote activation countdowns, natural formation and the per-tick block modification budget.
 */
public class DisasterManager extends SavedData {
    private static final String NAME = NaturalDisasters.MOD_ID;
    public static final double SYNC_RANGE = 640;

    private final List<Disaster> active = new ArrayList<>();
    private final List<PendingActivation> pending = new ArrayList<>();
    public final EnvironmentTracker environment = new EnvironmentTracker();
    private int nextId = 1;
    private long lastNaturalTick = -100000;
    private final Map<Integer, Long> lastTypeTick = new HashMap<>();
    private int blockBudget;
    private int debrisCount;
    private final NaturalSpawner spawner = new NaturalSpawner();
    /** The disaster currently ticking: anything it spawns is its child and never fuses with it. */
    private Disaster ticking;

    public record PendingActivation(UUID player, DisasterType type, int intensity, Vec3 pos, int[] ticksLeft) {}

    public static DisasterManager get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(new SavedData.Factory<>(DisasterManager::new, DisasterManager::load, null), NAME);
    }

    // ------------------------------------------------------------------ ticking

    public void tick(ServerLevel level) {
        blockBudget = DisasterConfig.get().maxBlockChangesPerTick;
        long time = level.getGameTime();
        environment.tick(level, globalStormBoost());

        if (time % 20 == 0) debrisCount = countDebris(level);

        // remote countdowns
        for (Iterator<PendingActivation> it = pending.iterator(); it.hasNext(); ) {
            PendingActivation p = it.next();
            int t = --p.ticksLeft()[0];
            ServerPlayer sp = level.getServer().getPlayerList().getPlayer(p.player());
            if (t % 20 == 0 && sp != null) ModNetwork.sendCountdown(sp, p.type(), p.intensity(), t / 20);
            if (t <= 0) {
                it.remove();
                Disaster d = spawn(level, p.type(), p.intensity(), p.pos(), false);
                if (d != null && sp != null) ModNetwork.sendAlert(level, d, sp);
            }
        }

        if (DisasterConfig.get().naturalDisasters && time % NaturalSpawner.CHECK_INTERVAL == 0) spawner.check(level, this);

        // copy: disasters may spawn others (supercell -> tornado) while ticking
        for (Disaster d : new ArrayList<>(active)) {
            try {
                ticking = d;
                d.tick(level, this);
            } catch (Exception e) {
                NaturalDisasters.LOG.error("Disaster {} crashed and was removed", d.type(), e);
                d.finished = true;
            }
        }
        ticking = null;
        if (DisasterConfig.get().disasterMerging) mergeCollisions(level);
        followFusions();
        boolean removed = active.removeIf(Disaster::isFinished);
        if (DisasterConfig.get().disastersControlWeather && time % 40 == 0) applyWeather(level);
        if (time % 4 == 0) ModNetwork.syncDisasters(level, this);
        if (time % 20 == 0) ModNetwork.syncEnvironment(level, this);
        if (removed || time % 200 == 0) setDirty();
    }

    private void applyWeather(ServerLevel level) {
        int want = 0;
        for (Disaster d : active) if (!d.isEnding()) want = Math.max(want, d.desiredWeather());
        if (want == 0) return;
        if (want == 1 && level.isRaining()) level.setWeatherParameters(6000, 0, false, false);
        else if (want == 2 && !level.isRaining()) level.setWeatherParameters(0, 6000, true, false);
        else if (want == 3 && !level.isThundering()) level.setWeatherParameters(0, 6000, true, true);
    }

    private float globalStormBoost() {
        float b = 0;
        for (Disaster d : active) {
            switch (d.type()) {
                case HURRICANE -> b += 6 * d.intensity() * d.strength();
                case WINDSTORM -> b += 4 * d.intensity() * d.strength();
                case SUPERCELL, BLIZZARD, SANDSTORM -> b += 1.5f * d.intensity() * d.strength();
                default -> {}
            }
        }
        return Math.min(b, 40);
    }

    /** Extra wind (m/s) at a position from nearby wind-producing disasters. */
    public float localWindBoost(BlockPos pos) {
        float b = 0;
        for (Disaster d : active) {
            double dist = DisasterUtil.horizontalDist(d.pos(), pos.getX() + 0.5, pos.getZ() + 0.5);
            float r = d.radius();
            float k = switch (d.type()) {
                case TORNADO -> 18; case HURRICANE -> 12; case WINDSTORM -> 10; case SUPERCELL -> 4; case BLIZZARD, SANDSTORM -> 6;
                default -> 0;
            };
            if (k > 0 && dist < r * 3) b += (float) (k * d.intensity() * d.strength() * (1 - dist / (r * 3)));
        }
        return b;
    }

    private int countDebris(ServerLevel level) {
        int[] c = {0};
        level.getEntities(ModEntities.DEBRIS, e -> true).forEach(e -> c[0]++);
        return c[0];
    }

    // ------------------------------------------------------------------ fusion

    private Disaster byId(int id) {
        for (Disaster d : active) if (d.id() == id) return d;
        return null;
    }

    private static boolean related(Disaster a, Disaster b) {
        return a.parentId == b.id() || b.parentId == a.id() || (a.parentId >= 0 && a.parentId == b.parentId);
    }

    /** Fuse any two independent disasters whose areas overlap into one catastrophe. */
    private void mergeCollisions(ServerLevel level) {
        for (int i = 0; i < active.size(); i++) {
            Disaster a = active.get(i);
            if (a.isFused() || a.isEnding() || a.age < 40) continue;
            for (int j = i + 1; j < active.size(); j++) {
                Disaster b = active.get(j);
                if (b.isFused() || b.isEnding() || b.age < 40 || a.type() == b.type() || related(a, b)) continue;
                double reach = Math.min(a.radius(), b.radius()) * 0.6 + Math.max(a.radius(), b.radius()) * 0.25 + 6;
                double dist = DisasterUtil.horizontalDist(a.pos(), b.pos().x, b.pos().z);
                if (dist > reach) {
                    // near-misses converge: moving systems are drawn into each other's inflow
                    if (dist < reach * 3) { converge(a, b, dist); converge(b, a, dist); }
                    continue;
                }
                fuse(level, a, b);
                break;
            }
        }
    }

    private static void converge(Disaster mover, Disaster target, double dist) {
        if (Catastrophes.anchored(mover.type()) || dist < 1e-3) return;
        double k = 0.18 / dist;
        mover.pos = new Vec3(mover.pos.x + (target.pos.x - mover.pos.x) * k, mover.pos.y, mover.pos.z + (target.pos.z - mover.pos.z) * k);
    }

    private void fuse(ServerLevel level, Disaster a, Disaster b) {
        boolean aAnchor = Catastrophes.anchored(a.type()), bAnchor = Catastrophes.anchored(b.type());
        Disaster leader = aAnchor != bAnchor ? (aAnchor ? a : b) : (a.radius() >= b.radius() ? a : b);
        Disaster follower = leader == a ? b : a;
        int power = Math.min(5, Math.max(a.intensity(), b.intensity()) + 1);
        int remaining = Math.max(a.remainingTicks(), b.remainingTicks()) + 20 * 45;
        for (Disaster d : new Disaster[]{a, b}) {
            d.intensity = power;
            d.duration = d.age + remaining;
            d.natural = a.natural && b.natural;
        }
        leader.fusedId = follower.id(); leader.fusedType = follower.type().ordinal(); leader.fusedLeader = true;
        follower.fusedId = leader.id(); follower.fusedType = leader.type().ordinal(); follower.fusedLeader = false;
        follower.pos = new Vec3(leader.pos.x, follower.pos.y, leader.pos.z);
        ModNetwork.sendMerge(level, leader, follower);
        setDirty();
        NaturalDisasters.LOG.info("{} and {} fused into a {} (intensity {}) at {}", leader.type().displayName, follower.type().displayName,
                Catastrophes.name(leader.type(), follower.type()), power, BlockPos.containing(leader.pos()).toShortString());
    }

    /** Followers ride the leader's centre; the pair lives and dies together. */
    private void followFusions() {
        for (Disaster d : active) {
            if (!d.isFused() || d.fusedLeader) continue;
            Disaster leader = byId(d.fusedId);
            if (leader == null || leader.isFinished()) { if (!d.isEnding()) d.stop(); continue; }
            d.pos = new Vec3(leader.pos.x, d.pos.y, leader.pos.z);   // shared centre, own ground height
            d.motion = leader.motion;
            if (leader.isEnding() && !d.isEnding()) d.stop();
            else if (d.isEnding() && !leader.isEnding()) leader.stop();
        }
    }

    // ------------------------------------------------------------------ disasters

    public Disaster spawn(ServerLevel level, DisasterType type, int intensity, Vec3 pos, boolean natural) {
        if (natural && active.size() >= DisasterConfig.get().maxActiveDisasters) return null;
        Disaster d = type.create();
        d.init(type, intensity, nextId++, pos, natural);
        if (ticking != null) d.parentId = ticking.id();
        active.add(d);
        lastTypeTick.put(type.ordinal(), level.getGameTime());
        if (natural) lastNaturalTick = level.getGameTime();
        setDirty();
        NaturalDisasters.LOG.info("{} {} (intensity {}) began at {}", natural ? "Natural" : "Triggered", type.displayName, intensity, BlockPos.containing(pos).toShortString());
        return d;
    }

    public void schedule(ServerPlayer player, DisasterType type, int intensity, Vec3 pos) {
        pending.removeIf(p -> p.player().equals(player.getUUID()));
        int ticks = Math.max(1, DisasterConfig.get().remoteCountdownSeconds) * 20;
        pending.add(new PendingActivation(player.getUUID(), type, intensity, pos, new int[]{ticks + 1}));
    }

    public boolean cancelPending(UUID player) { return pending.removeIf(p -> p.player().equals(player)); }

    public int stopAll() {
        int n = 0;
        for (Disaster d : active) if (!d.isEnding()) { d.stop(); n++; }
        pending.clear();
        return n;
    }

    public int stopNear(Vec3 pos, double range) {
        int n = 0;
        for (Disaster d : active) if (!d.isEnding() && d.pos().distanceTo(pos) < range + d.radius()) { d.stop(); n++; }
        return n;
    }

    public List<Disaster> active() { return Collections.unmodifiableList(active); }

    public boolean hasActive(DisasterType type) {
        for (Disaster d : active) if (d.type() == type && !d.isEnding()) return true;
        return false;
    }

    public long lastNaturalTick() { return lastNaturalTick; }
    public long lastTypeTick(DisasterType t) { return lastTypeTick.getOrDefault(t.ordinal(), -1000000L); }

    // ------------------------------------------------------------------ block budget

    public boolean hasBudget() { return blockBudget > 0 && DisasterConfig.get().blockDestruction; }
    public int budget() { return DisasterConfig.get().blockDestruction ? blockBudget : 0; }

    /** Budgeted block change. Returns false when the budget is exhausted or the block is protected. */
    public boolean setBlock(ServerLevel level, BlockPos pos, BlockState state, int flags) {
        if (!hasBudget()) return false;
        BlockState old = level.getBlockState(pos);
        if (old == state) return true;
        if (DisasterUtil.isProtected(level, pos, old)) return false;
        blockBudget--;
        return level.setBlock(pos, state, flags);
    }

    public boolean setBlock(ServerLevel level, BlockPos pos, BlockState state) {
        return setBlock(level, pos, state, Block.UPDATE_ALL);
    }

    public boolean destroy(ServerLevel level, BlockPos pos, boolean effects) {
        if (!hasBudget()) return false;
        BlockState old = level.getBlockState(pos);
        if (old.isAir() || DisasterUtil.isProtected(level, pos, old)) return false;
        blockBudget--;
        if (effects && level.random.nextInt(4) == 0) level.levelEvent(2001, pos, Block.getId(old));
        if (DisasterConfig.get().dropItemsFromDestroyedBlocks) return level.destroyBlock(pos, true);
        BlockState replacement = old.getFluidState().isEmpty() ? Blocks.AIR.defaultBlockState() : old.getFluidState().createLegacyBlock();
        return level.setBlock(pos, replacement, Block.UPDATE_ALL);
    }

    /** Converts a block into a flying debris entity (falls back to plain destruction when the debris cap is reached). */
    public DebrisEntity launchDebris(ServerLevel level, BlockPos pos, Vec3 velocity) {
        BlockState old = level.getBlockState(pos);
        if (old.isAir() || !hasBudget() || DisasterUtil.isProtected(level, pos, old)) return null;
        if (debrisCount >= DisasterConfig.get().maxDebrisEntities) {
            destroy(level, pos, true);
            return null;
        }
        BlockState debrisState = old.getFluidState().isEmpty() ? old : null;
        if (!destroy(level, pos, false) || debrisState == null) return null;
        DebrisEntity e = new DebrisEntity(level, pos.getX() + 0.5, pos.getY() + 0.1, pos.getZ() + 0.5, debrisState);
        e.setDeltaMovement(velocity);
        level.addFreshEntity(e);
        debrisCount++;
        return e;
    }

    /** Consumes one unit of block budget for custom operations (falling blocks etc). */
    public boolean consume() {
        if (!hasBudget()) return false;
        blockBudget--;
        return true;
    }

    public boolean canSpawnDebris() { return debrisCount < DisasterConfig.get().maxDebrisEntities; }
    public void countDebrisSpawn() { debrisCount++; }

    // ------------------------------------------------------------------ persistence

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider provider) {
        ListTag list = new ListTag();
        for (Disaster d : active) list.add(d.save());
        tag.put("disasters", list);
        tag.putInt("nextId", nextId);
        tag.putLong("lastNatural", lastNaturalTick);
        CompoundTag types = new CompoundTag();
        lastTypeTick.forEach((k, v) -> types.putLong(Integer.toString(k), v));
        tag.put("typeTicks", types);
        tag.put("environment", environment.save());
        return tag;
    }

    public static DisasterManager load(CompoundTag tag, HolderLookup.Provider provider) {
        DisasterManager m = new DisasterManager();
        ListTag list = tag.getList("disasters", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            try {
                m.active.add(Disaster.load(list.getCompound(i)));
            } catch (Exception e) {
                NaturalDisasters.LOG.warn("Skipping corrupt disaster entry", e);
            }
        }
        m.nextId = Math.max(1, tag.getInt("nextId"));
        m.lastNaturalTick = tag.getLong("lastNatural");
        CompoundTag types = tag.getCompound("typeTicks");
        for (String k : types.getAllKeys()) m.lastTypeTick.put(Integer.parseInt(k), types.getLong(k));
        m.environment.load(tag.getCompound("environment"));
        return m;
    }
}
