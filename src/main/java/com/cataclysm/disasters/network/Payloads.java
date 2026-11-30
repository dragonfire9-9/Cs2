package com.cataclysm.disasters.network;

import com.cataclysm.disasters.NaturalDisasters;
import com.cataclysm.disasters.disaster.Conditions;
import com.cataclysm.disasters.disaster.DisasterSnapshot;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.ArrayList;
import java.util.List;

public final class Payloads {
    private Payloads() {}

    static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> type(String name) {
        return new CustomPacketPayload.Type<>(NaturalDisasters.id(name));
    }

    // ---------------------------------------------------------------- server -> client

    public record SyncDisasters(List<DisasterSnapshot> disasters) implements CustomPacketPayload {
        public static final Type<SyncDisasters> TYPE = Payloads.type("sync_disasters");
        public static final StreamCodec<RegistryFriendlyByteBuf, SyncDisasters> CODEC = StreamCodec.of(
                (buf, p) -> { buf.writeVarInt(p.disasters.size()); p.disasters.forEach(d -> d.write(buf)); },
                buf -> { int n = buf.readVarInt(); List<DisasterSnapshot> l = new ArrayList<>(n); for (int i = 0; i < n; i++) l.add(DisasterSnapshot.read(buf)); return new SyncDisasters(l); });
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record Environment(Conditions conditions) implements CustomPacketPayload {
        public static final Type<Environment> TYPE = Payloads.type("environment");
        public static final StreamCodec<RegistryFriendlyByteBuf, Environment> CODEC = StreamCodec.of(
                (buf, p) -> p.conditions.write(buf), buf -> new Environment(Conditions.read(buf)));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record Countdown(int disaster, int intensity, int seconds) implements CustomPacketPayload {
        public static final Type<Countdown> TYPE = Payloads.type("countdown");
        public static final StreamCodec<RegistryFriendlyByteBuf, Countdown> CODEC = StreamCodec.of(
                (buf, p) -> { buf.writeByte(p.disaster); buf.writeByte(p.intensity); buf.writeVarInt(p.seconds); },
                buf -> new Countdown(buf.readByte(), buf.readByte(), buf.readVarInt()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record Alert(int disaster, int intensity, double x, double y, double z, boolean natural) implements CustomPacketPayload {
        public static final Type<Alert> TYPE = Payloads.type("alert");
        public static final StreamCodec<RegistryFriendlyByteBuf, Alert> CODEC = StreamCodec.of(
                (buf, p) -> { buf.writeByte(p.disaster); buf.writeByte(p.intensity); buf.writeDouble(p.x); buf.writeDouble(p.y); buf.writeDouble(p.z); buf.writeBoolean(p.natural); },
                buf -> new Alert(buf.readByte(), buf.readByte(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readBoolean()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Result of a remote request (accepted / denied with a reason). */
    public record RemoteResult(boolean ok, String message) implements CustomPacketPayload {
        public static final Type<RemoteResult> TYPE = Payloads.type("remote_result");
        public static final StreamCodec<RegistryFriendlyByteBuf, RemoteResult> CODEC = StreamCodec.of(
                (buf, p) -> { buf.writeBoolean(p.ok); buf.writeUtf(p.message, 256); },
                buf -> new RemoteResult(buf.readBoolean(), buf.readUtf(256)));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    // ---------------------------------------------------------------- client -> server

    public record Activate(int disaster, int intensity) implements CustomPacketPayload {
        public static final Type<Activate> TYPE = Payloads.type("activate");
        public static final StreamCodec<RegistryFriendlyByteBuf, Activate> CODEC = StreamCodec.of(
                (buf, p) -> { buf.writeByte(p.disaster); buf.writeByte(p.intensity); }, buf -> new Activate(buf.readByte(), buf.readByte()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public record Select(int disaster, int intensity) implements CustomPacketPayload {
        public static final Type<Select> TYPE = Payloads.type("select");
        public static final StreamCodec<RegistryFriendlyByteBuf, Select> CODEC = StreamCodec.of(
                (buf, p) -> { buf.writeByte(p.disaster); buf.writeByte(p.intensity); }, buf -> new Select(buf.readByte(), buf.readByte()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** mode 0: abort countdown, 1: stop disasters near the player, 2: stop all disasters. */
    public record Cancel(int mode) implements CustomPacketPayload {
        public static final Type<Cancel> TYPE = Payloads.type("cancel");
        public static final StreamCodec<RegistryFriendlyByteBuf, Cancel> CODEC = StreamCodec.of(
                (buf, p) -> buf.writeByte(p.mode), buf -> new Cancel(buf.readByte()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    static void unused(FriendlyByteBuf b) {}
}
