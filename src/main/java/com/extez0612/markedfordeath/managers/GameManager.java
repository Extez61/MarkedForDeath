package com.extez0612.markedfordeath.managers;

import org.bukkit.*;
import org.bukkit.command.CommandSender;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Item;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import com.extez0612.markedfordeath.MarkedForDeath;
import com.extez0612.markedfordeath.history.MatchRecord;
import com.extez0612.markedfordeath.utils.GameItems;
import com.extez0612.markedfordeath.utils.PlayerState;
import com.extez0612.markedfordeath.utils.VersionUtil;

import java.util.*;

public class GameManager {

    private final MarkedForDeath plugin;
    private final Random random = new Random();

    private boolean gameRunning     = false;
    private boolean waitingForTouch = false;
    private boolean startedByTouch  = false;
    /** endGame() çağrıldı, bitiş beklemesi (game.end-spectate-seconds) henüz yapılmadı. Bu sürede yeni oyun başlatılamaz. */
    private boolean endingGame      = false;

    private UUID runnerUUID   = null;
    private UUID imposterUUID = null;
    private final Set<UUID> allPlayerUUIDs = new LinkedHashSet<>();
    private final Set<UUID> guardianUUIDs  = new LinkedHashSet<>();

    private String currentTaskKey     = null;
    private String currentTaskDisplay = null;
    private int    timeLeft           = 0;
    private long   startTime          = 0;

    private BukkitTask timerTask     = null;
    private BukkitTask actionBarTask = null;
    private BukkitTask cleanupTask   = null;

    private final Set<UUID> spectators = new HashSet<>();

    private long lastReminderTime = 0L;

    /** /mfd start zamanı (geçmiş kaydı için). */
    private long createdAt = 0L;
    /** Maç başındaki oyuncu isimleri (çıkanların adı da kayıtta doğru görünsün). */
    private final Map<UUID, String> names = new HashMap<>();

    // ── task-visibility numaralı seçenekler ────────────────────────────────
    private static final int VISIBILITY_ONLY_RUNNER          = 1;
    private static final int VISIBILITY_RUNNER_AND_IMPOSTER  = 2;
    private static final int VISIBILITY_EVERYONE             = 3;

    // ── show-imposter-to-runner-in-chat numaralı seçenekler ────────────────
    private static final int IMPOSTER_CHAT_DISABLED = 1;
    private static final int IMPOSTER_CHAT_ENABLED  = 2;

    /** Eski (v1.1) metin/boolean değerlerin sayısal karşılıkları. */
    private static final Map<String, Integer> VISIBILITY_NAMES = new HashMap<>();
    private static final Map<String, Integer> IMPOSTER_CHAT_NAMES = new HashMap<>();
    static {
        VISIBILITY_NAMES.put("runner_only", VISIBILITY_ONLY_RUNNER);
        VISIBILITY_NAMES.put("only_runner", VISIBILITY_ONLY_RUNNER);
        VISIBILITY_NAMES.put("runner_and_imposter", VISIBILITY_RUNNER_AND_IMPOSTER);
        VISIBILITY_NAMES.put("imposter_and_runner", VISIBILITY_RUNNER_AND_IMPOSTER);
        VISIBILITY_NAMES.put("everyone", VISIBILITY_EVERYONE);
        IMPOSTER_CHAT_NAMES.put("false", IMPOSTER_CHAT_DISABLED);
        IMPOSTER_CHAT_NAMES.put("disabled", IMPOSTER_CHAT_DISABLED);
        IMPOSTER_CHAT_NAMES.put("true", IMPOSTER_CHAT_ENABLED);
        IMPOSTER_CHAT_NAMES.put("enabled", IMPOSTER_CHAT_ENABLED);
    }

    // ── Oyun başlangıcında runner çevresine dizilim ─────────────────────────
    /** Diğer oyuncuların runnera olan mesafesi (blok). */
    private static final double FORMATION_RADIUS = 1.0;

    // ── keepInventory yönetimi ─────────────────────────────────────────────
    /** Oyun başlamadan önceki keepInventory değeri (geri yüklemek için). */
    private final Map<String, Boolean> originalKeepInventory = new HashMap<>();

    public GameManager(MarkedForDeath plugin) { this.plugin = plugin; }

    // ── Accessors ──────────────────────────────────────────────────────────

    public boolean isGameRunning()        { return gameRunning; }
    public boolean isWaitingForTouch()    { return waitingForTouch; }
    public boolean isGameStartedByTouch() { return startedByTouch; }
    /** Oyun bekleme ya da oynanma aşamasında mı? */
    public boolean isActive()             { return gameRunning || waitingForTouch; }
    /** Oyun bitti ama temizlik henüz yapılmadı mı? */
    public boolean isEnding()             { return endingGame; }

