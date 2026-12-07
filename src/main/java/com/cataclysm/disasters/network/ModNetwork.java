package com.cataclysm.disasters.network;

import com.cataclysm.disasters.config.DisasterConfig;
import com.cataclysm.disasters.disaster.*;
import com.cataclysm.disasters.item.RemoteState;
import com.cataclysm.disasters.registry.ModComponents;
import com.cataclysm.disasters.registry.ModItems;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

public final class ModNetwork {
    private ModNetwork() {}

    public static void initCommon() {
        PayloadTypeRegistry.playS2C().register(Payloads.SyncDisasters.TYPE, Payloads.SyncDisasters.CODEC);
        PayloadTypeRegistry.playS2C().register(Payloads.Environment.TYPE, Payloads.Environment.CODEC);
        PayloadTypeRegistry.playS2C().register(Payloads.Countdown.TYPE, Payloads.Countdown.CODEC);
        PayloadTypeRegistry.playS2C().register(Payloads.Alert.TYPE, Payloads.Alert.CODEC);
        PayloadTypeRegistry.playS2C().register(Payloads.Merge.TYPE, Payloads.Merge.CODEC);
        PayloadTypeRegistry.playS2C().register(Payloads.RemoteResult.TYPE, Payloads.RemoteResult.CODEC);
        PayloadTypeRegistry.playC2S().register(Payloads.Activate.TYPE, Payloads.Activate.CODEC);
        PayloadTypeRegistry.playC2S().register(Payloads.Select.TYPE, Payloads.Select.CODEC);
        PayloadTypeRegistry.playC2S().register(Payloads.Cancel.TYPE, Payloads.Cancel.CODEC);
        PayloadTypeRegistry.playC2S().register(Payloads.ToggleTerrain.TYPE, Payloads.ToggleTerrain.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Payloads.ToggleTerrain.TYPE, (p, ctx) -> ctx.server().execute(() -> {
            ServerPlayer player = ctx.player();
            if (!mayControl(player)) { reply(player, false, "Operator clearance required"); return; }
            DisasterConfig.get().blockDestruction = p.on();
            DisasterConfig.save();
            reply(player, true, "Terrain damage " + (p.on() ? "ON" : "OFF"));
            syncEnvironment(player.serverLevel(), DisasterManager.get(player.serverLevel()));
        }));

        ServerPlayNetworking.registerGlobalReceiver(Payloads.Select.TYPE, (p, ctx) -> ctx.server().execute(() -> {
            ItemStack stack = remoteInHand(ctx.player());
            if (stack != null) stack.set(ModComponents.REMOTE_STATE, new RemoteState(Mth.clamp(p.disaster(), 0, DisasterType.values().length - 1), Mth.clamp(p.intensity(), 1, 5)));
        }));
        ServerPlayNetworking.registerGlobalReceiver(Payloads.Activate.TYPE, (p, ctx) -> ctx.server().execute(() -> handleActivate(ctx.player(), p)));
        ServerPlayNetworking.registerGlobalReceiver(Payloads.Cancel.TYPE, (p, ctx) -> ctx.server().execute(() -> {
            ServerPlayer player = ctx.player();
            if (remoteInHand(player) == null) return;
            DisasterManager m = DisasterManager.get(player.serverLevel());
            switch (p.mode()) {
                case 0 -> { if (m.cancelPending(player.getUUID())) reply(player, true, "Countdown aborted"); }
                case 1 -> { if (!mayControl(player)) { reply(player, false, "Insufficient clearance"); return; } reply(player, true, "Stood down " + m.stopNear(player.position(), 96) + " disaster(s)"); }
                case 2 -> { if (!mayControl(player)) { reply(player, false, "Insufficient clearance"); return; } reply(player, true, "Stood down " + m.stopAll() + " disaster(s)"); }
                default -> {}
            }
        }));
    }

    private static ItemStack remoteInHand(ServerPlayer player) {
        for (InteractionHand h : InteractionHand.values()) {
            ItemStack s = player.getItemInHand(h);
            if (s.is(ModItems.DISASTER_REMOTE)) return s;
        }
        return null;
    }

    private static boolean mayControl(ServerPlayer player) {
        return !DisasterConfig.get().remoteRequiresOp || player.hasPermissions(2);
    }

