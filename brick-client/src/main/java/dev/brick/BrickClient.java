package dev.brick;

import dev.brick.gui.ClickGui;
import dev.brick.gui.HudRenderer;
import dev.brick.module.ModuleManager;
import dev.brick.util.ImageManager;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.message.v1.ClientReceiveMessageEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import org.lwjgl.glfw.GLFW;

public class BrickClient implements ClientModInitializer {
	public static final String ID = "brickclient";
	public static final String NAME = "Brick Client";
	private boolean wasDown;

	@Override
	public void onInitializeClient() {
		ModuleManager.init();
		BrickConfig.load();
		ClientTickEvents.END_CLIENT_TICK.register(this::tick);
		ClientLifecycleEvents.CLIENT_STOPPING.register(c -> { ModuleManager.shutdown(); BrickConfig.save(); });

		AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (level.isClientSide()) ModuleManager.fireAttack(entity);
			return InteractionResult.PASS;
		});
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (level.isClientSide() && hand == InteractionHand.MAIN_HAND) ModuleManager.fireUseBlock(hit);
			return InteractionResult.PASS;
		});
		ClientReceiveMessageEvents.GAME.register((msg, overlay) -> { if (!overlay) ModuleManager.fireChat(msg.getString()); });
		ClientReceiveMessageEvents.MODIFY_GAME.register((msg, overlay) -> overlay ? msg : ModuleManager.modifyChat(msg));
		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(ID, "hud"), (g, tracker) -> HudRenderer.render(g));
	}

	private void tick(Minecraft mc) {
		ImageManager.tick(mc);
		dev.brick.util.SchematicManager.tick();
		long win = GLFW.glfwGetCurrentContext();
		if (win != 0L) {
			boolean down = GLFW.glfwGetKey(win, GLFW.GLFW_KEY_RIGHT_SHIFT) == GLFW.GLFW_PRESS;
			if (down && !wasDown && mc.screen == null && mc.player != null) mc.setScreen(new ClickGui());
			wasDown = down;
		}
		ModuleManager.tick(mc);
		DevAutoTest.tick(mc);
	}
}