    public Player getRunner() {
        return runnerUUID != null ? Bukkit.getPlayer(runnerUUID) : null;
    }

    public Player getImposter() {
        return imposterUUID != null ? Bukkit.getPlayer(imposterUUID) : null;
    }

    public UUID getRunnerUUID()   { return runnerUUID; }
    public UUID getImposterUUID() { return imposterUUID; }

    public List<Player> getAllPlayers() {
        List<Player> result = new ArrayList<>(allPlayerUUIDs.size());
        for (UUID uuid : allPlayerUUIDs) {
            Player p = Bukkit.getPlayer(uuid);
            if (p != null) result.add(p);
        }
        return result;
    }

    public List<Player> getGuardians() {
        List<Player> result = new ArrayList<>(guardianUUIDs.size());
        for (UUID uuid : guardianUUIDs) {
            Player p = Bukkit.getPlayer(uuid);
            if (p != null) result.add(p);
        }
        return result;
    }

    public String       getCurrentTask()          { return currentTaskDisplay; }
    public String       getCurrentTaskKey()       { return currentTaskKey; }
    public int          getTimeLeft()             { return timeLeft; }
    public boolean      isSpectator(Player p)     { return spectators.contains(p.getUniqueId()); }
    public boolean      isPlayerInGame(UUID uuid) { return allPlayerUUIDs.contains(uuid); }

    /** Oyuncu aktif (veya bitmekte olan) oyunun katılımcısı ya da izleyicisi mi? */
    public boolean isInvolved(Player p) {
        if (!isActive() && !endingGame) return false;
        UUID id = p.getUniqueId();
        return allPlayerUUIDs.contains(id) || spectators.contains(id);
    }

    /**
     * Runner'ı seçer. Oyun sürerken runner değiştirilemez.
     * @return seçildiyse true
     */
    public boolean setRunner(CommandSender sender, Player p) {
        if (isActive() || endingGame) {
            sender.sendMessage(plugin.getLangManager().get(sender, "commands.selectrunner-in-game"));
            return false;
        }
        this.runnerUUID = p.getUniqueId();
        broadcast("game.runner-selected",
                "{player}", p.getName());
        return true;
    }

    // ── Oyundan kalan eşya/blok temizliği (dupe ve kit eşyası kaçırma önlemi) ──

    /** Oyun sırasında katılımcıların yere attığı eşyalar (varlık UUID'leri). */
    private final Set<UUID> droppedItems = new HashSet<>();
    /** Oyun sırasında katılımcıların koyduğu bloklar → konduğu andaki tür. */
    private final Map<Location, Material> placedBlocks = new HashMap<>();

    public void trackDrop(Item item) {
        if (isActive()) droppedItems.add(item.getUniqueId());
    }

    public void trackPlace(Block block) {
        if (isActive()) placedBlocks.put(block.getLocation(), block.getType());
    }

    /**
     * Oyun bitince: katılımcıların yere attığı eşyalar ve dünyada kalan bütün işaretli
     * kit eşyaları silinir; oyun sırasında konan bloklar (hâlâ aynıysa) kaldırılır.
     * Böylece kit eşyaları bloğa/yere saklanıp oyundan sonra alınamaz.
     */
    private void cleanupLeftovers() {
        if (!plugin.getConfig().getBoolean("game.cleanup-leftovers", true)) {
            droppedItems.clear();
            placedBlocks.clear();
            return;
        }
        int items = 0, blocks = 0;
        for (UUID id : droppedItems) {
            Entity e = Bukkit.getEntity(id);
            if (e != null && e.isValid()) { e.remove(); items++; }
        }
        for (World w : Bukkit.getWorlds()) {
            for (Item it : w.getEntitiesByClass(Item.class)) {
                if (it.isValid() && GameItems.isTagged(it.getItemStack())) { it.remove(); items++; }
            }
        }
        for (Map.Entry<Location, Material> e : placedBlocks.entrySet()) {
            Block b = e.getKey().getBlock();
            if (b.getType() == e.getValue()) { b.setType(Material.AIR, false); blocks++; }
        }
        droppedItems.clear();
        placedBlocks.clear();
        if (items > 0 || blocks > 0) {
            plugin.getLogger().info("Game cleanup: removed " + items + " leftover item(s) and " + blocks + " placed block(s).");
        }
    }

    /** Runner seçimini kaldırır: sonraki maçta rastgele seçilir. */
    public boolean clearRunner(CommandSender sender) {
        if (isActive() || endingGame) {
            sender.sendMessage(plugin.getLangManager().get(sender, "commands.selectrunner-in-game"));
            return false;
        }
        this.runnerUUID = null;
        return true;
    }

