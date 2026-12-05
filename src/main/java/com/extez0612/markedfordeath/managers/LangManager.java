package com.extez0612.markedfordeath.managers;

import com.extez0612.markedfordeath.MarkedForDeath;
import com.extez0612.markedfordeath.utils.TextStyle;
import org.bukkit.Sound;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Dil dosyaları (plugins/MarkedForDeath/lang/*.yml).
 *
 * Kişiye özel dil: istemci, oyun ayarlarındaki dili sunucuya "client information"
 * paketiyle bildirir; Bukkit bunu Player#getLocale() ile ("tr_tr", "en_us" ...) verir
 * ve dil değişince PlayerLocaleChangeEvent atar. Her mesaj alıcının o anki diliyle
 * üretildiği için oyuncu dilini değiştirdiği an mesajlar da değişir.
 *
 * Eşleşme: "tr_tr" → lang/tr_tr.yml, yoksa lang/tr.yml, yoksa config'teki varsayılan dil.
 */
public class LangManager {

    public static final String[] BUNDLED_LANGUAGES = {"en", "tr"};

    private final MarkedForDeath plugin;
    /** dil kodu → dosya (jar'daki sürüm varsayılan olarak bağlı). */
    private final Map<String, YamlConfiguration> languages = new HashMap<>();
    private String defaultLanguage = "en";
    private boolean perPlayer = true;
    private boolean smallCaps = false;
    /** "dil\0anahtar" → biçimlendirilmiş şablon; reload'da temizlenir. */
    private final Map<String, String> cache = new HashMap<>();

    public LangManager(MarkedForDeath plugin) {
        this.plugin = plugin;
        reload();
    }

    public void reload() {
        cache.clear();
        languages.clear();
        smallCaps = plugin.getConfig().getBoolean("ui.small-caps", false);
        perPlayer = plugin.getConfig().getBoolean("per-player-language", true);

        File dir = new File(plugin.getDataFolder(), "lang");
        File[] files = dir.listFiles((d, name) -> name.toLowerCase(Locale.ROOT).endsWith(".yml"));
        if (files != null) {
            for (File f : files) {
                String code = f.getName().substring(0, f.getName().length() - 4).toLowerCase(Locale.ROOT);
                YamlConfiguration y = YamlConfiguration.loadConfiguration(f);
                // Jar'daki güncel dosya varsayılan: diskteki eski dosyada olmayan yeni anahtarlar
                // "Missing: ..." yerine jar'daki metinle görünür.
                YamlConfiguration defaults = loadBundled(code);
                if (defaults == null) defaults = loadBundled(baseLanguage(code));
                if (defaults == null) defaults = loadBundled("en");
                if (defaults != null) y.setDefaults(defaults);
                languages.put(code, y);
            }
        }
        // Diskte hiç dosya yoksa bile gömülü diller kullanılabilsin.
        for (String code : BUNDLED_LANGUAGES) {
            if (!languages.containsKey(code)) {
                YamlConfiguration y = loadBundled(code);
                if (y != null) languages.put(code, y);
            }
        }

        defaultLanguage = plugin.getConfig().getString("language", "en").toLowerCase(Locale.ROOT);
        if (!languages.containsKey(defaultLanguage)) {
            plugin.getLogger().warning("Language file lang/" + defaultLanguage + ".yml not found, using English.");
            defaultLanguage = "en";
        }
    }

    private YamlConfiguration loadBundled(String language) {
        InputStream in = plugin.getResource("lang/" + language + ".yml");
        if (in == null) return null;
        try (Reader r = new InputStreamReader(in, StandardCharsets.UTF_8)) {
            return YamlConfiguration.loadConfiguration(r);
        } catch (Exception e) {
            return null;
        }
    }

    private static String baseLanguage(String code) {
        int i = code.indexOf('_');
        return i > 0 ? code.substring(0, i) : code;
    }

    // ── Dil seçimi ──────────────────────────────────────────────────────────

    /** Alıcının dil kodu: oyuncuysa istemci dili, değilse (konsol) varsayılan dil. */
    @SuppressWarnings("deprecation")
    public String languageOf(CommandSender to) {
        if (!perPlayer || !(to instanceof Player)) return defaultLanguage;
        String locale;
        try {
            locale = ((Player) to).getLocale();
        } catch (Throwable t) {
            return defaultLanguage;
        }
        if (locale == null || locale.isEmpty()) return defaultLanguage;
        locale = locale.toLowerCase(Locale.ROOT).replace('-', '_');
        if (languages.containsKey(locale)) return locale;
        String base = baseLanguage(locale);
        if (languages.containsKey(base)) return base;
        return defaultLanguage;
    }

    public boolean isPerPlayer() { return perPlayer; }

    private YamlConfiguration file(String language) {
        YamlConfiguration y = languages.get(language);
        return y != null ? y : languages.get(defaultLanguage);
    }

    // ── Varsayılan dil (konsol, log) ───────────────────────────────────────

    /** Prefix + message, varsayılan dil. */
    public String get(String key, String... kv) {
        return replace(format(defaultLanguage, "prefix", "&8[&cMFD&8] &r")
                + format(defaultLanguage, key, "&cMissing: " + key), kv);
    }

    /** Önek yok, varsayılan dil. */
    public String getRaw(String key, String... kv) {
        return replace(format(defaultLanguage, key, "&cMissing: " + key), kv);
    }

    public List<String> getRawList(String key, String... kv) {
        return list(defaultLanguage, key, kv);
    }

    // ── Alıcının dili ──────────────────────────────────────────────────────

    /** Prefix + message, alıcının dilinde. */
    public String get(CommandSender to, String key, String... kv) {
        String lang = languageOf(to);
        return replace(format(lang, "prefix", "&8[&cMFD&8] &r")
                + format(lang, key, "&cMissing: " + key), kv);
    }

    /** Önek yok, alıcının dilinde. */
    public String getRaw(CommandSender to, String key, String... kv) {
        return replace(format(languageOf(to), key, "&cMissing: " + key), kv);
    }

    /** Liste (eşya açıklaması), alıcının dilinde. */
    public List<String> getRawList(CommandSender to, String key, String... kv) {
        return list(languageOf(to), key, kv);
    }

    /** Kısayol: önekli mesajı alıcının dilinde gönderir. */
    public void send(CommandSender to, String key, String... kv) {
        to.sendMessage(get(to, key, kv));
    }

    /**
     * Başarı mesajı: önekli mesaj + kısa bir XP sesi (tek sefer). Kit kaydedildi,
     * geçmiş temizlendi, istatistik sıfırlandı gibi onaylanmış işlemler için.
     */
    public void success(CommandSender to, String key, String... kv) {
        send(to, key, kv);
        if (to instanceof Player) playSuccess((Player) to);
    }

    /** Sadece başarı sesi (kısa XP sesi, tek sefer). */
    public void playSuccess(Player p) {
        if (!plugin.getConfig().getBoolean("ui.success-sound", true)) return;
        try {
            p.playSound(p.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.6f, 1.2f);
        } catch (Throwable ignored) {}
    }

    // ── İç kısım ───────────────────────────────────────────────────────────

    private List<String> list(String language, String key, String... kv) {
        YamlConfiguration y = file(language);
        List<String> raw = y != null ? y.getStringList(key) : new ArrayList<>();
        if (raw.isEmpty()) {
            String single = y != null ? y.getString(key) : null;
            raw = new ArrayList<>();
            raw.add(single != null ? single : "&cMissing: " + key);
        }
        List<String> out = new ArrayList<>(raw.size());
        for (String line : raw) out.add(replace(style(line), kv));
        return out;
    }

    /** Yalnızca renk + small caps uygular (dil dosyasından gelmeyen sabit metinler için). */
    public String style(String text) {
        return TextStyle.color(smallCaps ? TextStyle.smallCaps(text) : text.replace("`", ""));
    }

    public boolean isSmallCaps() { return smallCaps; }

    private String format(String language, String key, String fallback) {
        String cacheKey = language + '\0' + key;
        String cached = cache.get(cacheKey);
        if (cached != null) return cached;
        YamlConfiguration y = file(language);
        String formatted = style(y != null ? y.getString(key, fallback) : fallback);
        cache.put(cacheKey, formatted);
        return formatted;
    }

    private static String replace(String msg, String... kv) {
        for (int i = 0; i + 1 < kv.length; i += 2) {
            msg = msg.replace(kv[i], String.valueOf(kv[i + 1]));
        }
        return msg;
    }
}
