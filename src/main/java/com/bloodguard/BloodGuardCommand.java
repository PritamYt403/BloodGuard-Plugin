
package com.bloodguard;

import net.luckperms.api.model.group.Group;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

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
            String commandName,
            String rank
    ) {
        String message = plugin.getMessage(path)
                .replace("%permission%", commandName == null ? "" : commandName)
                .replace("%command%", commandName == null ? "" : commandName)
                .replace("%rank%", rank == null ? "" : rank);

        sender.sendMessage(
                plugin.getPrefix() + plugin.color(message)
        );
    }

    private void sendDatabaseError(
            CommandSender sender,
            SQLException exception
    ) {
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

    private String normalizeCommandInput(String input) {

        if (input == null) {
            return "";
        }

        String normalized = input.trim().toLowerCase(Locale.ROOT);

        while (normalized.startsWith("/")) {
            normalized = normalized.substring(1);
        }

        if (!normalized.matches("[a-z0-9_.:-]+")) {
            return "";
        }

        return normalized;
    }

    /*
     * Resolve registered commands to their canonical name.
     * Unknown commands are allowed to remain as manually typed labels.
     */
    private String resolveRegisteredCommand(String input) {

        String normalized = normalizeCommandInput(input);

        if (normalized.isBlank()) {
            return "";
        }

        Command registered =
                Bukkit.getCommandMap().getCommand(normalized);

        if (registered == null) {
            return "";
        }

        return normalizeCommandInput(registered.getName());
    }

    /*
     * Gets all currently registered vanilla and plugin commands.
     * These are autocomplete suggestions only.
     */
    private List<String> getAvailableCommands() {

        Set<String> uniqueCommands = new LinkedHashSet<>();

        for (Command registered :
                Bukkit.getCommandMap().getKnownCommands().values()) {

            if (registered == null) {
                continue;
            }

            String commandName =
                    normalizeCommandInput(registered.getName());

            if (!commandName.isBlank()) {
                uniqueCommands.add(commandName);
            }
        }

        List<String> available = new ArrayList<>(uniqueCommands);

        available.sort(String.CASE_INSENSITIVE_ORDER);

        return available;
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

                    /*
                     * IMPORTANT:
                     * Do not require the command to exist in
                     * Bukkit's command map.
                     *
                     * This allows manually typed labels such as:
                     * shop, sellgui, fly, etc.
                     */

                    String normalized =
                            normalizeCommandInput(args[2]);

                    if (normalized.isBlank()) {
                        send(sender, "usage.add");
                        return true;
                    }

                    /*
                     * If registered, use its canonical command name.
                     * Otherwise save the manually typed command label.
                     */
                    String resolved =
                            resolveRegisteredCommand(normalized);

                    String commandName = resolved.isBlank()
                            ? normalized
                            : resolved;

                    boolean added = plugin.getDatabaseManager()
                            .addCommand(
                                    rank,
                                    commandName,
                                    sender.getName()
                            );

                    if (!added) {
                        send(
                                sender,
                                "permission-exists",
                                commandName,
                                rank
                        );
                        return true;
                    }

                    send(
                            sender,
                            "permission-added",
                            commandName,
                            rank
                    );

                    return true;
                }

                case "remove": {

                    if (args.length != 3) {
                        send(sender, "usage.remove");
                        return true;
                    }

                    String normalized =
                            normalizeCommandInput(args[2]);

                    if (normalized.isBlank()) {
                        send(sender, "usage.remove");
                        return true;
                    }

                    String resolved =
                            resolveRegisteredCommand(normalized);

                    /*
                     * First try canonical name.
                     * If that does not exist, try the exact saved label.
                     */
                    boolean removed = false;

                    if (!resolved.isBlank()) {
                        removed = plugin.getDatabaseManager()
                                .removeCommand(
                                        rank,
                                        resolved,
                                        sender.getName()
                                );
                    }

                    String commandName = resolved.isBlank()
                            ? normalized
                            : resolved;

                    if (!removed && !normalized.equalsIgnoreCase(commandName)) {
                        removed = plugin.getDatabaseManager()
                                .removeCommand(
                                        rank,
                                        normalized,
                                        sender.getName()
                                );

                        if (removed) {
                            commandName = normalized;
                        }
                    }

                    if (!removed) {
                        send(
                                sender,
                                "permission-not-found",
                                normalized,
                                rank
                        );
                        return true;
                    }

                    send(
                            sender,
                            "permission-removed",
                            commandName,
                            rank
                    );

                    return true;
                }

                case "list": {

                    if (args.length != 2) {
                        send(sender, "usage.main");
                        return true;
                    }

                    List<String> commands =
                            plugin.getDatabaseManager().getCommands(rank);

                    String header = plugin.getMessage("list-header")
                            .replace("%rank%", rank);

                    sender.sendMessage(
                            plugin.getPrefix() + plugin.color(header)
                    );

                    if (commands.isEmpty()) {
                        send(sender, "empty-permissions", "", rank);
                        return true;
                    }

                    for (String commandName : commands) {

                        String line = plugin.getMessage("list-format")
                                .replace("%permission%", commandName)
                                .replace("%command%", commandName);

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

                    List<String> existing =
                            plugin.getDatabaseManager()
                                    .getCommands(group.getName());

                    suggestions.addAll(getAvailableCommands());

                    suggestions.removeIf(commandName ->
                            existing.stream().anyMatch(
                                    commandName::equalsIgnoreCase
                            )
                    );

                } else if (action.equals("remove")) {

                    suggestions.addAll(
                            plugin.getDatabaseManager()
                                    .getCommands(group.getName())
                    );
                }

            } catch (SQLException exception) {

                plugin.getLogger().severe(
                        "Could not load command suggestions from database: "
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