    /** Oyun sırasında giren biri izleyici yapılır. */
    public void addSpectator(Player p) {
        spectators.add(p.getUniqueId());
        // İzleyici kit almaz: oyun sonunda envanteri SİLİNMEZ, sadece oyun modu geri verilir.
        PlayerState.markSpectator(p);
        p.setGameMode(GameMode.SPECTATOR);
        p.sendMessage(plugin.getLangManager().get(p, "game.new-player-spectator"));
    }

    // ── Config okuma (eski değerlere toleranslı) ──────────────────────────

    private int readOption(String path, int def, Map<String, Integer> names) {
        Object raw = plugin.getConfig().get(path);
        if (raw instanceof Number) return ((Number) raw).intValue();
        if (raw instanceof Boolean || raw instanceof String) {
            String s = String.valueOf(raw).trim().toLowerCase(Locale.ROOT);
            Integer mapped = names.get(s);
            if (mapped != null) return mapped;
            try { return Integer.parseInt(s); } catch (NumberFormatException ignored) {}
        }
        return def;
    }

    private int taskVisibility() {
        return readOption("game.task-visibility", VISIBILITY_ONLY_RUNNER, VISIBILITY_NAMES);
    }

    private int imposterChatOption() {
        return readOption("game.show-imposter-to-runner-in-chat", IMPOSTER_CHAT_DISABLED, IMPOSTER_CHAT_NAMES);
    }

    // ── keepInventory yardımcıları ─────────────────────────────────────────

    /**
     * Config'deki keep-inventory değerini tüm dünyalara uygular;
     * mevcut değerleri saklar.
     */
    private void applyKeepInventory() {
        boolean keepInv = plugin.getConfig().getBoolean("game.keep-inventory", true);
        originalKeepInventory.clear();
        for (World world : Bukkit.getWorlds()) {
            try {
                Boolean current = world.getGameRuleValue(GameRule.KEEP_INVENTORY);
                originalKeepInventory.put(world.getName(), current != null && current);
                world.setGameRule(GameRule.KEEP_INVENTORY, keepInv);
            } catch (Throwable t) {
                plugin.getLogger().warning("Could not set keepInventory in " + world.getName() + ": " + t);
            }
        }
    }

    /** Oyun öncesi keepInventory değerlerini geri yükler. */
    private void restoreKeepInventory() {
        for (World world : Bukkit.getWorlds()) {
            Boolean original = originalKeepInventory.get(world.getName());
            if (original == null) continue;
            try {
                world.setGameRule(GameRule.KEEP_INVENTORY, original);
            } catch (Throwable t) {
                plugin.getLogger().warning("Could not restore keepInventory in " + world.getName() + ": " + t);
            }
        }
        originalKeepInventory.clear();
    }

    // ── Start ──────────────────────────────────────────────────────────────
    public boolean startGame(Player sender) {
        if (isActive()) {
            sender.sendMessage(plugin.getLangManager().get(sender, "game.already-running"));
            return false;
        }
        if (endingGame) {
            sender.sendMessage(plugin.getLangManager().get(sender, "game.still-ending"));
            return false;
        }

        // Kit düzenleyen oyuncular oyuna alınmaz (envanterleri kit editöründe).
        List<Player> online = new ArrayList<>();
        int editors = 0;
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (plugin.getKitEditCommand().isEditing(p)) { editors++; continue; }
            online.add(p);
        }

        int minPlayers = Math.max(2, plugin.getConfig().getInt("game.min-players", 3));
        if (online.size() < minPlayers) {
            sender.sendMessage(plugin.getLangManager().get(sender, "game.not-enough-players",
                    "{min}", String.valueOf(minPlayers)));
            if (editors > 0) {
                sender.sendMessage(plugin.getLangManager().get(sender, "game.editors-excluded",
                        "{count}", String.valueOf(editors)));
            }
            return false;
        }
        if (editors > 0) {
            sender.sendMessage(plugin.getLangManager().get(sender, "game.editors-excluded",
                    "{count}", String.valueOf(editors)));
        }

        cancelTasks();
        allPlayerUUIDs.clear();
        guardianUUIDs.clear();
        spectators.clear();
        imposterUUID    = null;
        endingGame      = false;
        startedByTouch  = false;
        waitingForTouch = true;
        startTime       = System.currentTimeMillis();
        createdAt       = startTime;
        lastReminderTime = 0L;
        names.clear();
        for (Player p : online) names.put(p.getUniqueId(), p.getName());

        // keepInventory uygula
        applyKeepInventory();

