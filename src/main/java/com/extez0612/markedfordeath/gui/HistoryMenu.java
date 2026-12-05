package com.extez0612.markedfordeath.gui;

import com.extez0612.markedfordeath.MarkedForDeath;
import com.extez0612.markedfordeath.history.MatchRecord;
import com.extez0612.markedfordeath.history.StatsManager;
import com.extez0612.markedfordeath.managers.LangManager;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * /mfdhistory menüsü. Tek bir pencere iki görünüm arasında yerinde yeniden
 * çizilir (pencere kapanıp açılmaz — hızlı, titremesiz):
 *
 *   LİSTE  : her maç = runner'ın kafası, sayfalı
 *   DETAY  : başlangıç/bitiş saat kafaları, görev, sonuç, runner/imposter/koruyucu kafaları
 *   OYUNCU : oyuncu başına istatistikler (kafalar), yöneticiler için sıfırlama
 *
 * Tüm yazılar menüyü açan oyuncunun istemci dilindedir.
 */
public final class HistoryMenu implements ClickableMenu {

    public static final int SIZE     = 54;
    private static final int PER_PAGE = 45;

    // Liste alt çubuğu
    private static final int SLOT_PREV    = 45;
    /** Alt çubuğun orta butonları, sayıya göre ortalanır: 1 → 49 | 2 → 48,50 | 3 → 47,49,51. */
    private static final int[][] CENTER_SLOTS = {{}, {49}, {48, 50}, {47, 49, 51}};
    private static final int SLOT_NEXT    = 53;

    // Detay yerleşimi
    private static final int SLOT_START     = 10;
    private static final int SLOT_END       = 12;
    private static final int SLOT_TASK      = 14;
    private static final int SLOT_RESULT    = 16;
    private static final int SLOT_RUNNER    = 20;
    private static final int SLOT_IMPOSTER  = 22;
    private static final int SLOT_GUARDIANS = 24;
    private static final int[] GUARDIAN_SLOTS = {28, 29, 30, 31, 32, 33, 34, 37, 38, 39, 40, 41, 42, 43};
    private static final int SLOT_BACK      = 49;

    private final MarkedForDeath plugin;
    private final LangManager lang;
    private final HeadFactory heads;
    private final Inventory inventory;
    private final DateTimeFormatter timeFmt;
    private final DateTimeFormatter dateFmt;

    private final Player viewer;
    private final boolean admin;

    private int page = 0;
    private int statsPage = 0;
    /** null → liste veya oyuncu görünümü. */
    private MatchRecord detail = null;
    private boolean playersView = false;
    /** Oyuncu görünümündeki sıralı liste (tıklanan slotu oyuncuya eşlemek için). */
    private List<StatsManager.Stats> shownStats = new ArrayList<>();
    /** Orta butonların o anki slotları (-1 = yok). Yetkiye göre değiştiği için sabit değil. */
    private int slotPlayers = -1, slotStats = -1, slotClear = -1, slotStatsBack = -1, slotResetAll = -1;

    private HistoryMenu(MarkedForDeath plugin, Player viewer) {
        this.plugin = plugin;
        this.viewer = viewer;
        this.admin = viewer.hasPermission(HistoryActions.ADMIN);
        this.lang = plugin.getLangManager();
        this.heads = plugin.getHeadFactory();
        this.inventory = Bukkit.createInventory(this, SIZE, lang.getRaw(viewer, "history.title"));
        this.timeFmt = formatter("history.time-format", "HH:mm:ss");
        this.dateFmt = formatter("history.date-format", "dd.MM.yyyy");
    }

    public static void open(MarkedForDeath plugin, Player player) {
        HistoryMenu menu = new HistoryMenu(plugin, player);
        menu.renderList();
        player.openInventory(menu.inventory);
    }

    /** Doğrudan oyuncu istatistikleri görünümüyle açar. */
    public static void openStats(MarkedForDeath plugin, Player player) {
        HistoryMenu menu = new HistoryMenu(plugin, player);
        menu.playersView = true;
        menu.renderPlayers();
        player.openInventory(menu.inventory);
    }

