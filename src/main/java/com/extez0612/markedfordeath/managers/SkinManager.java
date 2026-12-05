package com.extez0612.markedfordeath.managers;

import com.extez0612.markedfordeath.MarkedForDeath;
import com.extez0612.markedfordeath.utils.AsyncFileWriter;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.lang.reflect.Method;
import java.net.URL;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Oyuncuların sunucuda GÖRÜNEN skinlerini (doku adresi) skins.yml'de saklar.
 *
 * Neden: SkullMeta#setOwningPlayer sadece UUID/isim yazar, dokuyu istemci Mojang'dan
 * çözmeye çalışır. Crack (offline-mode) sunucularda UUID Mojang'da yoktur ve kafa
 * varsayılan skin görünür; premium oyuncularda da her zaman çözülmeyebilir.
 * Bunun yerine oyuncunun sunucudaki profilinden (SkinsRestorer vb. uyguladıysa o skin)
 * doku adresi okunur ve kafaya doğrudan yazılır. Böylece kafa, oyuncunun sunucuda
 * nasıl görünüyorsa öyle görünür — oyuncu çevrimdışıyken bile.
 *
 * API: Player#getPlayerProfile().getTextures().getSkin() (1.18.1+). Reflection ile
 * çağrılır; 1.17'de yoktur ve eski davranışa (setOwningPlayer) düşülür.
 */
public class SkinManager {

    private final MarkedForDeath plugin;
    private final File file;
    private final AsyncFileWriter writer;
    private final Map<UUID, String> skins = new HashMap<>();

    private static Method getProfile;
    private static Method getTextures;
    private static Method getSkin;
    private static boolean apiChecked;

    public SkinManager(MarkedForDeath plugin) {
        this.plugin = plugin;
        this.file = new File(plugin.getDataFolder(), "skins.yml");
        this.writer = new AsyncFileWriter(plugin, file);
        load();
    }

    private void load() {
        skins.clear();
        if (!file.exists()) return;
        ConfigurationSection sec = YamlConfiguration.loadConfiguration(file).getConfigurationSection("skins");
        if (sec == null) return;
        for (String key : sec.getKeys(false)) {
            try {
                skins.put(UUID.fromString(key), sec.getString(key));
            } catch (IllegalArgumentException ignored) {}
        }
    }

    /** Oyuncunun şu anki skin'ini okur ve değiştiyse kaydeder. */
    public void capture(Player p) {
        String url = readSkinUrl(p);
        if (url == null) return;
        String old = skins.put(p.getUniqueId(), url);
        if (!url.equals(old)) save();
    }

    /** Skin'i (SkinsRestorer gibi eklentiler uyguladıktan sonra) birkaç tick sonra okur. */
    public void captureLater(Player p, long ticks) {
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (p.isOnline()) capture(p);
        }, ticks);
    }

    /** Doku adresi; oyuncu çevrimiçiyse canlı okunur, değilse kayıtlı olan. Yoksa null. */
    public String getSkinUrl(UUID uuid) {
        Player online = Bukkit.getPlayer(uuid);
        if (online != null && online.isOnline()) capture(online);
        return skins.get(uuid);
    }

    private void save() {
        YamlConfiguration y = new YamlConfiguration();
        for (Map.Entry<UUID, String> e : skins.entrySet()) y.set("skins." + e.getKey(), e.getValue());
        writer.saveAsync(y.saveToString());
    }

    public static String readSkinUrl(Player p) {
        try {
            if (!apiChecked) {
                apiChecked = true;
                Class<?> profileType  = Class.forName("org.bukkit.profile.PlayerProfile");
                Class<?> texturesType = Class.forName("org.bukkit.profile.PlayerTextures");
                getProfile  = Player.class.getMethod("getPlayerProfile");
                getTextures = profileType.getMethod("getTextures");
                getSkin     = texturesType.getMethod("getSkin");
            }
            if (getProfile == null) return null;
            Object profile = getProfile.invoke(p);
            if (profile == null) return null;
            Object textures = getTextures.invoke(profile);
            Object url = textures != null ? getSkin.invoke(textures) : null;
            return url instanceof URL ? url.toString() : null;
        } catch (Throwable t) {
            return null;
        }
    }
}
