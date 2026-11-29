package dev.brick.util;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.component.DataComponents;

import java.util.function.Predicate;

/** Inventory helpers. Inventory index: 0-8 hotbar, 9-35 main. Menu slot: hotbar = 36-44, main = 9-35, armor 5-8, offhand 45. */
public final class Inv {
	private Inv() {}
	private static Minecraft mc() { return Minecraft.getInstance(); }

	public static int selected() { return mc().player.getInventory().getSelectedSlot(); }
	public static void select(int i) { if (i >= 0 && i < 9) mc().player.getInventory().setSelectedSlot(i); }
	public static ItemStack stack(int invIndex) { return mc().player.getInventory().getItem(invIndex); }
	public static int menuSlot(int invIndex) { return invIndex < 9 ? invIndex + 36 : invIndex; }

	public static int findHotbar(Predicate<ItemStack> p) {
		for (int i = 0; i < 9; i++) { ItemStack s = stack(i); if (!s.isEmpty() && p.test(s)) return i; }
		return -1;
	}

	public static int findInv(Predicate<ItemStack> p) {
		for (int i = 0; i < 36; i++) { ItemStack s = stack(i); if (!s.isEmpty() && p.test(s)) return i; }
		return -1;
	}

	/** Click in the container the player currently has open (or the inventory). */
	public static void click(int slot, int button, ClickType type) {
		LocalPlayer p = mc().player;
		mc().gameMode.handleInventoryMouseClick(p.containerMenu.containerId, slot, button, type, p);
	}

	/** Click in the player's own inventory menu. */
	public static void clickOwn(int slot, int button, ClickType type) {
		LocalPlayer p = mc().player;
		mc().gameMode.handleInventoryMouseClick(p.inventoryMenu.containerId, slot, button, type, p);
	}

	/** Swaps two inventory-menu slots using three pickup clicks. Cursor must be empty. */
	public static void swapOwn(int a, int b) {
		clickOwn(a, 0, ClickType.PICKUP);
		clickOwn(b, 0, ClickType.PICKUP);
		clickOwn(a, 0, ClickType.PICKUP);
	}

	/** Makes sure an item matching p is in the hotbar; returns its hotbar index or -1. */
	public static int toHotbar(Predicate<ItemStack> p) {
		int h = findHotbar(p);
		if (h >= 0) return h;
		int i = findInv(p);
		if (i < 0) return -1;
		int target = selected();
		clickOwn(menuSlot(i), target, ClickType.SWAP);
		return target;
	}

	public static EquipmentSlot equipSlot(ItemStack s) {
		var eq = s.get(DataComponents.EQUIPPABLE);
		return eq == null ? null : eq.slot();
	}
}