        Player runnerPlayer = runnerUUID != null ? Bukkit.getPlayer(runnerUUID) : null;
        if (runnerPlayer == null || !runnerPlayer.isOnline() || !online.contains(runnerPlayer)) {
            runnerPlayer = online.get(random.nextInt(online.size()));
        }
        runnerUUID = runnerPlayer.getUniqueId();

        List<Player> nonRunners = new ArrayList<>(online);
        nonRunners.remove(runnerPlayer);

        boolean twoPlayerMode = (online.size() == 2);
        if (!twoPlayerMode && !nonRunners.isEmpty()) {
            Player imp = nonRunners.get(random.nextInt(nonRunners.size()));
            imposterUUID = imp.getUniqueId();
        }

        allPlayerUUIDs.add(runnerUUID);
        for (Player p : nonRunners) {
            allPlayerUUIDs.add(p.getUniqueId());
            guardianUUIDs.add(p.getUniqueId());
        }

        // Bir yönetici sonraki maç için görev seçtiyse onu kullan (tek seferlik), yoksa rastgele.
        TaskManager.TaskEntry te = nextTaskKey != null
                ? plugin.getTaskManager().entry(nextTaskKey)
                : plugin.getTaskManager().getRandomTaskEntry();
        nextTaskKey = null;
        currentTaskKey     = te.key;
        currentTaskDisplay = te.display;
        timeLeft = Math.max(1, plugin.getConfig().getInt("game.duration", 600));

        final Player finalRunner = runnerPlayer;
        for (UUID uuid : new ArrayList<>(allPlayerUUIDs)) {
            Player p = Bukkit.getPlayer(uuid);
            if (p == null || !p.isOnline()) continue;
            PlayerState.markInGame(p);
            PlayerState.clearPotionEffects(p);
            giveKit(p);
            p.getInventory().setHeldItemSlot(0);
            PlayerState.heal(p);
        }

        // Runner dışındaki tüm oyuncuları runner çevresine daire şeklinde,
        // ona bakacak şekilde diz.
        teleportAroundRunner(finalRunner.getLocation(), nonRunners);

        if (twoPlayerMode) {
            broadcast("game.two-player-no-imposter");
        }

        broadcast("game.waiting-for-start");

        Player impPlayer = getImposter();
        if (impPlayer != null && impPlayer.isOnline()) {
            // Hain'e rolü hem title hem de chat ile bildirilir.
            VersionUtil.sendTitle(impPlayer,
                    plugin.getLangManager().getRaw(impPlayer, "game.imposter-title-reveal"),
                    plugin.getLangManager().getRaw(impPlayer, "game.imposter-subtitle-reveal"),
                    10, 80, 20);
            impPlayer.sendMessage(plugin.getLangManager().get(impPlayer, "game.imposter-reveal"));

            Player runnerP = getRunner();
            if (imposterChatOption() == IMPOSTER_CHAT_ENABLED
                    && runnerP != null && runnerP.isOnline()) {
                runnerP.sendMessage(plugin.getLangManager().get(runnerP, 
                        "game.summary-imposter", "{player}", impPlayer.getName()));
            }
        }

