package com.extez0612.markedfordeath;

import com.extez0612.markedfordeath.commands.HistoryClearCommand;
import com.extez0612.markedfordeath.commands.HistoryCommand;
import com.extez0612.markedfordeath.commands.KitEditCommand;
import com.extez0612.markedfordeath.commands.KitEditGUICommand;
import com.extez0612.markedfordeath.commands.MFDCommand;
import com.extez0612.markedfordeath.gui.HeadFactory;
import com.extez0612.markedfordeath.history.MatchHistoryManager;
import com.extez0612.markedfordeath.history.StatsManager;
import com.extez0612.markedfordeath.listeners.GameListener;
import com.extez0612.markedfordeath.listeners.MenuListener;
import com.extez0612.markedfordeath.listeners.KitEditGUIListener;
import com.extez0612.markedfordeath.listeners.KitEditListener;
import com.extez0612.markedfordeath.listeners.PlayerJoinListener;
import com.extez0612.markedfordeath.managers.ConfigUpdater;
import com.extez0612.markedfordeath.managers.GameManager;
import com.extez0612.markedfordeath.managers.InventoryBackupManager;
import com.extez0612.markedfordeath.managers.KitManager;
import com.extez0612.markedfordeath.managers.LangManager;
import com.extez0612.markedfordeath.managers.SkinManager;
import com.extez0612.markedfordeath.storage.SecureStore;
import com.extez0612.markedfordeath.managers.TaskManager;
import com.extez0612.markedfordeath.managers.UpdateChecker;
import com.extez0612.markedfordeath.utils.PlayerState;
import com.extez0612.markedfordeath.utils.VersionUtil;
import com.extez0612.markedfordeath.utils.ViaHook;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;

public class MarkedForDeath extends JavaPlugin {

    private static MarkedForDeath instance;

    private GameManager        gameManager;
    private KitManager         kitManager;
    private TaskManager        taskManager;
    private LangManager        langManager;
    private KitEditCommand     kitEditCommand;
    private KitEditGUICommand  kitEditGUICommand;
    private UpdateChecker      updateChecker;
    private ConfigUpdater      configUpdater;
    private InventoryBackupManager backupManager;
    private MatchHistoryManager historyManager;
    private HeadFactory         headFactory;
    private SkinManager         skinManager;
    private SecureStore         secureStore;
    private StatsManager        statsManager;

    // ── kits.yml ───────────────────────────────────────────────────────────
    private FileConfiguration kitsConfig;
    private File              kitsFile;

    @Override
    public void onEnable() {
        instance = this;
        PlayerState.init(this);
        com.extez0612.markedfordeath.utils.GameItems.init(this);

        // 0) v1.1'den yükseltme: kitler config.yml içindeydi. ConfigUpdater o bölümü
        //    silmeden ÖNCE kits.yml'e taşı (kits.yml henüz yoksa).
        migrateKitsFromConfig();

        // 1) Dosya yoksa güncel şablonu diske yaz.
        saveDefaultConfig();
        // 2) Dosya zaten vardıysa (eski sürümden yükseltme), eski ayarları
        //    kaybetmeden yeni şemaya taşı (kaldırılan anahtarlar silinir,
        //    eklenen anahtarlar varsayılan değerle eklenir).
        configUpdater = new ConfigUpdater(this);
        configUpdater.updateIfNeeded();
        // 3) Diskteki (olası şekilde güncellenmiş) dosyayı belleğe yükle.
        reloadConfig();

        // Var olan dil dosyalarının üzerine yazma (saveResource uyarı da basar);
        // eksik anahtarlar LangManager'da jar'daki sürümden okunur.
        for (String language : LangManager.BUNDLED_LANGUAGES) {
            if (!new File(getDataFolder(), "lang/" + language + ".yml").exists()) {
                saveResource("lang/" + language + ".yml", false);
            }
        }

        loadKitsConfig();

        langManager       = new LangManager(this);
        kitManager        = new KitManager(this);
        taskManager       = new TaskManager(this);
        backupManager     = new InventoryBackupManager(this);
        secureStore       = new SecureStore(this);
        historyManager    = new MatchHistoryManager(this);
        statsManager      = new StatsManager(this);
        skinManager       = new SkinManager(this);
        headFactory       = new HeadFactory(skinManager);
        gameManager       = new GameManager(this);
        kitEditCommand    = new KitEditCommand(this);
        kitEditGUICommand = new KitEditGUICommand(this);
        updateChecker     = new UpdateChecker(this);
        updateChecker.checkAsync();

        MFDCommand mfdCmd = new MFDCommand(this);

        getCommand("markedfordeath").setExecutor(mfdCmd);
        getCommand("markedfordeath").setTabCompleter(mfdCmd);
        getCommand("kitedit").setExecutor(kitEditCommand);
        getCommand("kitedit").setTabCompleter(kitEditCommand);
        getCommand("kiteditgui").setExecutor(kitEditGUICommand);
        getCommand("mfdhistory").setExecutor(new HistoryCommand(this));
        getCommand("mfdhistoryclear").setExecutor(new HistoryClearCommand(this));

        // softdepend sayesinde ViaVersion bizden önce etkinleşir.
        ViaHook.init(getLogger());

        getServer().getPluginManager().registerEvents(new GameListener(this), this);
        getServer().getPluginManager().registerEvents(new KitEditListener(this, kitEditCommand), this);
        getServer().getPluginManager().registerEvents(new PlayerJoinListener(this), this);
        getServer().getPluginManager().registerEvents(new KitEditGUIListener(this), this);
        getServer().getPluginManager().registerEvents(new MenuListener(this), this);
        getServer().getPluginManager().registerEvents(new com.extez0612.markedfordeath.listeners.GhostMenuGuard(this), this);
        getServer().getPluginManager().registerEvents(new com.extez0612.markedfordeath.listeners.GameProtectionListener(this), this);

        getLogger().info("MarkedForDeath enabled on " + Bukkit.getBukkitVersion()
                + " (" + VersionUtil.describe() + ")! made by ~extez061");
        getLogger().info("Match data: " + (secureStore.isReady() ? secureStore.backend() + ", AES-256-GCM encrypted" : "DISABLED (storage key error)"));
        getLogger().info("https://modrinth.com/user/Extez0612");
    }

