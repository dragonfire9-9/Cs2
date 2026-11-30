package com.cataclysm.disasters.item;

import com.cataclysm.disasters.disaster.DisasterType;
import com.cataclysm.disasters.registry.ModComponents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import java.util.List;
import java.util.function.Consumer;

/**
 * The Disaster Remote. Right-click is handled client-side by the first-person animation controller: the
 * off hand presses the red button, and when the press physically bottoms out the control interface opens.
 */
public class DisasterRemoteItem extends Item {
    /** Installed by the client entrypoint; keeps client classes off the dedicated server. */
    public static Consumer<InteractionHand> clientUseHook = h -> {};

    public DisasterRemoteItem(Properties properties) { super(properties); }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (level.isClientSide) clientUseHook.accept(hand);
        // consume() = no vanilla arm swing; the custom animation handles all motion.
        return InteractionResultHolder.consume(stack);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> tooltip, TooltipFlag flag) {
        RemoteState s = stack.getOrDefault(ModComponents.REMOTE_STATE, RemoteState.DEFAULT);
        DisasterType t = DisasterType.byId(s.disaster());
        tooltip.add(Component.literal("Emergency Disaster Control Unit").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.literal("Armed: ").withStyle(ChatFormatting.DARK_GRAY)
                .append(Component.literal(t.displayName).withStyle(ChatFormatting.RED))
                .append(Component.literal(" | Level " + s.intensity() + " " + DisasterType.intensityName(s.intensity())).withStyle(ChatFormatting.GOLD)));
        tooltip.add(Component.literal("Right-click to press the button").withStyle(ChatFormatting.DARK_AQUA, ChatFormatting.ITALIC));
    }

    @Override
    public boolean isFoil(ItemStack stack) { return false; }
}
