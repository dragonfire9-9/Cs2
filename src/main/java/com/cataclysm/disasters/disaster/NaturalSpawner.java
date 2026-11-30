package com.cataclysm.disasters.disaster;

import com.cataclysm.disasters.config.DisasterConfig;
import com.cataclysm.disasters.network.ModNetwork;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Periodically evaluates the environment around a random player and lets disasters develop where the
 * conditions support them. Probability = risk(conditions) x base rate x configured frequency.
 */
public class NaturalSpawner {
    public static final int CHECK_INTERVAL = 200;
    private final RandomSource random = RandomSource.create();

    static float baseRate(DisasterType t) {
        return switch (t) {
            case SUPERCELL -> 0.022f; case TORNADO -> 0.004f; case HURRICANE -> 0.005f; case FLASH_FLOOD -> 0.012f;
            case TSUNAMI -> 0.002f; case EARTHQUAKE -> 0.006f; case VOLCANO -> 0.002f; case WILDFIRE -> 0.012f;
            case BLIZZARD -> 0.012f; case SANDSTORM -> 0.012f; case METEOR_SHOWER -> 0.006f; case WINDSTORM -> 0.008f;
            case LANDSLIDE -> 0.006f; case DROUGHT -> 0.006f; case HAILSTORM -> 0.01f;
        };
    }

    public void check(ServerLevel level, DisasterManager manager) {
        DisasterConfig.Data cfg = DisasterConfig.get();
        if (cfg.naturalFrequency <= 0) return;
        long now = level.getGameTime();
        if (now - manager.lastNaturalTick() < cfg.globalCooldownTicks) return;
        List<ServerPlayer> players = new ArrayList<>(level.players().stream().filter(p -> !p.isSpectator()).toList());
        if (players.isEmpty()) return;
        ServerPlayer player = players.get(random.nextInt(players.size()));
        Conditions c = manager.environment.sample(level, player.blockPosition(), manager);

        List<DisasterType> order = new ArrayList<>(List.of(DisasterType.values()));
        Collections.shuffle(order, new java.util.Random(random.nextLong()));
        for (DisasterType t : order) {
            if (!DisasterConfig.isEnabled(t.id)) continue;
            if (now - manager.lastTypeTick(t) < cfg.typeCooldownTicks) continue;
            float risk = c.risk()[t.ordinal()];
            if (risk <= 0.01f) continue;
            double p = risk * baseRate(t) * cfg.naturalFrequency;
            if (random.nextDouble() < p) {
                int intensity = rollIntensity(risk, cfg.maxNaturalIntensity);
                Vec3 pos = chooseLocation(level, player, t);
                Disaster d = manager.spawn(level, t, intensity, pos, true);
                if (d != null && cfg.naturalAlerts) ModNetwork.broadcastAlert(level, d);
                return;
            }
        }
    }

    private int rollIntensity(float risk, int max) {
        double r = Math.pow(random.nextDouble(), 1.7 - risk * 0.8);
        return Mth.clamp(1 + (int) (r * 5), 1, max);
    }

    private Vec3 chooseLocation(ServerLevel level, ServerPlayer player, DisasterType t) {
        double[] range = switch (t) {
            case TORNADO, SUPERCELL, HAILSTORM -> new double[]{70, 130};
            case HURRICANE -> new double[]{120, 200};
            case VOLCANO -> new double[]{70, 130};
            case WILDFIRE -> new double[]{30, 70};
            case METEOR_SHOWER, BLIZZARD, SANDSTORM, DROUGHT, WINDSTORM, TSUNAMI -> new double[]{0, 20};
            case LANDSLIDE -> new double[]{10, 40};
            default -> new double[]{10, 50};
        };
        double a = random.nextDouble() * Math.PI * 2;
        double d = range[0] + random.nextDouble() * (range[1] - range[0]);
        int x = Mth.floor(player.getX() + Math.cos(a) * d);
        int z = Mth.floor(player.getZ() + Math.sin(a) * d);
        int y = DisasterUtil.surfaceY(level, x, z, true);
        if (y <= level.getMinBuildHeight()) {
            x = player.blockPosition().getX(); z = player.blockPosition().getZ(); y = player.blockPosition().getY();
        }
        return Vec3.atBottomCenterOf(new BlockPos(x, y, z));
    }
}
