
package com.bloodguard;

import net.luckperms.api.model.group.Group;

import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class BloodGuardCommand implements CommandExecutor, TabCompleter {

    private final BloodGuardPlugin plugin;

    public BloodGuardCommand(BloodGuardPlugin plugin) {
        this.plugin = plugin;
    }

    private String color(String message) {
        return ChatColor.translateAlternateColorCodes('&', message);
    }

    private String getPrefix() {
        String prefix = plugin.getConfig().getString(
                "settings.prefix",
                "&c&lBLOOD &4&lGUARD &8»"
        );

        return color(prefix) + " &f";
    }

    private void send(CommandSender sender, String message) {
        sender.sendMessage(getPrefix() + color(message));
    }

    @Override
    public boolean onCommand(
            CommandSender sender,
            Command command,
            String label,
            String[] args
    ) {
        if (!sender.hasPermission("bloodguard.admin")) {
            send(sender, "&cYou do not have permission.");
            return true;
        }

        if (args.length == 1 && args[0].equalsIgnoreCase("reload")) {
            plugin.reloadConfig();
            send(sender, "&aConfiguration reloaded successfully!");
            return true;
        }

        if (args.length < 2) {
            send(sender, "&eUsage: /bloodguard <rank> <add/remove/list>");
            send(sender, "&eUsage: /bloodguard reload");
            return true;
        }

        String rankName = args[0];

        Group group = plugin.getLuckPerms()
                .getGroupManager()
                .getGroup(rankName);

        if (group == null) {
            send(sender, "&cLuckPerms group not found: &f" + rankName);
            return true;
        }

        String rank = group.getName();
        String action = args[1].toLowerCase();

        String path = "ranks." + rank + ".permissions";

        List<String> permissions =
                new ArrayList<>(plugin.getConfig().getStringList(path));

        switch (action) {

            case "add":
                if (args.length < 3) {
                    send(sender, "&cUsage: /bloodguard " + rank + " add <permission>");
                    return true;
                }

                String permissionToAdd = args[2].toLowerCase();

                if (permissions.contains(permissionToAdd)) {
                    send(sender, "&ePermission already exists.");
                    return true;
                }

                permissions.add(permissionToAdd);
                plugin.getConfig().set(path, permissions);
                plugin.saveConfig();

                send(sender, "&aAdded permission &f" + permissionToAdd);
                send(sender, "&ato rank &e" + rank);
                break;

            case "remove":
                if (args.length < 3) {
                    send(sender, "&cUsage: /bloodguard " + rank + " remove <permission>");
                    return true;
                }

                String permissionToRemove = args[2].toLowerCase();

                if (!permissions.remove(permissionToRemove)) {
                    send(sender, "&cPermission not found in this rank.");
                    return true;
                }

                plugin.getConfig().set(path, permissions);
                plugin.saveConfig();

                send(sender, "&aRemoved permission &f" + permissionToRemove);
                send(sender, "&afrom rank &e" + rank);
                break;

            case "list":
                send(sender, "&6Permissions for rank: &e" + rank);

                if (permissions.isEmpty()) {
                    send(sender, "&cNo permissions configured.");
                } else {
                    for (String permission : permissions) {
                        send(sender, "&8- &f" + permission);
                    }
                }
                break;

            default:
                send(sender, "&cUnknown action. Use add, remove or list.");
                break;
        }

        return true;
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
            suggestions.add("add");
            suggestions.add("remove");
            suggestions.add("list");
        }

        String input = args[args.length - 1].toLowerCase();

        suggestions.removeIf(
                suggestion -> !suggestion.toLowerCase().startsWith(input)
        );

        return suggestions;
    }
}
