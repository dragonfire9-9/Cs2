package dev.brick.util;

import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.function.Predicate;

public final class BlockSets {
	private BlockSets() {}

	public static final String[] NAMES = {
		"Diamond Ore", "Ancient Debris", "Emerald Ore", "Gold Ore", "Iron Ore", "Redstone Ore", "Spawner", "Chest", "Obsidian", "Lava"
	};

	public static Predicate<BlockState> byName(String n) {
		return switch (n) {
			case "Ancient Debris" -> s -> s.is(Blocks.ANCIENT_DEBRIS);
			case "Emerald Ore" -> s -> s.is(Blocks.EMERALD_ORE) || s.is(Blocks.DEEPSLATE_EMERALD_ORE);
			case "Gold Ore" -> s -> s.is(Blocks.GOLD_ORE) || s.is(Blocks.DEEPSLATE_GOLD_ORE) || s.is(Blocks.NETHER_GOLD_ORE);
			case "Iron Ore" -> s -> s.is(Blocks.IRON_ORE) || s.is(Blocks.DEEPSLATE_IRON_ORE);
			case "Redstone Ore" -> s -> s.is(Blocks.REDSTONE_ORE) || s.is(Blocks.DEEPSLATE_REDSTONE_ORE);
			case "Spawner" -> s -> s.is(Blocks.SPAWNER);
			case "Chest" -> s -> s.is(Blocks.CHEST) || s.is(Blocks.TRAPPED_CHEST) || s.is(Blocks.BARREL);
			case "Obsidian" -> s -> s.is(Blocks.OBSIDIAN) || s.is(Blocks.CRYING_OBSIDIAN);
			case "Lava" -> s -> s.is(Blocks.LAVA);
			default -> s -> s.is(Blocks.DIAMOND_ORE) || s.is(Blocks.DEEPSLATE_DIAMOND_ORE);
		};
	}
}
