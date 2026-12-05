package com.extez0612.markedfordeath.gui;

import com.extez0612.markedfordeath.MarkedForDeath;
import com.extez0612.markedfordeath.history.StatsManager;
import com.extez0612.markedfordeath.managers.LangManager;
import org.bukkit.Material;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.UUID;

/** Geçmişi temizleme ve istatistik sıfırlama — onay ekranlı (oyuncu) veya doğrudan (konsol). */
public final class HistoryActions {

    public static final String ADMIN = "markedfordeath.admin";

    private HistoryActions() {}

    // ── Geçmişi temizle ────────────────────────────────────────────────────

    public static void clearHistory(MarkedForDeath plugin, CommandSender sender, boolean reopenMenu) {
        LangManager lang = plugin.getLangManager();
        if (!sender.hasPermission(ADMIN)) {
            lang.send(sender, "commands.no-permission");
            return;
        }
        if (!(sender instanceof Player)) {
            int n = plugin.getHistoryManager().clear();
            lang.success(sender, "commands.history-cleared", "{count}", String.valueOf(n));
            return;
        }
        Player p = (Player) sender;
        String count = String.valueOf(plugin.getHistoryManager().getMatches().size());
        ItemStack info = HeadFactory.decorate(new ItemStack(Material.TNT),
                lang.getRaw(p, "confirm.clear-history-info"),
                lang.getRawList(p, "confirm.clear-history-info-lore", "{count}", count));
        ConfirmMenu.open(plugin, p, lang.getRaw(p, "confirm.clear-history-title"), info,
                lang.getRaw(p, "confirm.clear-history-confirm"),
                lang.getRawList(p, "confirm.clear-history-confirm-lore", "{count}", count),
                pl -> {
                    if (!pl.hasPermission(ADMIN)) return;
                    int n = plugin.getHistoryManager().clear();
                    lang.success(pl, "commands.history-cleared", "{count}", String.valueOf(n));
                    if (reopenMenu) HistoryMenu.open(plugin, pl);
                },
                pl -> { if (reopenMenu) HistoryMenu.open(plugin, pl); });
    }

    // ── İstatistik sıfırla ────────────────────────────────────────────────

    /** @param target null → herkesin istatistikleri */
    public static void resetStats(MarkedForDeath plugin, CommandSender sender, UUID target, boolean reopenMenu) {
        LangManager lang = plugin.getLangManager();
        StatsManager stats = plugin.getStatsManager();
        if (!sender.hasPermission(ADMIN)) {
            lang.send(sender, "commands.no-permission");
            return;
        }
        StatsManager.Stats s = target != null ? stats.get(target) : null;
        if (target != null && s == null) {
            lang.send(sender, "commands.stats-not-found", "{player}", target.toString());
            return;
        }
        final String name = s != null ? s.name : null;

        if (!(sender instanceof Player)) {
            apply(plugin, sender, target, name);
            return;
        }
        Player p = (Player) sender;
        ItemStack info;
        String title, confirm;
        java.util.List<String> confirmLore;
        if (target != null) {
            info = plugin.getHeadFactory().playerHead(target, name,
                    lang.getRaw(p, "confirm.reset-stats-info", "{player}", name),
                    lang.getRawList(p, "confirm.reset-stats-info-lore", "{player}", name,
                            "{played}", String.valueOf(s.played), "{wins}", String.valueOf(s.wins)));
            title = lang.getRaw(p, "confirm.reset-stats-title");
            confirm = lang.getRaw(p, "confirm.reset-stats-confirm");
            confirmLore = lang.getRawList(p, "confirm.reset-stats-confirm-lore", "{player}", name);
        } else {
            String count = String.valueOf(stats.sorted().size());
            info = HeadFactory.decorate(new ItemStack(Material.TNT),
                    lang.getRaw(p, "confirm.reset-all-info"),
                    lang.getRawList(p, "confirm.reset-all-info-lore", "{count}", count));
            title = lang.getRaw(p, "confirm.reset-all-title");
            confirm = lang.getRaw(p, "confirm.reset-all-confirm");
            confirmLore = lang.getRawList(p, "confirm.reset-all-confirm-lore", "{count}", count);
        }
        ConfirmMenu.open(plugin, p, title, info, confirm, confirmLore,
                pl -> {
                    if (!pl.hasPermission(ADMIN)) return;
                    apply(plugin, pl, target, name);
                    if (reopenMenu) HistoryMenu.openStats(plugin, pl);
                },
                pl -> { if (reopenMenu) HistoryMenu.openStats(plugin, pl); });
    }

    private static void apply(MarkedForDeath plugin, CommandSender to, UUID target, String name) {
        LangManager lang = plugin.getLangManager();
        if (target != null) {
            plugin.getStatsManager().reset(target);
            lang.success(to, "commands.stats-reset", "{player}", name);
        } else {
            int n = plugin.getStatsManager().resetAll();
            lang.success(to, "commands.stats-reset-all", "{count}", String.valueOf(n));
        }
    }
}
