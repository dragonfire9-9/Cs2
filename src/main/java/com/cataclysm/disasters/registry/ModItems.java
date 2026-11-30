package com.cataclysm.disasters.registry;

import com.cataclysm.disasters.NaturalDisasters;
import com.cataclysm.disasters.item.DisasterRemoteItem;
import com.cataclysm.disasters.item.RemoteState;
import net.fabricmc.fabric.api.itemgroup.v1.FabricItemGroup;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;

public final class ModItems {
    public static final DisasterRemoteItem DISASTER_REMOTE = Registry.register(BuiltInRegistries.ITEM, NaturalDisasters.id("disaster_remote"),
            new DisasterRemoteItem(new Item.Properties().stacksTo(1).rarity(Rarity.EPIC).fireResistant()
                    .component(ModComponents.REMOTE_STATE, RemoteState.DEFAULT)));

    public static final CreativeModeTab TAB = Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB, NaturalDisasters.id("main"),
            FabricItemGroup.builder().title(Component.translatable("itemGroup.natural_disasters"))
                    .icon(() -> new ItemStack(DISASTER_REMOTE))
                    .displayItems((params, out) -> out.accept(DISASTER_REMOTE)).build());

    public static void init() {}
}
