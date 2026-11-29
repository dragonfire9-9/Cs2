package dev.brick.mixin;

import dev.brick.gui.GeneralSettings;
import dev.brick.gui.BrickTitleScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(Minecraft.class)
public class MinecraftMixin {
	@ModifyVariable(method = "setScreen", at = @At("HEAD"), argsOnly = true)
	private Screen brick$replaceTitle(Screen screen) {
		if (screen instanceof TitleScreen && GeneralSettings.REPLACE_TITLE.value) return new BrickTitleScreen();
		return screen;
	}
}
