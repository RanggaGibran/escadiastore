package com.escadia.storebridge.command;

import com.escadia.storebridge.config.ConfigManager;
import com.escadia.storebridge.state.StateStore;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;

public class EscadiaCommand implements CommandExecutor {
    private final ConfigManager config;
    private final StateStore state;

    public EscadiaCommand(ConfigManager config, StateStore state) { this.config = config; this.state = state; }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length >= 1 && args[0].equalsIgnoreCase("check")) {
            if (!sender.hasPermission("escadiastore.admin")) { sender.sendMessage("No permission"); return true; }
            if (args.length < 2) { sender.sendMessage("Usage: /"+label+" check <username> [platform]"); return true; }
            String username = args[1];
            OfflinePlayer off = Bukkit.getOfflinePlayer(username);
            boolean joined = off.hasPlayedBefore();
            sender.sendMessage("Player " + username + " status: " + (joined?"Joined":"Never Joined"));
            return true;
        }
        sender.sendMessage("EscadiaStoreBridge v1.0.0");
        return true;
    }
}
