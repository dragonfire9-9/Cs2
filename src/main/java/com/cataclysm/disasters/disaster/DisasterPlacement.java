package com.cataclysm.disasters.disaster;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** Chooses where a remote-triggered disaster forms relative to the operator. */
public final class DisasterPlacement {
    private DisasterPlacement() {}

    /** Places a disaster on the designated point: on the surface there (water surface for sea-borne disasters). */
    public static Vec3 at(ServerLevel level, Vec3 aim, DisasterType type) {
        int x = Mth.floor(aim.x), z = Mth.floor(aim.z);
        int y = DisasterUtil.surfaceY(level, x, z, true);
        if (y == Integer.MIN_VALUE) y = Mth.floor(aim.y);
        return new Vec3(x + 0.5, y, z + 0.5);
    }

    public static Vec3 forPlayer(ServerLevel level, ServerPlayer player, DisasterType type) {
        double ahead = switch (type) {
            case TORNADO -> 55; case SUPERCELL -> 70; case HURRICANE -> 110; case VOLCANO -> 48; case WILDFIRE -> 22;
            case LANDSLIDE -> 18; case EARTHQUAKE -> 8; case HAILSTORM -> 10;
            default -> 0;
        };
        float yaw = player.getYRot() * Mth.DEG_TO_RAD;
        double x = player.getX() - Mth.sin(yaw) * ahead;
        double z = player.getZ() + Mth.cos(yaw) * ahead;
        int y = DisasterUtil.surfaceY(level, Mth.floor(x), Mth.floor(z), true);
        if (y == Integer.MIN_VALUE) { x = player.getX(); z = player.getZ(); y = player.blockPosition().getY(); }
        return Vec3.atBottomCenterOf(new BlockPos(Mth.floor(x), y, Mth.floor(z)));
    }
}