    @Override
    public void onDisable() {
        // Kit editörleri: kitleri kaydet, asıl envanterleri geri ver (Creative'de kalmasınlar).
        if (kitEditCommand != null) kitEditCommand.leaveAll();
        // Oyun: bekleyen temizliği hemen yap veya oyunu durdur.
        if (gameManager != null) gameManager.shutdown();
        if (historyManager != null) historyManager.saveNow();
        if (statsManager != null) statsManager.saveNow();
        if (secureStore != null) secureStore.close();
        getServer().getScheduler().cancelTasks(this);
        getLogger().info("MarkedForDeath disabled.");
    }

    /**
     * v1.1 → v1.2+ geçişi: config.yml'deki "kits:" bölümünü kits.yml'e taşır.
     * Sadece kits.yml henüz yoksa ve config.yml'de kits bölümü varsa çalışır.
     */
    private void migrateKitsFromConfig() {
        File configFile = new File(getDataFolder(), "config.yml");
        File kitsTarget = new File(getDataFolder(), "kits.yml");
        if (!configFile.exists() || kitsTarget.exists()) return;

        YamlConfiguration oldCfg = YamlConfiguration.loadConfiguration(configFile);
        ConfigurationSection oldKits = oldCfg.getConfigurationSection("kits");
        if (oldKits == null) return;

        YamlConfiguration newKits = new YamlConfiguration();
        // Derin kopya: yalnızca yaprak değerler taşınır, bölümler otomatik oluşur.
        for (java.util.Map.Entry<String, Object> e : oldKits.getValues(true).entrySet()) {
            if (!(e.getValue() instanceof ConfigurationSection)) {
                newKits.set(e.getKey(), e.getValue());
            }
        }
        if (newKits.getKeys(false).isEmpty()) return;
        try {
            newKits.save(kitsTarget);
            getLogger().info("Kits migrated from config.yml to kits.yml.");
        } catch (IOException e) {
            getLogger().warning("Could not migrate kits to kits.yml: " + e.getMessage());
        }
    }

    public void reloadPlugin() {
        reloadConfig();
        reloadKitsConfig();
        langManager.reload();
        taskManager.reload();
        headFactory.clearCache();
        updateChecker.checkAsync();
    }

    // ── kits.yml helpers ───────────────────────────────────────────────────

    /**
     * Copies the default kits.yml from the jar if it doesn't exist on disk,
     * then loads it into memory.
     */
    private void loadKitsConfig() {
        kitsFile = new File(getDataFolder(), "kits.yml");
        if (!kitsFile.exists()) {
            saveResource("kits.yml", false);
        }
        kitsConfig = YamlConfiguration.loadConfiguration(kitsFile);
    }

    /** Re-reads kits.yml from disk (called by /mfd reload). */
    private void reloadKitsConfig() {
        if (kitsFile == null) kitsFile = new File(getDataFolder(), "kits.yml");
        kitsConfig = YamlConfiguration.loadConfiguration(kitsFile);
    }

    /** Flushes the in-memory kitsConfig back to kits.yml. */
    public void saveKitsConfig() {
        try {
            kitsConfig.save(kitsFile);
        } catch (IOException e) {
            getLogger().warning("Could not save kits.yml: " + e.getMessage());
        }
    }

    public FileConfiguration getKitsConfig() { return kitsConfig; }

    // ── Accessors ──────────────────────────────────────────────────────────
    public static MarkedForDeath getInstance()      { return instance; }
    public GameManager       getGameManager()       { return gameManager; }
    public KitManager        getKitManager()        { return kitManager; }
    public TaskManager       getTaskManager()       { return taskManager; }
    public LangManager       getLangManager()       { return langManager; }
    public KitEditCommand    getKitEditCommand()    { return kitEditCommand; }
    public KitEditGUICommand getKitEditGUICommand() { return kitEditGUICommand; }
    public UpdateChecker     getUpdateChecker()     { return updateChecker; }
    public ConfigUpdater     getConfigUpdater()     { return configUpdater; }
    public InventoryBackupManager getBackupManager() { return backupManager; }
    public MatchHistoryManager getHistoryManager()   { return historyManager; }
    public StatsManager        getStatsManager()     { return statsManager; }
    public SkinManager         getSkinManager()      { return skinManager; }
    public SecureStore         getSecureStore()      { return secureStore; }
    public HeadFactory       getHeadFactory()       { return headFactory; }
}