package net.xansidev.ability.server;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import java.io.IOException;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.command.CommandSource;
import net.minecraft.server.command.CommandManager;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.text.Text;
import net.xansidev.ability.AbilityPermission;
import net.xansidev.ability.config.AbberationzConfig;
import net.xansidev.ability.config.AbberationzConfigLoader;
import net.xansidev.ability.config.ConfigHolder;

final class RoleCommands {
    private static final List<String> ROLES = List.of("tado", "ghosty", "baaashi");

    private RoleCommands() {
    }

    static LiteralArgumentBuilder<ServerCommandSource> create() {
        return CommandManager.literal("role")
                .then(changeCommand("add", true))
                .then(changeCommand("remove", false))
                .then(CommandManager.literal("list").executes(ctx -> list(ctx.getSource())));
    }

    private static LiteralArgumentBuilder<ServerCommandSource> changeCommand(String name, boolean add) {
        LiteralArgumentBuilder<ServerCommandSource> command = CommandManager.literal(name);
        for (String role : ROLES) {
            command.then(CommandManager.literal(role)
                    .then(CommandManager.argument("player", StringArgumentType.word())
                            .suggests((ctx, builder) -> CommandSource.suggestMatching(
                                    ctx.getSource().getServer().getPlayerNames(), builder))
                            .executes(ctx -> change(ctx.getSource(), role,
                                    StringArgumentType.getString(ctx, "player"), add))));
        }
        return command;
    }

    private static int change(ServerCommandSource source, String role, String name, boolean add) {
        ServerPlayerEntity player = source.getServer().getPlayerManager().getPlayer(name);
        if (player == null) {
            source.sendError(Text.literal("Player " + name + " is not online. Ask them to join first."));
            return 0;
        }
        ConfigHolder holder = AbilityServerService.configHolder();
        Set<AbilityPermission> previous = holder.get().permissionsFor(player.getUuid());
        try {
            holder.updateRole(AbilityServerService.configPath(), role, player.getUuid(), add);
        } catch (IOException e) {
            source.sendError(Text.literal("Could not change role for " + name + ": " + e.getMessage()));
            return 0;
        }
        AbilityServerService.refreshRolePermissions(player, previous);
        String message = (add ? "Added " : "Removed ") + role + (add ? " to " : " from ")
                + player.getGameProfile().getName() + ". Saved to config/abberationz.json.";
        if (!holder.get().enabled()) {
            message += " New abilities are disabled in the config.";
        }
        String feedback = message;
        source.sendFeedback(() -> Text.literal(feedback), true);
        return 1;
    }

    private static int list(ServerCommandSource source) {
        AbberationzConfig config;
        try {
            config = AbberationzConfigLoader.readMatchingConfig(AbilityServerService.configPath(),
                    AbilityServerService.configHolder().get());
        } catch (IOException e) {
            source.sendError(Text.literal("Could not list roles: " + e.getMessage()));
            return 0;
        }
        source.sendFeedback(() -> Text.literal("Abberationz roles (new abilities "
                + (config.enabled() ? "enabled" : "disabled") + "):"), false);
        for (String role : ROLES) {
            Set<UUID> members = config.roles().members(role);
            String people = members.stream().map(uuid -> {
                ServerPlayerEntity online = source.getServer().getPlayerManager().getPlayer(uuid);
                return online == null ? uuid + " (offline)" : online.getGameProfile().getName() + " (" + uuid + ")";
            }).reduce((left, right) -> left + ", " + right).orElse("none");
            source.sendFeedback(() -> Text.literal(role + ": " + people), false);
        }
        return 1;
    }
}