    @Override
    public Inventory getInventory() { return inventory; }

    // ── Tıklama ─────────────────────────────────────────────────────────────

    @Override
    public void handleClick(Player player, int slot) {
        if (detail != null) {
            if (slot == SLOT_BACK) {
                detail = null;
                renderList();
                click(player);
            }
            return;
        }
        if (playersView) {
            handlePlayersClick(player, slot);
            return;
        }

        List<MatchRecord> matches = plugin.getHistoryManager().getMatches();
        if (slot == SLOT_PREV && page > 0) {
            page--;
            renderList();
            click(player);
        } else if (slot == SLOT_NEXT && (page + 1) * PER_PAGE < matches.size()) {
            page++;
            renderList();
            click(player);
        } else if (slot == slotPlayers && slotPlayers >= 0 && plugin.getStatsManager().isEnabled()) {
            playersView = true;
            renderPlayers();
            click(player);
        } else if (slot == slotClear && slotClear >= 0 && admin) {
            // Başka bir pencere açmak tıklama event'i içinde yapılmaz.
            Bukkit.getScheduler().runTask(plugin, () -> HistoryActions.clearHistory(plugin, player, true));
        } else if (slot >= 0 && slot < PER_PAGE) {
            int index = page * PER_PAGE + slot;
            if (index < matches.size()) {
                detail = matches.get(index);
                renderDetail();
                click(player);
            }
        }
    }

    private void handlePlayersClick(Player player, int slot) {
        if (slot == slotStatsBack) {
            playersView = false;
            renderList();
            click(player);
        } else if (slot == SLOT_PREV && statsPage > 0) {
            statsPage--;
            renderPlayers();
            click(player);
        } else if (slot == SLOT_NEXT && (statsPage + 1) * PER_PAGE < shownStats.size()) {
            statsPage++;
            renderPlayers();
            click(player);
        } else if (slot == slotResetAll && slotResetAll >= 0 && admin) {
            Bukkit.getScheduler().runTask(plugin, () -> HistoryActions.resetStats(plugin, player, null, true));
        } else if (slot >= 0 && slot < PER_PAGE && admin) {
            int index = statsPage * PER_PAGE + slot;
            if (index < shownStats.size()) {
                UUID target = shownStats.get(index).uuid;
                Bukkit.getScheduler().runTask(plugin, () -> HistoryActions.resetStats(plugin, player, target, true));
            }
        }
    }

