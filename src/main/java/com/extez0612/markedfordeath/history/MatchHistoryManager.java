package com.extez0612.markedfordeath.history;

import com.extez0612.markedfordeath.MarkedForDeath;
import com.extez0612.markedfordeath.storage.SecureStore;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * Maç geçmişi. Liste bellekte (en yeni başta) durur; menü açılırken diske hiç
 * dokunulmaz. Kayıtlar şifreli depoda (SecureStore: SQLite + AES-256-GCM) tutulur;
 * yazma ayrı bir thread'de yapılır (sunucuyu dondurmaz).
 */
public class MatchHistoryManager {

    private final MarkedForDeath plugin;
    private final File file;
    private final List<MatchRecord> matches = new ArrayList<>();   // en yeni başta
    private final SecureStore store;
    private static final String TABLE = "matches";
    private int nextId = 1;

    public MatchHistoryManager(MarkedForDeath plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "history.yml");
        this.store = plugin.getSecureStore();
        load();
    }

    public boolean isEnabled() {
        return plugin.getConfig().getBoolean("history.enabled", true);
    }

    public List<MatchRecord> getMatches() {
        return Collections.unmodifiableList(matches);
    }

    public MatchRecord getById(int id) {
        for (MatchRecord m : matches) if (m.id == id) return m;
        return null;
    }

    public int nextId() {
        return nextId;
    }

    /** Yeni maçı ekler ve diske (asenkron) yazar. */
    public void add(MatchRecord record) {
        if (!isEnabled()) return;
        matches.add(0, record);
        nextId = Math.max(nextId, record.id + 1);
        trim();
        saveAsync();
    }

    private void trim() {
        int max = Math.max(1, plugin.getConfig().getInt("history.max-matches", 135));
        while (matches.size() > max) matches.remove(matches.size() - 1);
    }

    // ── Yükleme ─────────────────────────────────────────────────────────────

    private void load() {
        matches.clear();
        for (byte[] data : store.load(TABLE)) {
            try {
                MatchRecord rec = decode(data);
                matches.add(rec);
                nextId = Math.max(nextId, rec.id + 1);
            } catch (Exception e) {
                plugin.getLogger().warning("Skipping an unreadable match record: " + e.getMessage());
            }
        }
        matches.sort((a, b) -> Integer.compare(b.id, a.id));

        // Eski sürümden kalan düz metin history.yml: bir kez şifreli depoya aktarılır.
        if (file.exists()) {
            int before = matches.size();
            importYaml();
            plugin.getLogger().info("Imported " + (matches.size() - before) + " matches from history.yml into the encrypted store.");
            store.saveNow(TABLE, encodeAll());
            File done = new File(file.getParentFile(), "history.yml.imported");
            if (!file.renameTo(done)) plugin.getLogger().warning("Could not rename history.yml; delete it by hand.");
        }
        trim();
    }

    /** Eski düz metin history.yml biçimini okur (sadece bir kerelik aktarım için). */
    private void importYaml() {

        YamlConfiguration y = YamlConfiguration.loadConfiguration(file);
        nextId = Math.max(nextId, y.getInt("next-id", 1));

        ConfigurationSection sec = y.getConfigurationSection("matches");
        if (sec == null) return;

        for (String key : sec.getKeys(false)) {
            ConfigurationSection m = sec.getConfigurationSection(key);
            if (m == null) continue;
            try {
                int id = Integer.parseInt(key);
                List<MatchRecord.PlayerRef> guardians = new ArrayList<>();
                for (String g : m.getStringList("guardians")) {
                    MatchRecord.PlayerRef ref = parseRef(g);
                    if (ref != null) guardians.add(ref);
                }
                MatchRecord rec = new MatchRecord(
                        id,
                        m.getLong("start"),
                        m.getLong("end"),
                        parseRef(m.getString("runner")),
                        parseRef(m.getString("imposter")),
                        guardians,
                        m.getString("task", "unknown"),
                        MatchRecord.Result.parse(m.getString("result", "STOPPED")));
                if (rec.runner == null || getById(id) != null) continue;
                matches.add(rec);
                nextId = Math.max(nextId, id + 1);
            } catch (Exception e) {
                plugin.getLogger().warning("Skipping broken match #" + key + " in history.yml: " + e.getMessage());
            }
        }
        matches.sort((a, b) -> Integer.compare(b.id, a.id));
    }

    private static String ref(MatchRecord.PlayerRef r) {
        return r == null ? null : r.uuid + ";" + r.name;
    }

    private static MatchRecord.PlayerRef parseRef(String s) {
        if (s == null || s.isEmpty()) return null;
        int i = s.indexOf(';');
        try {
            if (i < 0) return new MatchRecord.PlayerRef(UUID.fromString(s), null);
            return new MatchRecord.PlayerRef(UUID.fromString(s.substring(0, i)), s.substring(i + 1));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    // ── Kaydetme ────────────────────────────────────────────────────────────

    // ── İkili kayıt biçimi (şifrelenmeden önce) ─────────────────────────────

    private List<byte[]> encodeAll() {
        List<byte[]> out = new ArrayList<>(matches.size());
        for (MatchRecord m : matches) out.add(encode(m));
        return out;
    }

    private static byte[] encode(MatchRecord m) {
        try {
            java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
            java.io.DataOutputStream out = new java.io.DataOutputStream(bos);
            out.writeByte(1);
            out.writeInt(m.id);
            out.writeLong(m.startMillis);
            out.writeLong(m.endMillis);
            writeRef(out, m.runner);
            out.writeBoolean(m.imposter != null);
            if (m.imposter != null) writeRef(out, m.imposter);
            out.writeInt(m.guardians.size());
            for (MatchRecord.PlayerRef g : m.guardians) writeRef(out, g);
            out.writeUTF(m.taskKey);
            out.writeUTF(m.result.name());
            out.flush();
            return bos.toByteArray();
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static MatchRecord decode(byte[] data) throws java.io.IOException {
        java.io.DataInputStream in = new java.io.DataInputStream(new java.io.ByteArrayInputStream(data));
        int version = in.readByte();
        if (version != 1) throw new java.io.IOException("unknown record version " + version);
        int id = in.readInt();
        long start = in.readLong();
        long end = in.readLong();
        MatchRecord.PlayerRef runner = readRef(in);
        MatchRecord.PlayerRef imposter = in.readBoolean() ? readRef(in) : null;
        int n = in.readInt();
        if (n < 0 || n > 1000) throw new java.io.IOException("bad guardian count");
        List<MatchRecord.PlayerRef> guardians = new ArrayList<>(n);
        for (int i = 0; i < n; i++) guardians.add(readRef(in));
        String task = in.readUTF();
        MatchRecord.Result result = MatchRecord.Result.parse(in.readUTF());
        return new MatchRecord(id, start, end, runner, imposter, guardians, task, result);
    }

    private static void writeRef(java.io.DataOutputStream out, MatchRecord.PlayerRef r) throws java.io.IOException {
        out.writeLong(r.uuid.getMostSignificantBits());
        out.writeLong(r.uuid.getLeastSignificantBits());
        out.writeUTF(r.name);
    }

    private static MatchRecord.PlayerRef readRef(java.io.DataInputStream in) throws java.io.IOException {
        return new MatchRecord.PlayerRef(new UUID(in.readLong(), in.readLong()), in.readUTF());
    }

    private void saveAsync() {
        store.saveAsync(TABLE, encodeAll());   // anlık görüntü ana thread'de alınır
    }

    /** Kapanışta senkron kayıt. */
    public void saveNow() {
        store.saveNow(TABLE, encodeAll());
    }

    /** Tüm geçmişi siler; silinen maç sayısını döndürür. */
    public int clear() {
        int count = matches.size();
        matches.clear();
        saveAsync();
        return count;
    }
}