    private static void reply(ServerPlayer player, boolean ok, String msg) {
        ServerPlayNetworking.send(player, new Payloads.RemoteResult(ok, msg));
    }

    private static void handleActivate(ServerPlayer player, Payloads.Activate p) {
        ItemStack stack = remoteInHand(player);
        if (stack == null) return;
        if (!mayControl(player)) { reply(player, false, "Operator clearance required"); return; }
        DisasterType type = DisasterType.byId(p.disaster());
        int intensity = Mth.clamp(p.intensity(), 1, 5);
        if (!DisasterConfig.isEnabled(type.id)) { reply(player, false, type.displayName + " is disabled on this server"); return; }
        stack.set(ModComponents.REMOTE_STATE, new RemoteState(type.ordinal(), intensity));
        Vec3 target;
        if (p.targeted()) {
            Vec3 aim = new Vec3(p.x(), p.y(), p.z());
            int range = DisasterConfig.get().remoteRange;
            if (aim.distanceTo(player.getEyePosition()) > range + 8 || !player.serverLevel().isLoaded(BlockPos.containing(aim))) {
                reply(player, false, "NO TARGET IN RANGE");
                return;
            }
            target = DisasterPlacement.at(player.serverLevel(), aim, type);
        } else target = DisasterPlacement.forPlayer(player.serverLevel(), player, type);
        DisasterManager.get(player.serverLevel()).schedule(player, type, intensity, target);
        reply(player, true, "Arming " + type.displayName);
    }

    public static void sendCountdown(ServerPlayer player, DisasterType type, int intensity, int seconds) {
        ServerPlayNetworking.send(player, new Payloads.Countdown(type.ordinal(), intensity, seconds));
    }

    public static void sendMerge(ServerLevel level, Disaster leader, Disaster follower) {
        var msg = new Payloads.Merge(leader.id(), leader.type().ordinal(), follower.type().ordinal(), leader.intensity(), leader.pos().x, leader.pos().y, leader.pos().z);
        for (ServerPlayer sp : level.players())
            if (DisasterUtil.horizontalDist(leader.pos(), sp.getX(), sp.getZ()) < DisasterManager.SYNC_RANGE + leader.radius()) ServerPlayNetworking.send(sp, msg);
    }

    public static void sendAlert(ServerLevel level, Disaster d, ServerPlayer player) {
        ServerPlayNetworking.send(player, new Payloads.Alert(d.type().ordinal(), d.intensity(), d.pos().x, d.pos().y, d.pos().z, d.isNatural()));
    }

    public static void broadcastAlert(ServerLevel level, Disaster d) {
        double range = SYNC_RANGE_FOR(d);
        for (ServerPlayer sp : level.players()) {
            if (sp.position().distanceTo(d.pos()) < range) {
                sendAlert(level, d, sp);
                sp.displayClientMessage(Component.literal("⚠ EMERGENCY ALERT: " + d.type().displayName + " (" + DisasterType.intensityName(d.intensity()) + ") detected near "
                        + BlockPos.containing(d.pos()).toShortString()), false);
            }
        }
    }

    private static double SYNC_RANGE_FOR(Disaster d) { return d.radius() + 256; }

    public static void syncDisasters(ServerLevel level, DisasterManager m) {
        List<ServerPlayer> players = level.players();
        if (players.isEmpty()) return;
        for (ServerPlayer sp : players) {
            List<DisasterSnapshot> list = new ArrayList<>();
            for (Disaster d : m.active()) {
                if (d.isFinished()) continue;
                if (DisasterUtil.horizontalDist(d.pos(), sp.getX(), sp.getZ()) < DisasterManager.SYNC_RANGE + d.radius()) list.add(d.snapshot());
            }
            ServerPlayNetworking.send(sp, new Payloads.SyncDisasters(list));
        }
    }

    public static void syncEnvironment(ServerLevel level, DisasterManager m) {
        for (ServerPlayer sp : level.players()) {
            Conditions c = m.environment.sample(level, sp.blockPosition(), m);
            ServerPlayNetworking.send(sp, new Payloads.Environment(c, DisasterConfig.get().blockDestruction, DisasterConfig.get().remoteRange));
        }
    }
}
