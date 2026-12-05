package com.extez0612.markedfordeath.commands;

import com.extez0612.markedfordeath.MarkedForDeath;
import com.extez0612.markedfordeath.gui.HistoryActions;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;

/** /mfdhistoryclear (ve /mfd historyclear) — sadece yönetici; oyuncuya onay ekranı açılır. */
public class HistoryClearCommand implements CommandExecutor {

    private final MarkedForDeath plugin;

    public HistoryClearCommand(MarkedForDeath plugin) { this.plugin = plugin; }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        HistoryActions.clearHistory(plugin, sender, false);
        return true;
    }
}
