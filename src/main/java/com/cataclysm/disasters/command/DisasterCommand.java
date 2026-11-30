package com.cataclysm.disasters.command;

import com.cataclysm.disasters.config.DisasterConfig;
import com.cataclysm.disasters.disaster.*;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.coordinates.Vec3Argument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/** /disaster start|stop|list|conditions|natural|reload */
public final class DisasterCommand {
    private DisasterCommand() {}

    public static void register(CommandDispatcher<CommandSourceStack> d) {
        d.register(Commands.literal("disaster").requires(s -> s.hasPermission(2))
                .then(Commands.literal("start")
                        .then(Commands.argument("type", StringArgumentType.word())
                                .suggests((c, b) -> SharedSuggestionProvider.suggest(java.util.Arrays.stream(DisasterType.values()).map(t -> t.id), b))
                                .executes(c -> start(c, 3, null))
                                .then(Commands.argument("intensity", IntegerArgumentType.integer(1, 5))
                                        .executes(c -> start(c, IntegerArgumentType.getInteger(c, "intensity"), null))
                                        .then(Commands.argument("pos", Vec3Argument.vec3())
                                                .executes(c -> start(c, IntegerArgumentType.getInteger(c, "intensity"), Vec3Argument.getVec3(c, "pos")))))))
                .then(Commands.literal("stop").executes(c -> {
                    int n = DisasterManager.get(c.getSource().getLevel()).stopAll();
                    c.getSource().sendSuccess(() -> Component.literal("Stopping " + n + " disaster(s)"), true);
                    return n;
                }))
                .then(Commands.literal("list").executes(DisasterCommand::list))
                .then(Commands.literal("conditions").executes(DisasterCommand::conditions))
                .then(Commands.literal("natural")
                        .then(Commands.literal("on").executes(c -> natural(c, true)))
                        .then(Commands.literal("off").executes(c -> natural(c, false))))
                .then(Commands.literal("reload").executes(c -> {
                    DisasterConfig.load();
                    c.getSource().sendSuccess(() -> Component.literal("Natural Disasters config reloaded"), true);
                    return 1;
                })));
    }

    private static int start(CommandContext<CommandSourceStack> c, int intensity, Vec3 pos) {
        DisasterType t = DisasterType.byName(StringArgumentType.getString(c, "type"));
        if (t == null) { c.getSource().sendFailure(Component.literal("Unknown disaster")); return 0; }
        ServerLevel level = c.getSource().getLevel();
        Vec3 p = pos;
        if (p == null) {
            var player = c.getSource().getPlayer();
            p = player != null ? DisasterPlacement.forPlayer(level, player, t) : c.getSource().getPosition();
        }
        Disaster dis = DisasterManager.get(level).spawn(level, t, intensity, p, false);
        if (dis != null) com.cataclysm.disasters.network.ModNetwork.broadcastAlert(level, dis);
        c.getSource().sendSuccess(() -> Component.literal("Started " + t.displayName + " (level " + intensity + ")"), true);
        return 1;
    }

    private static int list(CommandContext<CommandSourceStack> c) {
        var m = DisasterManager.get(c.getSource().getLevel());
        if (m.active().isEmpty()) c.getSource().sendSuccess(() -> Component.literal("No active disasters"), false);
        for (Disaster d : m.active()) {
            String s = String.format("#%d %s L%d at %.0f %.0f %.0f  %ds left%s%s", d.id(), d.type().displayName, d.intensity(), d.pos().x, d.pos().y, d.pos().z,
                    d.remainingTicks() / 20, d.isNatural() ? " (natural)" : "", d.isEnding() ? " [ending]" : "");
            c.getSource().sendSuccess(() -> Component.literal(s), false);
        }
        return m.active().size();
    }

    private static int conditions(CommandContext<CommandSourceStack> c) {
        ServerLevel level = c.getSource().getLevel();
        var m = DisasterManager.get(level);
        Conditions k = m.environment.sample(level, net.minecraft.core.BlockPos.containing(c.getSource().getPosition()), m);
        c.getSource().sendSuccess(() -> Component.literal(String.format("%s | %s | %.1f°C | RH %.0f%% | wind %.1f m/s | %.0f hPa | soil %.0f%% | drought %.0f%% | CAPE %.0f%%",
                k.biome(), k.seasonName(), k.temperatureC(), k.humidity(), k.windSpeed(), k.pressure(), k.rainfall() * 100, k.dryness() * 100, k.instability() * 100)), false);
        StringBuilder sb = new StringBuilder("Risk: ");
        for (DisasterType t : DisasterType.values()) sb.append(t.id).append(' ').append(Math.round(k.risk()[t.ordinal()] * 100)).append("%  ");
        c.getSource().sendSuccess(() -> Component.literal(sb.toString()), false);
        return 1;
    }

    private static int natural(CommandContext<CommandSourceStack> c, boolean on) {
        DisasterConfig.get().naturalDisasters = on;
        DisasterConfig.save();
        c.getSource().sendSuccess(() -> Component.literal("Natural disasters " + (on ? "enabled" : "disabled")), true);
        return 1;
    }
}
