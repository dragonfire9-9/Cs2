package com.cataclysm.disasters.disaster;

import net.minecraft.network.FriendlyByteBuf;

/** Compact, network-friendly view of an active disaster used by clients for rendering, audio and the device screen. */
public record DisasterSnapshot(int id, int type, int intensity, float x, float y, float z, float radius, float strength,
                               float progress, float dirX, float dirZ, float e0, float e1, float e2, float e3, boolean natural,
                               int fusedType, boolean fusedLeader) {

    public boolean fused() { return fusedType >= 0; }

    public DisasterType disasterType() { return DisasterType.byId(type); }

    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(id); buf.writeByte(type); buf.writeByte(intensity);
        buf.writeFloat(x); buf.writeFloat(y); buf.writeFloat(z); buf.writeFloat(radius); buf.writeFloat(strength);
        buf.writeFloat(progress); buf.writeFloat(dirX); buf.writeFloat(dirZ);
        buf.writeFloat(e0); buf.writeFloat(e1); buf.writeFloat(e2); buf.writeFloat(e3); buf.writeBoolean(natural);
        buf.writeByte(fusedType); buf.writeBoolean(fusedLeader);
    }

    public static DisasterSnapshot read(FriendlyByteBuf buf) {
        return new DisasterSnapshot(buf.readVarInt(), buf.readByte(), buf.readByte(), buf.readFloat(), buf.readFloat(), buf.readFloat(),
                buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(),
                buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readBoolean(), buf.readByte(), buf.readBoolean());
    }
}
