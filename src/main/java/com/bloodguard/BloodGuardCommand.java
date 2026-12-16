
package com.bloodguard;

import net.luckperms.api.model.group.Group;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

public final class BloodGuardCommand
        implements CommandExecutor, TabCompleter {

    private final BloodGuardPlugin plugin;

    public BloodGuardCommand(BloodGuardPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(
            CommandSender sender,
            Command command,
            String label,
            String[] args
    ) {
        if (!sender.hasPermission("bloodguard.admin")) {
            sender.sendMessage(
                    plugin.getPrefix()
                            + plugin.getMessage("no-permission")
            );
            return true;
        }

        if (args.length == 0) {
            sendHelp(sender);
            return true;
        }

        if (args[0].equalsIgnoreCase("reload")) {
            try {
                plugin.getRankConfigManager().reload();
                plugin.reloadMessages();

                sender.sendMessage(
                        plugin.getPrefix()
                                + plugin.color(
                                "&aBloodGuard configuration reloaded!"
                        )
                );
            } catch (Exception exception) {
                sender.sendMessage(
                        plugin.getPrefix()
                                + plugin.color(
                                "&cCould not reload ranks.yml!"
                        )
                );

                plugin.getLogger().severe(
                        "Could not reload ranks.yml: "
                                + exception.getMessage()
                );
            }

            return true;
        }

        if (args.length < 2) {
            sendHelp(sender);
            return true;
        }

        String rank = args[0].toLowerCase(Locale.ROOT);
        String action = args[1].toLowerCase(Locale.ROOT);

        if (!isKnownRank(rank)) {
            sender.sendMessage(
                    plugin.getPrefix()
                            + plugin.color("&cUnknown LuckPerms rank: &f" + rank)
            );
            return true;
        }

        if (action.equals("list")) {
            List<String> commands =
                    plugin.getRankConfigManager().getCommands(rank);

            sender.sendMessage(
                    plugin.getPrefix()
                            + plugin.color("&eCommands for &f" + rank + "&e:")
            );

            if (commands.isEmpty()) {
                sender.sendMessage(
                        plugin.color("&7No commands configured.")
                );
            } else {
                for (String cmd : commands) {
                    sender.sendMessage(
                            plugin.color("&8- &a/" + cmd)
                    );
                }
            }

            return true;
        }

        if (args.length < 3) {
            sendHelp(sender);
            return true;
        }

        String commandName = normalizeCommand(args[2]);

        if (commandName.isEmpty()) {
            sender.sendMessage(
                    plugin.getPrefix()
                            + plugin.color("&cInvalid command name.")
            );
            return true;
        }

        if (action.equals("add")) {
            boolean added = plugin.getRankConfigManager()
                    .addCommand(rank, commandName);

            if (added) {
                sender.sendMessage(
                        plugin.getPrefix()
                                + plugin.color(
                                "&aAdded &f/" + commandName
                                        + " &ato rank &f" + rank
                        )
                );
            } else {
                sender.sendMessage(
                        plugin.getPrefix()
                                + plugin.color(
                                "&cCommand already exists or is invalid."
                        )
                );
            }

            return true;
        }

        if (action.equals("remove")) {
            boolean removed = plugin.getRankConfigManager()
                    .removeCommand(rank, commandName);

            if (removed) {
                sender.sendMessage(
                        plugin.getPrefix()
                                + plugin.color(
                                "&aRemoved &f/" + commandName
                                        + " &afrom rank &f" + rank
                        )
                );
            } else {
                sender.sendMessage(
                        plugin.getPrefix()
                                + plugin.color(
                                "&cCommand not found in this rank."
                        )
                );
            }

            return true;
        }

        sendHelp(sender);
        return true;
    }

    private boolean isKnownRank(String rank) {
        return plugin.getLuckPerms()
                .getGroupManager()
                .getGroup(rank) != null;
    }

    private String normalizeCommand(String input) {
        if (input == null) {
            return "";
        }

        String value = input.trim().toLowerCase(Locale.ROOT);

        while (value.startsWith("/")) {
            value = value.substring(1);
        }

        if (!value.matches("[a-z0-9_.:-]+")) {
            return "";
        }

        return value;
    }

    private void sendHelp(CommandSender sender) {
        sender.sendMessage(plugin.color("&8&m----------------------------"));
        sender.sendMessage(plugin.color("&c&lBLOOD-GUARD &7Commands"));
        sender.sendMessage(plugin.color("&e/bloodguard <rank> add <command>"));
        sender.sendMessage(plugin.color("&e/bloodguard <rank> remove <command>"));
        sender.sendMessage(plugin.color("&e/bloodguard <rank> list"));
        sender.sendMessage(plugin.color("&e/bloodguard reload"));
        sender.sendMessage(plugin.color("&8&m----------------------------"));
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

        if (args.length == 1) {
            List<String> suggestions = new ArrayList<>();
            suggestions.add("reload");

            for (Group group : plugin.getLuckPerms()
                    .getGroupManager().getLoadedGroups()) {
                suggestions.add(group.getName());
            }

            return filter(suggestions, args[0]);
        }

        if (args.length == 2 && !args[0].equalsIgnoreCase("reload")) {
            return filter(
                    List.of("add", "remove", "list"),
                    args[1]
            );
        }

        if (args.length == 3) {
            String rank = args[0].toLowerCase(Locale.ROOT);
            String action = args[1].toLowerCase(Locale.ROOT);

            if (action.equals("remove") || action.equals("list")) {
                return filter(
                        plugin.getRankConfigManager().getCommands(rank),
                        args[2]
                );
            }

            if (action.equals("add")) {
                return filter(
                        plugin.getRankConfigManager().getCommands(rank),
                        args[2]
                );
            }
        }

        return Collections.emptyList();
    }

    private List<String> filter(List<String> values, String input) {
        String lower = input.toLowerCase(Locale.ROOT);

        return values.stream()
                .filter(value -> value.toLowerCase(Locale.ROOT)
                        .startsWith(lower))
                .distinct()
                .sorted(String.CASE_INSENSITIVE_ORDER)
                .collect(Collectors.toList());
    }
}
