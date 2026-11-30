package com.cataclysm.disasters;

import com.cataclysm.disasters.command.DisasterCommand;
import com.cataclysm.disasters.config.DisasterConfig;
import com.cataclysm.disasters.disaster.DisasterManager;
import com.cataclysm.disasters.network.ModNetwork;
import com.cataclysm.disasters.registry.*;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.resources.ResourceLocation;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class NaturalDisasters implements ModInitializer {
    public static final String MOD_ID = "natural_disasters";
    public static final Logger LOG = LoggerFactory.getLogger("NaturalDisasters");

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }

    @Override
    public void onInitialize() {
        DisasterConfig.load();
        ModComponents.init();
        ModSounds.init();
        ModParticles.init();
        ModEntities.init();
        ModItems.init();
        ModNetwork.initCommon();
        CommandRegistrationCallback.EVENT.register((dispatcher, ctx, env) -> DisasterCommand.register(dispatcher));
        ServerTickEvents.END_WORLD_TICK.register(level -> DisasterManager.get(level).tick(level));
        LOG.info("Natural Disasters initialised: {} disaster types registered", com.cataclysm.disasters.disaster.DisasterType.values().length);
    }
}
