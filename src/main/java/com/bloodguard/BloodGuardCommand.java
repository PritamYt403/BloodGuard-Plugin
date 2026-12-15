
package com.bloodguard;

import net.luckperms.api.model.group.Group;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.plugin.Plugin;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class BloodGuardCommand implements CommandExecutor, TabCompleter {

    private final BloodGuardPlugin plugin;

    public BloodGuardCommand(BloodGuardPlugin plugin) {
        this.plugin = plugin;
    }

    private void send(CommandSender sender, String path) {
        sender.sendMessage(
                plugin.getPrefix() + plugin.color(plugin.getMessage(path))
        );
    }

    private void send(
            CommandSender sender,
            String path,
            String permission,
            String rank
    ) {
        String message = plugin.getMessage(path)
                .replace("%permission%", permission == null ? "" : permission)
                .replace("%rank%", rank == null ? "" : rank);

        sender.sendMessage(
                plugin.getPrefix() + plugin.color(message)
        );
    }

    private void sendDatabaseError(CommandSender sender, SQLException exception) {
        plugin.getLogger().severe(
                "Database operation failed: " + exception.getMessage()
        );

        send(sender, "errors.internal-error");
    }

    private Group getGroup(String rankName) {
        return plugin.getLuckPerms()
                .getGroupManager()
                .getGroup(rankName);
    }

    @Override
    public boolean onCommand(
            CommandSender sender,
            Command command,
            String label,
            String[] args
    ) {

        if (!sender.hasPermission("bloodguard.admin")) {
            send(sender, "no-permission");
            return true;
        }

        if (args.length == 1 && args[0].equalsIgnoreCase("reload")) {

            plugin.reloadConfig();

            if (!plugin.reloadMessages()) {
                sender.sendMessage(
                        plugin.getPrefix()
                                + plugin.color(
                                "&cMessages reload failed! Check messages.yml and console."
                        )
                );
                return true;
            }

            send(sender, "reload-success");
            return true;
        }

        if (args.length == 0) {
            send(sender, "help.header");
            send(sender, "help.title");
            send(sender, "help.rank");
            send(sender, "help.add");
            send(sender, "help.remove");
            send(sender, "help.list");
            send(sender, "help.reload");
            send(sender, "help.footer");
            return true;
        }

        if (args.length < 2) {
            send(sender, "usage.main");
            return true;
        }

        String rankName = args[0];
        Group group = getGroup(rankName);

        if (group == null) {
            String message = plugin.getMessage("rank-not-found")
                    .replace("%rank%", rankName);

            sender.sendMessage(
                    plugin.getPrefix() + plugin.color(message)
            );
            return true;
        }

        String rank = group.getName();
        String action = args[1].toLowerCase(Locale.ROOT);

        try {

            switch (action) {

                case "add": {
                    if (args.length != 3) {
                        send(sender, "usage.add");
                        return true;
                    }

                    String permission = args[2]
                            .trim()
                            .toLowerCase(Locale.ROOT);

                    if (permission.isBlank()) {
                        send(sender, "usage.add");
                        return true;
                    }

                    boolean added = plugin.getDatabaseManager()
                            .addPermission(
                                    rank,
                                    permission,
                                    sender.getName()
                            );

                    if (!added) {
                        send(sender, "permission-exists");
                        return true;
                    }

                    send(sender, "permission-added", permission, rank);
                    return true;
                }

                case "remove": {
                    if (args.length != 3) {
                        send(sender, "usage.remove");
                        return true;
                    }

                    String permission = args[2]
                            .trim()
                            .toLowerCase(Locale.ROOT);

                    if (permission.isBlank()) {
                        send(sender, "usage.remove");
                        return true;
                    }

                    boolean removed = plugin.getDatabaseManager()
                            .removePermission(
                                    rank,
                                    permission,
                                    sender.getName()
                            );

                    if (!removed) {
                        send(sender, "permission-not-found");
                        return true;
                    }

                    send(sender, "permission-removed", permission, rank);
                    return true;
                }

                case "list": {
                    if (args.length != 2) {
                        send(sender, "usage.main");
                        return true;
                    }

                    List<String> permissions = plugin.getDatabaseManager()
                            .getPermissions(rank);

                    String header = plugin.getMessage("list-header")
                            .replace("%rank%", rank);

                    sender.sendMessage(
                            plugin.getPrefix() + plugin.color(header)
                    );

                    if (permissions.isEmpty()) {
                        send(sender, "empty-permissions", "", rank);
                        return true;
                    }

                    for (String permission : permissions) {
                        String line = plugin.getMessage("list-format")
                                .replace("%permission%", permission);

                        sender.sendMessage(
                                plugin.getPrefix() + plugin.color(line)
                        );
                    }

                    return true;
                }

                default:
                    send(sender, "invalid-action");
                    return true;
            }

        } catch (SQLException exception) {
            sendDatabaseError(sender, exception);
            return true;
        }
    }

    private List<String> getAvailablePermissions() {
        List<String> available = new ArrayList<>();

        for (Plugin installedPlugin : Bukkit.getPluginManager().getPlugins()) {

            Map<String, Map<String, Object>> commands =
                    installedPlugin.getDescription().getCommands();

            if (commands == null) {
                continue;
            }

            for (Map.Entry<String, Map<String, Object>> entry
                    : commands.entrySet()) {

                String commandName = entry.getKey();
                Map<String, Object> details = entry.getValue();

                Object permissionValue = details.get("permission");

                if (permissionValue instanceof String
                        && !((String) permissionValue).isBlank()) {

                    available.add((String) permissionValue);

                } else {
                    available.add(
                            "bloodguard.command."
                                    + commandName.toLowerCase(Locale.ROOT)
                    );
                }
            }
        }

        return available;
    }

    @Override
    public List<String> onTabComplete(
            CommandSender sender,
            Command command,
            String alias,
            String[] args
    ) {

        if (!sender.hasPermission("bloodguard.admin")) {
            return Collections.emptyList();
        }

        List<String> suggestions = new ArrayList<>();

        if (args.length == 1) {

            for (Group group : plugin.getLuckPerms()
                    .getGroupManager().getLoadedGroups()) {

                suggestions.add(group.getName());
            }

            suggestions.add("reload");

        } else if (args.length == 2
                && !args[0].equalsIgnoreCase("reload")) {

            if (getGroup(args[0]) == null) {
                return Collections.emptyList();
            }

            suggestions.add("add");
            suggestions.add("remove");
            suggestions.add("list");

        } else if (args.length == 3
                && !args[0].equalsIgnoreCase("reload")) {

            Group group = getGroup(args[0]);

            if (group == null) {
                return Collections.emptyList();
            }

            String action = args[1].toLowerCase(Locale.ROOT);

            try {

                if (action.equals("add")) {

                    List<String> existing = plugin.getDatabaseManager()
                            .getPermissions(group.getName());

                    suggestions.addAll(getAvailablePermissions());

                    suggestions.removeIf(permission ->
                            existing.stream().anyMatch(
                                    permission::equalsIgnoreCase
                            )
                    );

                } else if (action.equals("remove")) {

                    suggestions.addAll(
                            plugin.getDatabaseManager()
                                    .getPermissions(group.getName())
                    );
                }

            } catch (SQLException exception) {

                plugin.getLogger().severe(
                        "Could not load tab suggestions from database: "
                                + exception.getMessage()
                );

                return Collections.emptyList();
            }
        }

        String input = args[args.length - 1]
                .toLowerCase(Locale.ROOT);

        suggestions.removeIf(suggestion ->
                !suggestion.toLowerCase(Locale.ROOT).startsWith(input)
        );

        return suggestions;
    }
}
