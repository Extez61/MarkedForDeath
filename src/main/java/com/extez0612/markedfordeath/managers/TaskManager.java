package com.extez0612.markedfordeath.managers;

import com.extez0612.markedfordeath.MarkedForDeath;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.List;
import java.util.Random;

public class TaskManager {

    public static final class TaskEntry {
        public final String key;
        public final String display;

        TaskEntry(String key, String display) {
            this.key     = key;
            this.display = display;
        }
    }

    private final MarkedForDeath plugin;
    private final List<TaskEntry> tasks  = new ArrayList<>();
    private final Random          random = new Random();

    public TaskManager(MarkedForDeath plugin) {
        this.plugin = plugin;
        reload();
    }

    /** Görev anahtarları; görünen isimler dil dosyasındaki tasks.&lt;anahtar&gt; altında. */
    public static final String[] TASK_KEYS = {
            "lava-death", "drowning", "magma-block", "creeper", "suffocation",
            "skeleton", "zombie", "spider", "iron-golem", "fall-damage",
            "cactus", "berry-bush", "anvil", "lightning", "wither-effect"
    };

    public void reload() {
        tasks.clear();
        for (String key : TASK_KEYS) {
            add(key, plugin.getLangManager().getRaw("tasks." + key));
        }
        if (tasks.isEmpty()) {
            plugin.getLogger().warning("All tasks are disabled in config.yml; games will have no task.");
        }
    }

    private void add(String key, String display) {
        if (plugin.getConfig().getBoolean("tasks." + key, true)) {
            tasks.add(new TaskEntry(key, display));
        }
    }

    public TaskEntry getRandomTaskEntry() {
        if (tasks.isEmpty()) return new TaskEntry("unknown", "???");
        return tasks.get(random.nextInt(tasks.size()));
    }

    public String getRandomTask() {
        return getRandomTaskEntry().display;
    }

    // ── Elle görev seçimi (/mfd selecttask, /mfd selecttaskgui) ─────────────

    /** İç anahtar → komutta yazılan okunur ad (ör. drowning → drown_in_water). */
    private static final Map<String, String> COMMAND_IDS = new LinkedHashMap<>();
    /** İç anahtar → menüdeki simge (sürüm güvenli isimler). */
    private static final Map<String, String> ICONS = new HashMap<>();
    static {
        id("lava-death",    "burn_in_lava",          "LAVA_BUCKET");
        id("drowning",      "drown_in_water",        "WATER_BUCKET");
        id("magma-block",   "die_on_magma_block",    "MAGMA_BLOCK");
        id("creeper",       "creeper_explosion",     "CREEPER_HEAD");
        id("suffocation",   "suffocate_in_block",    "GRAVEL");
        id("skeleton",      "killed_by_skeleton",    "SKELETON_SKULL");
        id("zombie",        "killed_by_zombie",      "ZOMBIE_HEAD");
        id("spider",        "killed_by_spider",      "SPIDER_EYE");
        id("iron-golem",    "killed_by_iron_golem",  "IRON_BLOCK");
        id("fall-damage",   "fall_to_death",         "FEATHER");
        id("cactus",        "prick_on_cactus",       "CACTUS");
        id("berry-bush",    "die_in_berry_bush",     "SWEET_BERRIES");
        id("anvil",         "crushed_by_anvil",      "ANVIL");
        id("lightning",     "struck_by_lightning",   "LIGHTNING_ROD");
        id("wither-effect", "wither_away",           "WITHER_ROSE");
    }

    private static void id(String key, String commandId, String icon) {
        COMMAND_IDS.put(key, commandId);
        ICONS.put(key, icon);
    }

    public static String commandId(String key) {
        return COMMAND_IDS.getOrDefault(key, key);
    }

    public static List<String> commandIds() {
        return new ArrayList<>(COMMAND_IDS.values());
    }

    public static String icon(String key) {
        return ICONS.getOrDefault(key, "PAPER");
    }

    /** Okunur adı veya iç anahtarı ("drown_in_water", "drowning") iç anahtara çevirir; yoksa null. */
    public static String resolve(String input) {
        if (input == null) return null;
        String q = input.trim().toLowerCase(Locale.ROOT);
        for (Map.Entry<String, String> e : COMMAND_IDS.entrySet()) {
            if (e.getValue().equals(q) || e.getKey().equals(q) || e.getKey().replace('-', '_').equals(q)) {
                return e.getKey();
            }
        }
        return null;
    }

    /** Görev config.yml'de açık mı (kapalıysa rastgele seçilmez; elle seçilebilir). */
    public boolean isEnabled(String key) {
        return plugin.getConfig().getBoolean("tasks." + key, true);
    }

    /** Belirli bir görev (elle seçim için; config'te kapalı olsa bile). */
    public TaskEntry entry(String key) {
        return new TaskEntry(key, plugin.getLangManager().getRaw("tasks." + key));
    }
}