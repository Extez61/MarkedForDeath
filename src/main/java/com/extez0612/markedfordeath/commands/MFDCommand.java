package com.extez0612.markedfordeath.commands;

import com.extez0612.markedfordeath.MarkedForDeath;
import com.extez0612.markedfordeath.gui.HistoryActions;
import com.extez0612.markedfordeath.gui.HistoryMenu;
import com.extez0612.markedfordeath.gui.MenuLock;
import com.extez0612.markedfordeath.gui.RunnerSelectMenu;
import com.extez0612.markedfordeath.gui.TaskSelectMenu;
import com.extez0612.markedfordeath.managers.TaskManager;
import com.extez0612.markedfordeath.history.StatsManager;
import com.extez0612.markedfordeath.utils.ViaHook;
import org.bukkit.Bukkit;
import org.bukkit.command.*;
import org.bukkit.entity.Player;

import java.util.*;

public class MFDCommand implements CommandExecutor, TabCompleter {

    private final MarkedForDeath plugin;

    public MFDCommand(MarkedForDeath plugin) { this.plugin = plugin; }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd,
                             String label, String[] args) {
        if (args.length == 0) {
            if (!sender.hasPermission("markedfordeath.admin")) {
                sender.sendMessage(plugin.getLangManager().get(sender, "commands.no-permission"));
                return true;
            }
            sender.sendMessage(plugin.getLangManager().get(sender, "commands.usage-mfd"));
            return true;
        }

        String sub = args[0].toLowerCase(Locale.ROOT);

        // ── Kit editing subcommands: their own permission (markedfordeath.kitedit) ─
        if (sub.equals("kitedit")) {
            if (!sender.hasPermission("markedfordeath.kitedit")) {
                sender.sendMessage(plugin.getLangManager().get(sender, "commands.no-permission"));
                return true;
            }
            return plugin.getKitEditCommand().onCommand(sender, cmd, "kitedit", tail(args));
        }

        if (sub.equals("kiteditgui")) {
            if (!sender.hasPermission("markedfordeath.kitedit")) {
                sender.sendMessage(plugin.getLangManager().get(sender, "commands.no-permission"));
                return true;
            }
            return plugin.getKitEditGUICommand().onCommand(sender, cmd, "kiteditgui", tail(args));
        }

        if (sub.equals("historyclear")) {
            HistoryActions.clearHistory(plugin, sender, false);
            return true;
        }

        if (sub.equals("stats")) {
            if (!(sender instanceof Player)) {
                plugin.getLangManager().send(sender, "commands.player-only");
            } else if (!sender.hasPermission(HistoryCommand.PERMISSION)) {
                plugin.getLangManager().send(sender, "commands.no-permission");
            } else if (!plugin.getStatsManager().isEnabled()) {
                plugin.getLangManager().send(sender, "commands.stats-disabled");
            } else {
                HistoryMenu.openStats(plugin, (Player) sender);
            }
            return true;
        }

        if (sub.equals("statsreset")) {
            if (!sender.hasPermission(HistoryActions.ADMIN)) {
                plugin.getLangManager().send(sender, "commands.no-permission");
                return true;
            }
            if (args.length < 2) {
                plugin.getLangManager().send(sender, "commands.usage-statsreset");
                return true;
            }
            if (args[1].equalsIgnoreCase("all")) {
                HistoryActions.resetStats(plugin, sender, null, false);
                return true;
            }
            StatsManager.Stats st = plugin.getStatsManager().findByName(args[1]);
            if (st == null) {
                plugin.getLangManager().send(sender, "commands.stats-not-found", "{player}", args[1]);
                return true;
            }
            HistoryActions.resetStats(plugin, sender, st.uuid, false);
            return true;
        }

        if (sub.equals("history")) {
            return new HistoryCommand(plugin).onCommand(sender, cmd, "mfdhistory", tail(args));
        }

        // ── Everything else is an admin subcommand ──────────────────────────
        if (!sender.hasPermission("markedfordeath.admin")) {
            sender.sendMessage(plugin.getLangManager().get(sender, "commands.no-permission"));
            return true;
        }

        switch (sub) {

            case "start":
                if (!(sender instanceof Player)) {
                    sender.sendMessage(plugin.getLangManager().get(sender, "commands.player-only"));
                    return true;
                }
                plugin.getGameManager().startGame((Player) sender);
                break;

            case "stop":
                if (!plugin.getGameManager().isActive()
                        && !plugin.getGameManager().isEnding()) {
                    sender.sendMessage(plugin.getLangManager().get(sender, "game.not-running"));
                    return true;
                }
                plugin.getGameManager().forceStop();
                sender.sendMessage(plugin.getLangManager().get(sender, "game.stopped"));
                break;

            case "reload":
                plugin.reloadPlugin();
                plugin.getLangManager().success(sender, "commands.reload");
                break;

            case "help":
                sender.sendMessage(plugin.getLangManager().get(sender, "commands.help-header"));
                sender.sendMessage(plugin.getLangManager().get(sender, "commands.help-start"));
                sender.sendMessage(plugin.getLangManager().get(sender, "commands.help-stop"));
                sender.sendMessage(plugin.getLangManager().get(sender, "commands.help-selectrunner"));
                sender.sendMessage(plugin.getLangManager().get(sender, "commands.help-reload"));
                sender.sendMessage(plugin.getLangManager().get(sender, "commands.help-kitedit"));
                sender.sendMessage(plugin.getLangManager().get(sender, "commands.help-kiteditgui"));
                sender.sendMessage(plugin.getLangManager().get(sender, "commands.help-history"));
                sender.sendMessage(plugin.getLangManager().get(sender, "commands.help-selectrunnergui"));
                sender.sendMessage(plugin.getLangManager().get(sender, "commands.help-selecttask"));
                sender.sendMessage(plugin.getLangManager().get(sender, "commands.help-selecttaskgui"));
                sender.sendMessage(plugin.getLangManager().get(sender, "commands.help-stats"));
                sender.sendMessage(plugin.getLangManager().get(sender, "commands.help-historyclear"));
                sender.sendMessage(plugin.getLangManager().get(sender, "commands.help-statsreset"));
                sender.sendMessage(plugin.getLangManager().get(sender, "commands.help-versions"));
                break;

            case "selecttaskgui":
                if (!(sender instanceof Player)) {
                    plugin.getLangManager().send(sender, "commands.player-only");
                    return true;
                }
                TaskSelectMenu.open(plugin, (Player) sender);
                break;

            case "selecttask":
                if (lockedBy(sender, TaskSelectMenu.LOCK)) return true;
                selectTask(sender, args);
                break;

            case "selectrunnergui":
                if (!(sender instanceof Player)) {
                    plugin.getLangManager().send(sender, "commands.player-only");
                    return true;
                }
                RunnerSelectMenu.open(plugin, (Player) sender);
                break;

            case "versions":
                sendVersions(sender);
                break;

            case "selectrunner":
                if (lockedBy(sender, RunnerSelectMenu.LOCK)) return true;
                if (args.length < 2) {
                    sender.sendMessage(plugin.getLangManager().get(sender, "commands.usage-mfd"));
                    return true;
                }
                Player target = Bukkit.getPlayer(args[1]);
                if (target == null) {
                    sender.sendMessage(plugin.getLangManager().get(sender, 
                            "commands.player-not-found",
                            "{player}", args[1]));
                    return true;
                }
                plugin.getGameManager().setRunner(sender, target);
                break;

            default:
                sender.sendMessage(plugin.getLangManager().get(sender, "commands.usage-mfd"));
        }
        return true;
    }

    /** Menüyü şu an başka bir yönetici kullanıyorsa uyarır (seçimler birbirini bozmasın). */
    private boolean lockedBy(CommandSender sender, String lock) {
        if (!(sender instanceof Player)) return false;
        String busy = MenuLock.busyBy(lock, (Player) sender);
        if (busy == null) return false;
        plugin.getLangManager().send(sender, "commands.menu-busy", "{player}", busy);
        return true;
    }

    /** /mfd selecttask <görev|random> — sonraki maçın görevi (tek seferlik). */
    private void selectTask(CommandSender sender, String[] args) {
        com.extez0612.markedfordeath.managers.LangManager lang = plugin.getLangManager();
        if (args.length < 2) {
            String next = plugin.getGameManager().getNextTaskKey();
            lang.send(sender, "commands.task-current", "{task}",
                    next != null ? lang.getRaw(sender, "tasks." + next) + " (" + TaskManager.commandId(next) + ")"
                                 : lang.getRaw(sender, "commands.task-random"));
            lang.send(sender, "commands.usage-selecttask");
            return;
        }
        String input = args[1];
        if (input.equalsIgnoreCase("random")) {
            plugin.getGameManager().setNextTaskKey(null);
            lang.success(sender, "commands.task-selection-cleared");
            return;
        }
        String key = TaskManager.resolve(input);
        if (key == null) {
            lang.send(sender, "commands.task-not-found", "{task}", input);
            return;
        }
        plugin.getGameManager().setNextTaskKey(key);
        lang.success(sender, "commands.task-selected", "{task}", lang.getRaw(sender, "tasks." + key));
    }

    /** Çevrimiçi oyuncuların istemci sürümleri (ViaVersion varsa). */
    private void sendVersions(CommandSender sender) {
        com.extez0612.markedfordeath.managers.LangManager lang = plugin.getLangManager();
        if (!ViaHook.isEnabled()) {
            sender.sendMessage(lang.get(sender, "commands.versions-no-via"));
            return;
        }
        sender.sendMessage(lang.get(sender, "commands.versions-header",
                "{server}", ViaHook.versionName(ViaHook.getServerProtocol())));
        for (Player p : Bukkit.getOnlinePlayers()) {
            String key = ViaHook.isOlderThanServer(p) ? "commands.versions-line-old" : "commands.versions-line";
            sender.sendMessage(lang.getRaw(sender, key, "{player}", p.getName(), "{version}", ViaHook.versionName(p)));
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd,
                                      String alias, String[] args) {
        List<String> list = new ArrayList<>();

        if (args.length == 1) {
            String q = args[0].toLowerCase(Locale.ROOT);
            if (sender.hasPermission("markedfordeath.admin")) {
                list.addAll(Arrays.asList(
                        "start", "stop", "reload", "help", "selectrunner", "versions",
                        "historyclear", "statsreset", "selecttask", "selecttaskgui", "selectrunnergui"));
            }
            if (sender.hasPermission("markedfordeath.kitedit")) {
                list.addAll(Arrays.asList("kitedit", "kiteditgui"));
            }
            if (sender.hasPermission(HistoryCommand.PERMISSION)) {
                list.add("history");
                list.add("stats");
            }
            list.removeIf(s -> !s.startsWith(q));
            return list;
        }

        if (args.length >= 2 && args[0].equalsIgnoreCase("kitedit")
                && sender.hasPermission("markedfordeath.kitedit")) {
            return plugin.getKitEditCommand().onTabComplete(sender, cmd, alias, tail(args));
        }

        if (args.length == 2 && args[0].equalsIgnoreCase("selecttask")
                && sender.hasPermission("markedfordeath.admin")) {
            list.add("random");
            list.addAll(TaskManager.commandIds());
            String q = args[1].toLowerCase(Locale.ROOT);
            list.removeIf(s -> !s.startsWith(q));
            return list;
        }

        if (args.length == 2 && args[0].equalsIgnoreCase("statsreset")
                && sender.hasPermission(HistoryActions.ADMIN)) {
            list.add("all");
            list.addAll(plugin.getStatsManager().names());
            String q = args[1].toLowerCase(Locale.ROOT);
            list.removeIf(s -> !s.toLowerCase(Locale.ROOT).startsWith(q));
            return list;
        }

        if (args.length == 2 && args[0].equalsIgnoreCase("selectrunner")
                && sender.hasPermission("markedfordeath.admin")) {
            for (Player p : Bukkit.getOnlinePlayers()) list.add(p.getName());
            String q = args[1].toLowerCase(Locale.ROOT);
            list.removeIf(s -> !s.toLowerCase(Locale.ROOT).startsWith(q));
            return list;
        }

        return Collections.emptyList();
    }

    private String[] tail(String[] args) {
        return Arrays.copyOfRange(args, 1, args.length);
    }
}