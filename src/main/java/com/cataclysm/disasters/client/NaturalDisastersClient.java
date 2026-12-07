package com.cataclysm.disasters.client;

import com.cataclysm.disasters.NaturalDisasters;
import com.cataclysm.disasters.client.anim.RemoteAnimator;
import com.cataclysm.disasters.client.entity.DisasterEntityRenderers;
import com.cataclysm.disasters.client.fx.*;
import com.cataclysm.disasters.client.particle.DisasterParticle;
import com.cataclysm.disasters.client.particle.DisasterParticle.Kind;
import com.cataclysm.disasters.client.render.RemoteHandAccess;
import com.cataclysm.disasters.client.render.RemoteRenderer;
import com.cataclysm.disasters.client.state.ClientDisasterState;
import com.cataclysm.disasters.disaster.DisasterType;
import com.cataclysm.disasters.item.DisasterRemoteItem;
import com.cataclysm.disasters.network.Payloads;
import com.cataclysm.disasters.registry.*;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.particle.v1.ParticleFactoryRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.BuiltinItemRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.fabric.api.client.rendering.v1.WorldRenderEvents;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.fabricmc.fabric.api.resource.SimpleSynchronousResourceReloadListener;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

public class NaturalDisastersClient implements ClientModInitializer {
    public static KeyMapping inspectKey, wheelKey;

