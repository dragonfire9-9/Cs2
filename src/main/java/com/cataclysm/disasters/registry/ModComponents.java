package com.cataclysm.disasters.registry;

import com.cataclysm.disasters.NaturalDisasters;
import com.cataclysm.disasters.item.RemoteState;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;

public final class ModComponents {
    public static final DataComponentType<RemoteState> REMOTE_STATE = Registry.register(
            BuiltInRegistries.DATA_COMPONENT_TYPE, NaturalDisasters.id("remote_state"),
            DataComponentType.<RemoteState>builder().persistent(RemoteState.CODEC).networkSynchronized(RemoteState.STREAM_CODEC).build());

    public static void init() {}
}
