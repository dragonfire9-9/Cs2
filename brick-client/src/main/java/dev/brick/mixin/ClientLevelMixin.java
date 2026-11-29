package dev.brick.mixin;

import dev.brick.module.SkyHook;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ClientLevel.class)
public abstract class ClientLevelMixin {
	// require = 0: if this method signature does not exist on the running version, the hook is skipped instead of crashing.
	@Inject(method = "getSkyColor(Lnet/minecraft/world/phys/Vec3;F)I", at = @At("RETURN"), cancellable = true, require = 0)
	private void brick$sky(Vec3 pos, float partialTick, CallbackInfoReturnable<Integer> cir) {
		SkyHook.hits++;
		Integer o = SkyHook.override(cir.getReturnValue());
		if (o != null) cir.setReturnValue(o);
	}
}