    @Override
    public void onInitializeClient() {
        // the use key is read directly by the animator (tap = wheel, hold = fire at the crosshair)
        DisasterRemoteItem.clientUseHook = hand -> {};
        BuiltinItemRendererRegistry.INSTANCE.register(ModItems.DISASTER_REMOTE, RemoteRenderer.INSTANCE);
        RemoteAnimator.INSTANCE.setUnequipCallback(() -> {
            var r = Minecraft.getInstance().gameRenderer.itemInHandRenderer;
            ((RemoteHandAccess) r).nd$resetMainHand();
        });

        registerParticle(ModParticles.DEBRIS, Kind.DEBRIS);
        registerParticle(ModParticles.DUST, Kind.DUST);
        registerParticle(ModParticles.ASH, Kind.ASH);
        registerParticle(ModParticles.EMBER, Kind.EMBER);
        registerParticle(ModParticles.SMOKE, Kind.SMOKE);
        registerParticle(ModParticles.SNOW, Kind.SNOW);
        registerParticle(ModParticles.SAND, Kind.SAND);
        registerParticle(ModParticles.HAIL, Kind.HAIL);
        registerParticle(ModParticles.RAIN, Kind.RAIN);
        registerParticle(ModParticles.SPRAY, Kind.SPRAY);
        registerParticle(ModParticles.LEAF, Kind.LEAF);
        registerParticle(ModParticles.FUNNEL, Kind.FUNNEL);
        registerParticle(ModParticles.SHOCKWAVE, Kind.SHOCKWAVE);
        registerParticle(ModParticles.FIRE_TONGUE, Kind.FLAME);
        registerParticle(ModParticles.FALLING_ROCK, Kind.ROCK);

        EntityRendererRegistry.register(ModEntities.DEBRIS, DisasterEntityRenderers.Debris::new);
        EntityRendererRegistry.register(ModEntities.METEOR, DisasterEntityRenderers.Meteor::new);
        EntityRendererRegistry.register(ModEntities.VOLCANIC_BOMB, DisasterEntityRenderers.Bomb::new);
        EntityRendererRegistry.register(ModEntities.HAILSTONE, DisasterEntityRenderers.Hail::new);

        wheelKey = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.natural_disasters.wheel", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_R, "key.categories.natural_disasters"));
        inspectKey = KeyBindingHelper.registerKeyBinding(new KeyMapping("key.natural_disasters.inspect", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_I, "key.categories.natural_disasters"));

        ClientPlayNetworking.registerGlobalReceiver(Payloads.SyncDisasters.TYPE, (p, ctx) -> ctx.client().execute(() -> ClientDisasterState.accept(p.disasters())));
        ClientPlayNetworking.registerGlobalReceiver(Payloads.Environment.TYPE, (p, ctx) -> ctx.client().execute(() -> {
            ClientDisasterState.conditions = p.conditions();
            ClientDisasterState.terrainDamage = p.terrainDamage();
            ClientDisasterState.range = p.range();
        }));
        ClientPlayNetworking.registerGlobalReceiver(Payloads.Countdown.TYPE, (p, ctx) -> ctx.client().execute(() -> {
            ClientDisasterState.countdownType = p.disaster();
            ClientDisasterState.countdownIntensity = p.intensity();
            ClientDisasterState.countdownSeconds = p.seconds();
            ClientDisasterState.countdownSetAt = System.currentTimeMillis();
            if (com.cataclysm.disasters.config.DisasterConfig.get().cinematicCountdown) CinematicHud.onCountdown(p.disaster(), p.seconds());
            else if (p.seconds() > 0) ui(ModSounds.REMOTE_COUNTDOWN, 1f, 0.7f);
        }));
        ClientPlayNetworking.registerGlobalReceiver(Payloads.Alert.TYPE, (p, ctx) -> ctx.client().execute(() -> {
            ClientDisasterState.ALERTS.add(new ClientDisasterState.AlertInfo(DisasterType.byId(p.disaster()), p.intensity(), new Vec3(p.x(), p.y(), p.z()), p.natural(), System.currentTimeMillis()));
            ClientDisasterState.countdownSeconds = -1;
            ui(ModSounds.ALERT_SIREN, 1f, p.natural() ? 0.6f : 0.35f);
        }));
        ClientPlayNetworking.registerGlobalReceiver(Payloads.Merge.TYPE, (p, ctx) -> ctx.client().execute(() ->
                CinematicFX.onMerge(p.typeA(), p.typeB(), p.intensity(), p.x(), p.y(), p.z())));
        ClientPlayNetworking.registerGlobalReceiver(Payloads.RemoteResult.TYPE, (p, ctx) -> ctx.client().execute(() -> {
            ClientDisasterState.lastResult = p.message();
            ClientDisasterState.lastResultOk = p.ok();
            ClientDisasterState.lastResultAt = System.currentTimeMillis();
            if (!p.ok()) ui(ModSounds.REMOTE_DENIED, 1f, 0.6f);
            var player = Minecraft.getInstance().player;
            if (player != null) player.displayClientMessage(net.minecraft.network.chat.Component.literal("[EDCU-7] " + p.message()), true);
        }));
        ClientPlayConnectionEvents.DISCONNECT.register((h, c) -> c.execute(() -> { ClientDisasterState.clear(); DisasterSoundManager.stopAll(); Atmosphere.reset(); SoftParticles.clear(); }));

        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            if (mc.level == null) return;
            ClientDisasterState.tick();
            RemoteAnimator.INSTANCE.clientTick();
            Atmosphere.tick();
            ClientEffects.tick();
            CinematicFX.tick();
            SoftParticles.tick();
            DisasterSoundManager.tick();
            while (inspectKey.consumeClick()) RemoteAnimator.INSTANCE.onInspect();
            while (wheelKey.consumeClick()) {
                if (com.cataclysm.disasters.client.state.RemoteTargeting.holdingRemote() && mc.screen == null) {
                    RemoteAnimator.INSTANCE.screenPower = 1;
                    mc.setScreen(new com.cataclysm.disasters.client.gui.DisasterWheelScreen());
                }
            }
        });
        WorldRenderEvents.START.register(ctx -> com.cataclysm.disasters.client.state.RemoteTargeting.update(ctx.tickCounter().getGameTimeDeltaPartialTick(false)));
        WorldRenderEvents.AFTER_TRANSLUCENT.register(DisasterWorldRenderer::render);
        WorldRenderEvents.AFTER_TRANSLUCENT.register(SoftParticles::render);
        WorldRenderEvents.AFTER_TRANSLUCENT.register(TargetMarker::render);
        HudRenderCallback.EVENT.register(HudOverlay::render);

        ResourceManagerHelper.get(PackType.CLIENT_RESOURCES).registerReloadListener(new SimpleSynchronousResourceReloadListener() {
            @Override public ResourceLocation getFabricId() { return NaturalDisasters.id("remote_rig"); }
            @Override public void onResourceManagerReload(ResourceManager manager) { RemoteAnimator.INSTANCE.reload(); CinematicPost.invalidate(); }
        });
    }

    private static void registerParticle(SimpleParticleType type, Kind kind) {
        ParticleFactoryRegistry.getInstance().register(type, sprites -> new DisasterParticle.Provider(sprites, kind));
    }

    private static void ui(net.minecraft.sounds.SoundEvent e, float pitch, float vol) {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(e, pitch, vol));
    }
}