        startActionBar();
        return true;
    }

    // ── Dizilim yardımcıları ────────────────────────────────────────────────

    /**
     * Verilen oyuncuları merkez konum (runner) etrafına eşit açılarla,
     * FORMATION_RADIUS kadar uzağa, merkeze bakacak şekilde ışınlar.
     */
    private void teleportAroundRunner(Location center, List<Player> players) {
        int count = players.size();
        if (count == 0) return;

        for (int i = 0; i < count; i++) {
            Player p = players.get(i);
            double angle = (2 * Math.PI * i) / count;
            double dx = FORMATION_RADIUS * Math.cos(angle);
            double dz = FORMATION_RADIUS * Math.sin(angle);

            Location dest = center.clone().add(dx, 0, dz);
            // Hedef blok katıysa oyuncuyu duvara gömmemek için runner'ın konumunu kullan.
            if (dest.getBlock().getType().isSolid()
                    || dest.clone().add(0, 1, 0).getBlock().getType().isSolid()) {
                dest = center.clone();
            }
            dest.setYaw(computeYawFacing(dest, center));
            dest.setPitch(0f);

            p.teleport(dest);
        }
    }

    /** "from" konumundan "to" konumuna bakan yaw değerini hesaplar. */
    private float computeYawFacing(Location from, Location to) {
        double dx = to.getX() - from.getX();
        double dz = to.getZ() - from.getZ();
        if (dx == 0 && dz == 0) return to.getYaw();
        return (float) Math.toDegrees(Math.atan2(-dx, dz));
    }

    // ── Touch trigger ──────────────────────────────────────────────────────
    public void onRunnerTouched(Player toucher) {
        if (!waitingForTouch || startedByTouch) return;
        Player runner = getRunner();
        if (runner == null || toucher.equals(runner)) return;
        if (!isPlayerInGame(toucher.getUniqueId())) return;

        startedByTouch  = true;
        waitingForTouch = false;
        gameRunning     = true;
        startTime       = System.currentTimeMillis();

        broadcast("game.started");
        startTimer();
        pushActionBar();   // eylem çubuğu 1 sn beklemeden hemen "oyun başladı" durumuna geçsin
    }

    // ── Runner events ──────────────────────────────────────────────────────
    public void onRunnerDeath() {
        if (isActive()) endGame(MatchRecord.Result.WRONG_DEATH);
    }

    public void onRunnerTaskComplete() {
        if (isActive()) endGame(MatchRecord.Result.RUNNER_TASK);
    }

    public void onRunnerKilledByGuardian() {
        if (isActive()) endGame(MatchRecord.Result.GUARDIAN_KILL);
    }

    public void onTimeUp() {
        broadcast("game.time-up");
        endGame(MatchRecord.Result.TIME_UP);
    }

    /** Bir oyuncu sunucudan çıktığında (GameListener çağırır). */
    public void onPlayerQuit(Player p) {
        if (!isActive()) return;
        if (p.getUniqueId().equals(runnerUUID)) {
            // Runner çıktı → oyun bitebilecek tek kişi gitti; aksi halde oyun sonsuza dek bekler.
            // Çıkan oyuncu PlayerQuitEvent sırasında hâlâ "çevrimiçi" görünür ama bağlantısı
            // kapanmıştır; ona mesaj/başlık gönderilirse sunucu "Failed to deliver packet" uyarısı
            // basar. Bu yüzden çıkış süresince o oyuncu tüm gönderimlerden hariç tutulur.
            quittingUUID = p.getUniqueId();
            try {
                broadcast("game.runner-left", "{player}", p.getName());
                endGame(MatchRecord.Result.RUNNER_LEFT);
            } finally {
                quittingUUID = null;
            }
        }
    }

    // ── End ────────────────────────────────────────────────────────────────
    private void endGame(MatchRecord.Result result) {
        if (endingGame) return;
        endingGame = true;
        boolean runnerWon = result.runnerWon;
        recordMatch(result);

        gameRunning     = false;
        waitingForTouch = false;
        cancelTasks();

        // keepInventory'yi hemen geri yükle
        restoreKeepInventory();

        long elapsed = startTime > 0
                ? (System.currentTimeMillis() - startTime) / 1000
                : 0;
        String reasonKey = "history.reason." + result.name().toLowerCase(Locale.ROOT).replace('_', '-');

        String titleKey    = runnerWon ? "game.runner-won-title"          : "game.runner-died-title";
        String subtitleKey = runnerWon ? "game.runner-won-subtitle"       : "game.runner-died-subtitle";
        String resultKey   = runnerWon ? "game.summary-result-runner-won" : "game.summary-result-guardians-won";

        String runnerName = resolveNameOrFallback(runnerUUID, "?");
        String impName    = imposterUUID != null ? resolveNameOrFallback(imposterUUID, "?") : null;

        LangManager lang = plugin.getLangManager();
        for (Player p : recipients()) {
            // Her oyuncuya kendi istemci dilinde.
            String reason   = lang.getRaw(p, reasonKey);
            String taskName = taskName(p);
            String imp      = impName != null ? impName : lang.getRaw(p, "game.no-imposter");
            VersionUtil.sendTitle(p,
                    lang.getRaw(p, titleKey),
                    lang.getRaw(p, subtitleKey),
                    10, 80, 20);
            // Özet kutusu: önek yok, gri ayraçlar arasında hizalı satırlar.
            p.sendMessage(plugin.getLangManager().getRaw(p, "game.summary-header"));
            p.sendMessage(plugin.getLangManager().getRaw(p, resultKey));
            p.sendMessage(plugin.getLangManager().getRaw(p, "game.summary-reason",   "{reason}", reason));
            p.sendMessage(plugin.getLangManager().getRaw(p, "game.summary-runner",   "{player}", runnerName));
            p.sendMessage(plugin.getLangManager().getRaw(p, "game.summary-imposter", "{player}", imp));
            p.sendMessage(plugin.getLangManager().getRaw(p, "game.summary-task",     "{task}",   taskName));
            p.sendMessage(plugin.getLangManager().getRaw(p, "game.summary-duration", "{time}",   formatTime((int) elapsed)));
            if (plugin.getHistoryManager().isEnabled()) {
                sendClickable(p, plugin.getLangManager().getRaw(p, "game.summary-history-hint"),
                        "/mfdhistory", plugin.getLangManager().getRaw(p, "game.summary-history-hover"));
            }
            p.sendMessage(plugin.getLangManager().getRaw(p, "game.summary-footer"));
        }

        // Temizlik game.end-spectate-seconds sonra (varsayılan 5). endingGame bu süre boyunca
        // true kalır ve yeni oyun başlatılamaz.
        int endSeconds = Math.max(0, Math.min(300, plugin.getConfig().getInt("game.end-spectate-seconds", 5)));
        // 0 olsa da en az 1 tick beklenir: endGame bir ölüm olayının içinden çağrılabilir.
        cleanupTask = Bukkit.getScheduler().runTaskLater(plugin, this::runCleanup, Math.max(1L, endSeconds * 20L));
    }

    /** Oyun sonu temizliği: SADECE oyuna dahil olan (katılımcı + izleyici) çevrimiçi oyuncular. */
    private void runCleanup() {
        if (cleanupTask != null) { cleanupTask.cancel(); cleanupTask = null; }

        List<Player> targets = new ArrayList<>();
        for (UUID uuid : allPlayerUUIDs) {
            if (spectators.contains(uuid)) continue;
            Player p = Bukkit.getPlayer(uuid);
            if (p != null && p.isOnline()) targets.add(p);
        }

        Set<UUID> involved = new LinkedHashSet<>(allPlayerUUIDs);
        involved.addAll(spectators);

        for (UUID uuid : involved) {
            Player p = Bukkit.getPlayer(uuid);
            if (p == null || !p.isOnline()) continue;  // çevrimdışılar girişte sıfırlanır (PlayerState)

            // Oyun sırasında katılan izleyiciler: rastgele bir katılımcıya ışınla
            boolean onlySpectator = spectators.contains(uuid) && !allPlayerUUIDs.contains(uuid);
            if (onlySpectator && !targets.isEmpty()) {
                p.teleport(targets.get(random.nextInt(targets.size())).getLocation());
            }
            if (onlySpectator) PlayerState.resetSpectator(p);
            else PlayerState.resetAfterGame(p);
        }

        cleanupLeftovers();
        resetState();
    }

    /** /mfd stop — oyunu hemen sonlandırır. */
    public void forceStop() {
        if (cleanupTask != null) {
            // Oyun zaten bitmiş, temizlik bekliyor: hemen yap.
            runCleanup();
            return;
        }

        if (isActive()) recordMatch(MatchRecord.Result.STOPPED);

        cancelTasks();
        gameRunning     = false;
        waitingForTouch = false;
        startedByTouch  = false;

        // keepInventory'yi geri yükle
        restoreKeepInventory();

        Set<UUID> involved = new LinkedHashSet<>(allPlayerUUIDs);
        involved.addAll(spectators);
        for (UUID uuid : involved) {
            Player p = Bukkit.getPlayer(uuid);
            if (p == null || !p.isOnline()) continue;
            if (spectators.contains(uuid) && !allPlayerUUIDs.contains(uuid)) PlayerState.resetSpectator(p);
            else PlayerState.resetAfterGame(p);
        }

        cleanupLeftovers();
        resetState();
    }

    /** Eklenti kapanırken: bekleyen temizliği hemen yap veya oyunu durdur. */
    public void shutdown() {
        if (cleanupTask != null || endingGame) {
            runCleanup();
        } else if (isActive()) {
            forceStop();
        }
    }

    /** /mfd selecttask ile seçilen, sonraki maçta bir kez kullanılacak görev (null = rastgele). */
    private String nextTaskKey = null;

    public String getNextTaskKey() { return nextTaskKey; }

    public void setNextTaskKey(String key) { this.nextTaskKey = key; }

    private void resetState() {
        runnerUUID         = null;
        imposterUUID       = null;
        currentTaskKey     = null;
        currentTaskDisplay = null;
        startTime          = 0;
        endingGame         = false;
        startedByTouch     = false;
        waitingForTouch    = false;
        gameRunning        = false;
        createdAt          = 0L;
        names.clear();
        guardianUUIDs.clear();
        allPlayerUUIDs.clear();
        spectators.clear();
    }

    // ── Action bar & timer ─────────────────────────────────────────────────
    private void startActionBar() {
        if (actionBarTask != null) actionBarTask.cancel();

        actionBarTask = new BukkitRunnable() {
            @Override
            public void run() {
                if (!waitingForTouch && !gameRunning) { cancel(); return; }

                Player runner = getRunner();

                if (waitingForTouch && runner != null && runner.isOnline()) {
                    double maxDist = Math.max(1, plugin.getConfig().getDouble("game.runner-max-distance", 15));
                    double maxDistSq = maxDist * maxDist;
                    boolean anyClose = false;
                    for (UUID uuid : allPlayerUUIDs) {
                        if (uuid.equals(runnerUUID)) continue;
                        Player p = Bukkit.getPlayer(uuid);
                        if (p == null || !p.isOnline()) continue;
                        if (p.getWorld().equals(runner.getWorld())
                                && p.getLocation().distanceSquared(runner.getLocation()) < maxDistSq) {
                            anyClose = true;
                            break;
                        }
                    }
                    if (!anyClose) {
                        long now = System.currentTimeMillis();
                        if (now - lastReminderTime > 15_000L) {
                            broadcast("game.reminder-start");
                            lastReminderTime = now;
                        }
                    }
                }

                pushActionBar();
            }
        }.runTaskTimer(plugin, 0L, 20L);
    }

    private void startTimer() {
        if (timerTask != null) timerTask.cancel();

        timerTask = new BukkitRunnable() {
            @Override
            public void run() {
                if (!gameRunning) { cancel(); return; }
                timeLeft--;
                pushActionBar();
                if (timeLeft <= 0) { cancel(); onTimeUp(); }
            }
        }.runTaskTimer(plugin, 20L, 20L);
    }

    private void pushActionBar() {
        if (allPlayerUUIDs.isEmpty()) return;

        int visibility = taskVisibility();
        String timeStr = formatTime(timeLeft);

        // Runner için: "Görev: ..." — Imposter için: "Runner'ın Görevi: ..."
        LangManager lang = plugin.getLangManager();
        for (UUID uuid : allPlayerUUIDs) {
            Player p = Bukkit.getPlayer(uuid);
            if (p == null || !p.isOnline()) continue;

            // Çubuklar her oyuncunun kendi dilinde (dil değişirse bir sonraki saniyede güncellenir).
            String task        = currentTaskKey != null ? taskName(p) : null;
            String runnerBar   = buildBar(task != null ? lang.getRaw(p, "game.task-actionbar", "{task}", task) : "", timeStr);
            String imposterBar = buildBar(task != null ? lang.getRaw(p, "game.task-actionbar-imposter", "{task}", task) : "", timeStr);
            String timeBar     = lang.getRaw(p, "game.time-left", "{time}", timeStr);

            if (uuid.equals(runnerUUID)) {
                if (!runnerBar.isEmpty()) VersionUtil.sendActionBar(p, runnerBar);
            } else if (uuid.equals(imposterUUID)
                    && (visibility == VISIBILITY_RUNNER_AND_IMPOSTER || visibility == VISIBILITY_EVERYONE)) {
                if (!imposterBar.isEmpty()) VersionUtil.sendActionBar(p, imposterBar);
            } else if (visibility == VISIBILITY_EVERYONE) {
                if (!runnerBar.isEmpty()) VersionUtil.sendActionBar(p, runnerBar);
            } else {
                if (gameRunning) VersionUtil.sendActionBar(p, timeBar);
            }
        }
    }

    private String buildBar(String taskPart, String timeStr) {
        if (!taskPart.isEmpty()) {
            return gameRunning
                    ? taskPart + ChatColor.GRAY + " | " + ChatColor.GREEN + timeStr
                    : taskPart;
        }
        return gameRunning ? ChatColor.GREEN + timeStr : "";
    }

    /** Görevin adı, oyuncunun dilinde. */
    private String taskName(Player p) {
        return plugin.getLangManager().getRaw(p, "tasks." + (currentTaskKey != null ? currentTaskKey : "unknown"));
    }

    private String formatTime(int totalSeconds) {
        if (totalSeconds < 0) totalSeconds = 0;
        return (totalSeconds / 60) + ":" + String.format("%02d", totalSeconds % 60);
    }

    private void cancelTasks() {
        if (timerTask     != null) { timerTask.cancel();     timerTask     = null; }
        if (actionBarTask != null) { actionBarTask.cancel(); actionBarTask = null; }
    }

    private String resolveNameOrFallback(UUID uuid, String fallback) {
        if (uuid == null) return fallback;
        Player online = Bukkit.getPlayer(uuid);
        if (online != null) return online.getName();
        // UUID varyantı ağ isteği yapmaz (isim varyantının aksine).
        String name = Bukkit.getOfflinePlayer(uuid).getName();
        return name != null ? name : fallback;
    }

    // ── Kit helpers ────────────────────────────────────────────────────────
    private void giveKit(Player p) {
        p.getInventory().clear();
        p.setGameMode(GameMode.SURVIVAL);

        final String type;
        UUID uid = p.getUniqueId();
        if (uid.equals(runnerUUID))        type = "runner";
        else if (uid.equals(imposterUUID)) type = "imposter";
        else                               type = "guardian";

        Map<Integer, ItemStack> kit = plugin.getKitManager().getKit(type);
        PlayerInventory inv = p.getInventory();

        for (Map.Entry<Integer, ItemStack> e : kit.entrySet()) {
            plugin.getKitManager().placeItem(inv, e.getKey(), e.getValue());
        }

        if (uid.equals(runnerUUID) && inv.getItem(8) == null) {
            inv.setItem(8, new ItemStack(Material.COOKED_BEEF, 64));
        }

        // Kit eşyaları işaretlenir: oyun dışına kaçırılırsa tanınır ve temizlenir.
        GameItems.tagAll(inv);
        p.updateInventory();
    }

    // ── Geçmiş kaydı ───────────────────────────────────────────────────────

    private void recordMatch(MatchRecord.Result result) {
        if (runnerUUID == null) return;
        boolean history = plugin.getHistoryManager().isEnabled();
        boolean stats   = plugin.getStatsManager().isEnabled();
        if (!history && !stats) return;
        try {
            // Kafalar için skinleri maç bitmeden kaydet (oyuncu sonra çevrimdışı olsa da görünsün).
            for (UUID uuid : allPlayerUUIDs) {
                Player online = Bukkit.getPlayer(uuid);
                if (online != null && online.isOnline()) plugin.getSkinManager().capture(online);
            }
            List<MatchRecord.PlayerRef> guardians = new ArrayList<>();
            for (UUID g : guardianUUIDs) {
                if (g.equals(imposterUUID)) continue;   // imposter ayrı gösterilir
                guardians.add(ref(g));
            }
            MatchRecord record = new MatchRecord(
                    plugin.getHistoryManager().nextId(),
                    createdAt > 0 ? createdAt : System.currentTimeMillis(),
                    System.currentTimeMillis(),
                    ref(runnerUUID),
                    imposterUUID != null ? ref(imposterUUID) : null,
                    guardians,
                    currentTaskKey != null ? currentTaskKey : "unknown",
                    result);
            if (history) plugin.getHistoryManager().add(record);
            if (stats)   plugin.getStatsManager().record(record);
        } catch (Throwable t) {
            plugin.getLogger().warning("Could not record match history: " + t);
        }
    }

    private MatchRecord.PlayerRef ref(UUID uuid) {
        String name = names.get(uuid);
        if (name == null) name = resolveNameOrFallback(uuid, "?");
        return new MatchRecord.PlayerRef(uuid, name);
    }

    /** Sunucudan çıkmakta olan oyuncu (bağlantısı kapalı); null değilse ona hiçbir şey gönderilmez. */
    private UUID quittingUUID = null;

    /** Mesaj/başlık gönderilebilecek çevrimiçi oyuncular (çıkmakta olan hariç). */
    private List<Player> recipients() {
        List<Player> out = new ArrayList<>();
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (!p.getUniqueId().equals(quittingUUID)) out.add(p);
        }
        return out;
    }

    /** Herkese, her oyuncunun kendi istemci dilinde. */
    private void broadcast(String key, String... kv) {
        for (Player p : recipients()) p.sendMessage(plugin.getLangManager().get(p, key, kv));
    }

    /**
     * Tıklanınca komut çalıştıran sohbet mesajı (BungeeCord chat API: Spigot ve Paper'da var).
     * API yoksa düz mesaj gönderilir.
     */
    private static void sendClickable(Player p, String text, String command, String hover) {
        try {
            net.md_5.bungee.api.chat.BaseComponent[] parts =
                    net.md_5.bungee.api.chat.TextComponent.fromLegacyText(text);
            net.md_5.bungee.api.chat.ClickEvent click = new net.md_5.bungee.api.chat.ClickEvent(
                    net.md_5.bungee.api.chat.ClickEvent.Action.RUN_COMMAND, command);
            net.md_5.bungee.api.chat.HoverEvent hoverEvent = new net.md_5.bungee.api.chat.HoverEvent(
                    net.md_5.bungee.api.chat.HoverEvent.Action.SHOW_TEXT,
                    new net.md_5.bungee.api.chat.hover.content.Text(
                            net.md_5.bungee.api.chat.TextComponent.fromLegacyText(hover)));
            for (net.md_5.bungee.api.chat.BaseComponent c : parts) {
                c.setClickEvent(click);
                c.setHoverEvent(hoverEvent);
            }
            p.spigot().sendMessage(parts);
        } catch (Throwable t) {
            p.sendMessage(text);
        }
    }
}
