package com.cataclysm.disasters.item;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/** Persistent selection stored on the remote: chosen disaster and intensity. */
public record RemoteState(int disaster, int intensity) {
    public static final RemoteState DEFAULT = new RemoteState(0, 3);
    public static final Codec<RemoteState> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.fieldOf("disaster").forGetter(RemoteState::disaster),
            Codec.INT.fieldOf("intensity").forGetter(RemoteState::intensity)).apply(i, RemoteState::new));
    public static final StreamCodec<ByteBuf, RemoteState> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, RemoteState::disaster, ByteBufCodecs.VAR_INT, RemoteState::intensity, RemoteState::new);
}
