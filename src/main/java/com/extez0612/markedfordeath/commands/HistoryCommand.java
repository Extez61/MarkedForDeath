package com.extez0612.markedfordeath.commands;

import com.extez0612.markedfordeath.MarkedForDeath;
import com.extez0612.markedfordeath.gui.HistoryMenu;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/** /mfdhistory (ve /mfd history) — geçmiş maçlar menüsü. */
public class HistoryCommand implements CommandExecutor {

    public static final String PERMISSION = "markedfordeath.history";

    private final MarkedForDeath plugin;

    public HistoryCommand(MarkedForDeath plugin) { this.plugin = plugin; }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(plugin.getLangManager().get(sender, "commands.player-only"));
            return true;
        }
        if (!sender.hasPermission(PERMISSION)) {
            sender.sendMessage(plugin.getLangManager().get(sender, "commands.no-permission"));
            return true;
        }
        if (!plugin.getHistoryManager().isEnabled()) {
            sender.sendMessage(plugin.getLangManager().get(sender, "commands.history-disabled"));
            return true;
        }
        HistoryMenu.open(plugin, (Player) sender);
        return true;
    }
}
