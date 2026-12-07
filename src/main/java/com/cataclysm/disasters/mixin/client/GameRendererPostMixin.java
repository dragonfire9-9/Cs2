package com.cataclysm.disasters.mixin.client;

import com.cataclysm.disasters.client.fx.CinematicPost;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Runs the cinematic post chain right after the world is drawn and before the hand, while depth is intact. */
@Mixin(GameRenderer.class)
public abstract class GameRendererPostMixin {
    @Inject(method = "renderLevel", at = @At(value = "INVOKE", shift = At.Shift.AFTER,
            target = "Lnet/minecraft/client/renderer/LevelRenderer;renderLevel(Lnet/minecraft/client/DeltaTracker;ZLnet/minecraft/client/Camera;Lnet/minecraft/client/renderer/GameRenderer;Lnet/minecraft/client/renderer/LightTexture;Lorg/joml/Matrix4f;Lorg/joml/Matrix4f;)V"))
    private void nd$cinematic(DeltaTracker delta, CallbackInfo ci) {
        CinematicPost.process(delta.getGameTimeDeltaPartialTick(false));
    }
}
