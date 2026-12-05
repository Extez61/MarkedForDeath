package com.extez0612.markedfordeath.history;

import com.extez0612.markedfordeath.MarkedForDeath;
import com.extez0612.markedfordeath.storage.SecureStore;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Oyuncu başına istatistikler (şifreli depo; eski stats.yml bir kez aktarılır). Maç geçmişinden bağımsızdır: geçmiş
 * temizlense veya max-matches ile kırpılsa da istatistikler kalır.
 * Durdurulan (/mfd stop) maçlar sayılmaz.
 */
public class StatsManager {

    public static final class Stats {
        public final UUID uuid;
        public String name;
        public int played, wins;
        public int runnerPlayed, runnerWins;
        public int imposterPlayed, imposterWins;
        public int guardianPlayed, guardianWins;
        public long lastPlayed;

        Stats(UUID uuid, String name) {
            this.uuid = uuid;
            this.name = name;
        }

        public int losses() { return played - wins; }
    }

    private final MarkedForDeath plugin;
    private final File file;
    private final SecureStore store;
    private static final String TABLE = "stats";
    private final Map<UUID, Stats> stats = new HashMap<>();

    public StatsManager(MarkedForDeath plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "stats.yml");
        this.store = plugin.getSecureStore();
        load();
    }

    public boolean isEnabled() {
        return plugin.getConfig().getBoolean("stats.enabled", true);
    }

    // ── Kayıt ───────────────────────────────────────────────────────────────

    public void record(MatchRecord m) {
        if (!isEnabled() || m.result == MatchRecord.Result.STOPPED) return;
        boolean runnerWon = m.result.runnerWon;

        Stats r = of(m.runner);
        r.runnerPlayed++;
        if (runnerWon) r.runnerWins++;
        count(r, runnerWon, m.endMillis);

        if (m.imposter != null) {
            Stats i = of(m.imposter);
            i.imposterPlayed++;
            if (runnerWon) i.imposterWins++;
            count(i, runnerWon, m.endMillis);
        }
        for (MatchRecord.PlayerRef g : m.guardians) {
            Stats s = of(g);
            s.guardianPlayed++;
            if (!runnerWon) s.guardianWins++;
            count(s, !runnerWon, m.endMillis);
        }
        save();
    }

    private static void count(Stats s, boolean won, long when) {
        s.played++;
        if (won) s.wins++;
        s.lastPlayed = Math.max(s.lastPlayed, when);
    }

    private Stats of(MatchRecord.PlayerRef ref) {
        Stats s = stats.computeIfAbsent(ref.uuid, u -> new Stats(u, ref.name));
        s.name = ref.name;   // isim değişmiş olabilir
        return s;
    }

    // ── Okuma ───────────────────────────────────────────────────────────────

    public Stats get(UUID uuid) { return stats.get(uuid); }

    /** Galibiyet, sonra maç sayısı, sonra isim sırasıyla. */
    public List<Stats> sorted() {
        List<Stats> list = new ArrayList<>(stats.values());
        list.sort((a, b) -> {
            if (a.wins != b.wins) return Integer.compare(b.wins, a.wins);
            if (a.played != b.played) return Integer.compare(b.played, a.played);
            return a.name.compareToIgnoreCase(b.name);
        });
        return list;
    }

    public Stats findByName(String name) {
        for (Stats s : stats.values()) if (s.name.equalsIgnoreCase(name)) return s;
        return null;
    }

    public List<String> names() {
        List<String> out = new ArrayList<>();
        for (Stats s : stats.values()) out.add(s.name);
        return out;
    }

    // ── Sıfırlama ───────────────────────────────────────────────────────────

    public boolean reset(UUID uuid) {
        boolean removed = stats.remove(uuid) != null;
        if (removed) save();
        return removed;
    }

    public int resetAll() {
        int count = stats.size();
        stats.clear();
        save();
        return count;
    }

    // ── Dosya ───────────────────────────────────────────────────────────────

    private void load() {
        stats.clear();
        for (byte[] data : store.load(TABLE)) {
            try {
                Stats st = decode(data);
                stats.put(st.uuid, st);
            } catch (Exception e) {
                plugin.getLogger().warning("Skipping an unreadable stats record: " + e.getMessage());
            }
        }
        // Eski sürümden kalan düz metin stats.yml: bir kez şifreli depoya aktarılır.
        if (file.exists()) {
            importYaml();
            plugin.getLogger().info("Imported stats.yml into the encrypted store.");
            store.saveNow(TABLE, encodeAll());
            File done = new File(file.getParentFile(), "stats.yml.imported");
            if (!file.renameTo(done)) plugin.getLogger().warning("Could not rename stats.yml; delete it by hand.");
        }
    }

    private void importYaml() {
        ConfigurationSection sec = YamlConfiguration.loadConfiguration(file).getConfigurationSection("players");
        if (sec == null) return;
        for (String key : sec.getKeys(false)) {
            ConfigurationSection c = sec.getConfigurationSection(key);
            if (c == null) continue;
            try {
                Stats s = new Stats(UUID.fromString(key), c.getString("name", "?"));
                s.played         = c.getInt("played");
                s.wins           = c.getInt("wins");
                s.runnerPlayed   = c.getInt("runner.played");
                s.runnerWins     = c.getInt("runner.wins");
                s.imposterPlayed = c.getInt("imposter.played");
                s.imposterWins   = c.getInt("imposter.wins");
                s.guardianPlayed = c.getInt("guardian.played");
                s.guardianWins   = c.getInt("guardian.wins");
                s.lastPlayed     = c.getLong("last-played");
                stats.putIfAbsent(s.uuid, s);
            } catch (IllegalArgumentException e) {
                plugin.getLogger().warning("Skipping broken entry " + key + " in stats.yml");
            }
        }
    }

    private List<byte[]> encodeAll() {
        List<byte[]> out = new ArrayList<>(stats.size());
        for (Stats st : stats.values()) out.add(encode(st));
        return out;
    }

    private static byte[] encode(Stats s) {
        try {
            java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
            java.io.DataOutputStream out = new java.io.DataOutputStream(bos);
            out.writeByte(1);
            out.writeLong(s.uuid.getMostSignificantBits());
            out.writeLong(s.uuid.getLeastSignificantBits());
            out.writeUTF(s.name);
            out.writeInt(s.played);
            out.writeInt(s.wins);
            out.writeInt(s.runnerPlayed);
            out.writeInt(s.runnerWins);
            out.writeInt(s.imposterPlayed);
            out.writeInt(s.imposterWins);
            out.writeInt(s.guardianPlayed);
            out.writeInt(s.guardianWins);
            out.writeLong(s.lastPlayed);
            out.flush();
            return bos.toByteArray();
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Stats decode(byte[] data) throws java.io.IOException {
        java.io.DataInputStream in = new java.io.DataInputStream(new java.io.ByteArrayInputStream(data));
        int version = in.readByte();
        if (version != 1) throw new java.io.IOException("unknown record version " + version);
        Stats s = new Stats(new UUID(in.readLong(), in.readLong()), in.readUTF());
        s.played         = in.readInt();
        s.wins           = in.readInt();
        s.runnerPlayed   = in.readInt();
        s.runnerWins     = in.readInt();
        s.imposterPlayed = in.readInt();
        s.imposterWins   = in.readInt();
        s.guardianPlayed = in.readInt();
        s.guardianWins   = in.readInt();
        s.lastPlayed     = in.readLong();
        return s;
    }

    private void save() {
        store.saveAsync(TABLE, encodeAll());
    }

    public void saveNow() {
        store.saveNow(TABLE, encodeAll());
    }
}