    private void click(Player p) {
        try {
            p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.2f);
        } catch (Throwable ignored) {}
    }

    // ── Liste görünümü ──────────────────────────────────────────────────────

    private void renderList() {
        inventory.clear();
        List<MatchRecord> matches = plugin.getHistoryManager().getMatches();
        int pages = Math.max(1, (matches.size() + PER_PAGE - 1) / PER_PAGE);
        if (page >= pages) page = pages - 1;

        int start = page * PER_PAGE;
        for (int i = 0; i < PER_PAGE && start + i < matches.size(); i++) {
            inventory.setItem(i, matchItem(matches.get(start + i)));
        }

        if (matches.isEmpty()) {
            inventory.setItem(22, heads.item(Material.PAPER,
                    lang.getRaw(viewer, "history.empty-name"), lang.getRawList(viewer, "history.empty-lore")));
        }

        ItemStack bar = filler(Material.BLACK_STAINED_GLASS_PANE);
        for (int s = PER_PAGE; s < SIZE; s++) inventory.setItem(s, bar);

        String pageText = (page + 1) + "/" + pages;
        if (page > 0) {
            inventory.setItem(SLOT_PREV, heads.item(Material.ARROW, lang.getRaw(viewer, "history.prev"),
                    lang.getRawList(viewer, "history.page-lore", "{page}", pageText)));
        }
        if (page + 1 < pages) {
            inventory.setItem(SLOT_NEXT, heads.item(Material.ARROW, lang.getRaw(viewer, "history.next"),
                    lang.getRawList(viewer, "history.page-lore", "{page}", pageText)));
        }
        // Orta butonlar: oyuncu istatistikleri | genel istatistik | (admin) geçmişi temizle.
        // Hangileri görünürse görünsün ortada simetrik dururlar.
        boolean showPlayers = plugin.getStatsManager().isEnabled();
        boolean showClear   = admin && !matches.isEmpty();
        int[] slots = CENTER_SLOTS[1 + (showPlayers ? 1 : 0) + (showClear ? 1 : 0)];
        int i = 0;
        slotPlayers = showPlayers ? slots[i++] : -1;
        slotStats   = slots[i++];
        slotClear   = showClear ? slots[i] : -1;

        if (slotPlayers >= 0) {
            inventory.setItem(slotPlayers, heads.playerHead(viewer.getUniqueId(), viewer.getName(),
                    lang.getRaw(viewer, "history.players-name"), lang.getRawList(viewer, "history.players-lore")));
        }
        inventory.setItem(slotStats, statsItem(matches, pageText));
        if (slotClear >= 0) {
            inventory.setItem(slotClear, heads.item(Material.TNT, lang.getRaw(viewer, "history.clear-name"),
                    lang.getRawList(viewer, "history.clear-lore", "{count}", String.valueOf(matches.size()))));
        }
    }

    // ── Oyuncu istatistikleri görünümü ──────────────────────────────────────

    private void renderPlayers() {
        inventory.clear();
        shownStats = plugin.getStatsManager().sorted();
        int pages = Math.max(1, (shownStats.size() + PER_PAGE - 1) / PER_PAGE);
        if (statsPage >= pages) statsPage = pages - 1;

        int start = statsPage * PER_PAGE;
        for (int i = 0; i < PER_PAGE && start + i < shownStats.size(); i++) {
            inventory.setItem(i, playerStatsItem(shownStats.get(start + i), start + i + 1));
        }
        if (shownStats.isEmpty()) {
            inventory.setItem(22, heads.item(Material.PAPER,
                    lang.getRaw(viewer, "stats.empty-name"), lang.getRawList(viewer, "stats.empty-lore")));
        }

        ItemStack bar = filler(Material.BLACK_STAINED_GLASS_PANE);
        for (int s = PER_PAGE; s < SIZE; s++) inventory.setItem(s, bar);

        String pageText = (statsPage + 1) + "/" + pages;
        if (statsPage > 0) {
            inventory.setItem(SLOT_PREV, heads.item(Material.ARROW, lang.getRaw(viewer, "history.prev"),
                    lang.getRawList(viewer, "history.page-lore", "{page}", pageText)));
        }
        if (statsPage + 1 < pages) {
            inventory.setItem(SLOT_NEXT, heads.item(Material.ARROW, lang.getRaw(viewer, "history.next"),
                    lang.getRawList(viewer, "history.page-lore", "{page}", pageText)));
        }
        // Orta butonlar: geri | (admin) tümünü sıfırla — ortada simetrik.
        boolean showReset = admin && !shownStats.isEmpty();
        int[] slots = CENTER_SLOTS[showReset ? 2 : 1];
        slotStatsBack = slots[0];
        slotResetAll  = showReset ? slots[1] : -1;

        inventory.setItem(slotStatsBack, heads.item(Material.ARROW, lang.getRaw(viewer, "history.back"),
                lang.getRawList(viewer, "history.back-lore")));
        if (slotResetAll >= 0) {
            inventory.setItem(slotResetAll, heads.item(Material.TNT, lang.getRaw(viewer, "stats.reset-all-name"),
                    lang.getRawList(viewer, "stats.reset-all-lore")));
        }
    }

    private ItemStack playerStatsItem(StatsManager.Stats s, int rank) {
        List<String> lore = lang.getRawList(viewer, "stats.player-lore",
                "{played}", String.valueOf(s.played),
                "{wins}", String.valueOf(s.wins),
                "{losses}", String.valueOf(s.losses()),
                "{rate}", percent(s.wins, s.played),
                "{runner_played}", String.valueOf(s.runnerPlayed),
                "{runner_wins}", String.valueOf(s.runnerWins),
                "{imposter_played}", String.valueOf(s.imposterPlayed),
                "{imposter_wins}", String.valueOf(s.imposterWins),
                "{guardian_played}", String.valueOf(s.guardianPlayed),
                "{guardian_wins}", String.valueOf(s.guardianWins),
                "{last}", s.lastPlayed > 0 ? date(s.lastPlayed) + " " + time(s.lastPlayed) : lang.getRaw(viewer, "history.none"));
        if (admin) lore.addAll(lang.getRawList(viewer, "stats.reset-hint"));
        return heads.playerHead(s.uuid, s.name,
                lang.getRaw(viewer, "stats.player-name", "{player}", s.name, "{rank}", String.valueOf(rank)), lore);
    }

    private ItemStack matchItem(MatchRecord m) {
        MatchRecord.PlayerRef face = m.runner;   // her maç runner'ın kafasıyla gösterilir
        String name = lang.getRaw(viewer, "history.match-name",
                "{result}", resultShort(m.result),
                "{date}", date(m.startMillis),
                "{start}", time(m.startMillis));
        List<String> lore = lang.getRawList(viewer, "history.match-lore",
                "{date}", date(m.startMillis),
                "{start}", time(m.startMillis),
                "{end}", time(m.endMillis),
                "{duration}", duration(m.durationSeconds()),
                "{runner}", m.runner.name,
                "{imposter}", m.imposter != null ? m.imposter.name : lang.getRaw(viewer, "history.none"),
                "{task}", taskName(m.taskKey));
        return heads.playerHead(face.uuid, face.name, name, lore);
    }

    private ItemStack statsItem(List<MatchRecord> matches, String pageText) {
        int total = 0, runnerWins = 0, guardianWins = 0;
        for (MatchRecord m : matches) {
            if (m.result == MatchRecord.Result.STOPPED) continue;
            total++;
            if (m.result.runnerWon) runnerWins++; else guardianWins++;
        }
        return heads.item(Material.BOOK, lang.getRaw(viewer, "history.stats-name"),
                lang.getRawList(viewer, "history.stats-lore",
                        "{total}", String.valueOf(total),
                        "{runner_wins}", String.valueOf(runnerWins),
                        "{runner_rate}", percent(runnerWins, total),
                        "{guardian_wins}", String.valueOf(guardianWins),
                        "{guardian_rate}", percent(guardianWins, total),
                        "{page}", pageText));
    }

    // ── Detay görünümü ─────────────────────────────────────────────────────

    private void renderDetail() {
        MatchRecord m = detail;
        inventory.clear();

        ItemStack glass = filler(Material.GRAY_STAINED_GLASS_PANE);
        for (int s = 0; s < SIZE; s++) inventory.setItem(s, glass);
        ItemStack bar = filler(Material.BLACK_STAINED_GLASS_PANE);
        for (int s = PER_PAGE; s < SIZE; s++) inventory.setItem(s, bar);

        // Saatler (özel saat kafası)
        inventory.setItem(SLOT_START, heads.clock(
                lang.getRaw(viewer, "history.start-name", "{time}", time(m.startMillis)),
                lang.getRawList(viewer, "history.start-lore", "{date}", date(m.startMillis))));
        inventory.setItem(SLOT_END, heads.clock(
                lang.getRaw(viewer, "history.end-name", "{time}", time(m.endMillis)),
                lang.getRawList(viewer, "history.end-lore", "{date}", date(m.endMillis),
                        "{duration}", duration(m.durationSeconds()))));

        // Görev ve sonuç
        inventory.setItem(SLOT_TASK, heads.item(com.extez0612.markedfordeath.managers.TaskManager.icon(m.taskKey), Material.PAPER,
                lang.getRaw(viewer, "history.task-name", "{task}", taskName(m.taskKey)),
                lang.getRawList(viewer, "history.task-lore")));
        inventory.setItem(SLOT_RESULT, heads.item(resultIcon(m.result), Material.PAPER,
                lang.getRaw(viewer, "history.result-name", "{result}", resultShort(m.result)),
                lang.getRawList(viewer, "history.result-lore",
                        "{reason}", lang.getRaw(viewer, "history.reason." + key(m.result)))));

        // Roller
        inventory.setItem(SLOT_RUNNER, heads.playerHead(m.runner.uuid, m.runner.name,
                lang.getRaw(viewer, "history.runner-name", "{player}", m.runner.name),
                lang.getRawList(viewer, "history.runner-lore")));

        if (m.imposter != null) {
            inventory.setItem(SLOT_IMPOSTER, heads.playerHead(m.imposter.uuid, m.imposter.name,
                    lang.getRaw(viewer, "history.imposter-name", "{player}", m.imposter.name),
                    lang.getRawList(viewer, "history.imposter-lore")));
        } else {
            inventory.setItem(SLOT_IMPOSTER, heads.item(Material.BARRIER,
                    lang.getRaw(viewer, "history.imposter-none"), lang.getRawList(viewer, "history.imposter-none-lore")));
        }

        inventory.setItem(SLOT_GUARDIANS, guardiansItem(m));

        for (int i = 0; i < m.guardians.size() && i < GUARDIAN_SLOTS.length; i++) {
            MatchRecord.PlayerRef g = m.guardians.get(i);
            inventory.setItem(GUARDIAN_SLOTS[i], heads.playerHead(g.uuid, g.name,
                    lang.getRaw(viewer, "history.guardian-name", "{player}", g.name),
                    lang.getRawList(viewer, "history.guardian-lore")));
        }

        inventory.setItem(SLOT_BACK, heads.item(Material.ARROW, lang.getRaw(viewer, "history.back"),
                lang.getRawList(viewer, "history.back-lore")));
    }

    private ItemStack guardiansItem(MatchRecord m) {
        List<String> names = new ArrayList<>();
        for (MatchRecord.PlayerRef g : m.guardians) names.add(g.name);
        String joined = names.isEmpty() ? lang.getRaw(viewer, "history.none") : shortList(names, 4);
        return heads.item(Material.SHIELD,
                lang.getRaw(viewer, "history.guardians-name", "{players}", joined, "{count}", String.valueOf(names.size())),
                lang.getRawList(viewer, "history.guardians-lore", "{count}", String.valueOf(names.size())));
    }

    // ── Yardımcılar ────────────────────────────────────────────────────────

    private ItemStack filler(Material m) {
        return HeadFactory.decorate(new ItemStack(m), " ", null);
    }

    private String shortList(List<String> names, int max) {
        if (names.size() <= max) return String.join(", ", names);
        return String.join(", ", names.subList(0, max)) + " +" + (names.size() - max);
    }

    private String taskName(String key) {
        return lang.getRaw(viewer, "tasks." + key);
    }

    private String resultShort(MatchRecord.Result r) {
        return lang.getRaw(viewer, "history.result." + key(r));
    }

    private static String key(MatchRecord.Result r) {
        return r.name().toLowerCase(java.util.Locale.ROOT).replace('_', '-');
    }

    private static String resultIcon(MatchRecord.Result r) {
        switch (r) {
            case RUNNER_TASK:   return "TOTEM_OF_UNDYING";
            case GUARDIAN_KILL: return "IRON_SWORD";
            case WRONG_DEATH:   return "SKELETON_SKULL";
            case TIME_UP:       return "CLOCK";
            case RUNNER_LEFT:   return "OAK_DOOR";
            default:            return "BARRIER";
        }
    }

    private String time(long millis)  { return timeFmt.format(Instant.ofEpochMilli(millis)); }
    private String date(long millis)  { return dateFmt.format(Instant.ofEpochMilli(millis)); }

    private static String duration(long seconds) {
        return (seconds / 60) + ":" + String.format("%02d", seconds % 60);
    }

    private static String percent(int part, int total) {
        return total == 0 ? "0%" : Math.round(part * 100.0 / total) + "%";
    }

    private DateTimeFormatter formatter(String path, String def) {
        String pattern = plugin.getConfig().getString(path, def);
        try {
            return DateTimeFormatter.ofPattern(pattern).withZone(ZoneId.systemDefault());
        } catch (IllegalArgumentException e) {
            return DateTimeFormatter.ofPattern(def).withZone(ZoneId.systemDefault());
        }
    }
}
