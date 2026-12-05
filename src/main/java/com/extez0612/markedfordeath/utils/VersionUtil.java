package com.extez0612.markedfordeath.utils;

import org.bukkit.entity.Player;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.potion.PotionType;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Sürümler arası uyumluluk katmanı (1.17 → 26.x).
 *
 * Kural: Bir sürümde bulunmayan ya da kaldırılmış olabilecek her API'ye
 * yalnızca reflection ile dokunulur. Bu sayede eklenti eski API'ye karşı
 * derlenir ama yeni sunucularda da (ve tersi) sınıf yükleme hatası vermez.
 */
public final class VersionUtil {

    private VersionUtil() {}

    // ── Potion API ─────────────────────────────────────────────────────────
    // 1.20.2+ : PotionMeta#setBasePotionType / getBasePotionType
    // ≤1.20.4 : PotionMeta#setBasePotionData(PotionData)  (sonradan kaldırılmaya işaretli)

    private static final Method SET_BASE_POTION_TYPE = method(PotionMeta.class, "setBasePotionType", PotionType.class);
    private static final Method GET_BASE_POTION_TYPE = method(PotionMeta.class, "getBasePotionType");

    private static final Class<?>       POTION_DATA_CLASS = classOrNull("org.bukkit.potion.PotionData");
    private static final Constructor<?> POTION_DATA_CTOR  = POTION_DATA_CLASS == null ? null
            : ctor(POTION_DATA_CLASS, PotionType.class, boolean.class, boolean.class);
    private static final Method SET_BASE_POTION_DATA = POTION_DATA_CLASS == null ? null
            : method(PotionMeta.class, "setBasePotionData", POTION_DATA_CLASS);

    /** 1.20.5'te değişen PotionType isimleri: {eski, yeni}. */
    private static final String[][] POTION_ALIASES = {
            {"SPEED",          "SWIFTNESS"},
            {"JUMP",           "LEAPING"},
            {"INSTANT_HEAL",   "HEALING"},
            {"INSTANT_DAMAGE", "HARMING"},
            {"REGEN",          "REGENERATION"},
    };

    /**
     * kits.yml'deki potion-type / extended / upgraded alanlarını o anki sunucu
     * sürümüne uygun şekilde iksire uygular. Hem eski (SPEED) hem yeni
     * (SWIFTNESS, LONG_SWIFTNESS) isimleri kabul eder.
     *
     * @return uygulandıysa true
     */
    public static boolean applyPotion(PotionMeta meta, String typeName, boolean extended, boolean upgraded) {
        if (typeName == null || typeName.isEmpty()) return false;
        String name = typeName.trim().toUpperCase(Locale.ROOT);

        // Yeni stil "LONG_x"/"STRONG_x" verilmişse bayrakları ondan çıkar.
        if (name.startsWith("LONG_"))   { extended = true; name = name.substring(5); }
        if (name.startsWith("STRONG_")) { upgraded = true; name = name.substring(7); }

        List<String> bases = aliasesOf(name);

        // 1) Modern API: önce varyantlı (LONG_/STRONG_) tip, sonra düz tip.
        if (SET_BASE_POTION_TYPE != null) {
            if (upgraded || extended) {
                String prefix = upgraded ? "STRONG_" : "LONG_";
                for (String b : bases) {
                    PotionType pt = potionType(prefix + b);
                    if (pt != null && invoke(SET_BASE_POTION_TYPE, meta, pt)) return true;
                }
            }
            // Varyant tipi yoksa (1.20.2–1.20.4) ama eski PotionData hâlâ varsa onunla dene.
            if ((upgraded || extended) && trySetPotionData(meta, bases, extended, upgraded)) return true;

            for (String b : bases) {
                PotionType pt = potionType(b);
                if (pt != null && invoke(SET_BASE_POTION_TYPE, meta, pt)) return true;
            }
            return false;
        }

        // 2) Eski API (≤1.20.1)
        return trySetPotionData(meta, bases, extended, upgraded);
    }

    /** İksirin temel tipinin adını döndürür (yoksa null). */
    public static String getPotionTypeName(PotionMeta meta) {
        if (GET_BASE_POTION_TYPE != null) {
            try {
                Object pt = GET_BASE_POTION_TYPE.invoke(meta);
                if (pt instanceof PotionType) return ((PotionType) pt).name();
            } catch (Throwable ignored) {}
        }
        return null;
    }

    private static boolean trySetPotionData(PotionMeta meta, List<String> bases, boolean extended, boolean upgraded) {
        if (POTION_DATA_CTOR == null || SET_BASE_POTION_DATA == null) return false;
        for (String b : bases) {
            PotionType pt = potionType(b);
            if (pt == null) continue;
            try {
                Object data = POTION_DATA_CTOR.newInstance(pt, extended, upgraded);
                SET_BASE_POTION_DATA.invoke(meta, data);
                return true;
            } catch (Throwable ignored) {
                // Geçersiz kombinasyon (örn. uzatılamayan iksir) — sıradakini dene.
            }
        }
        return false;
    }

    private static List<String> aliasesOf(String name) {
        List<String> out = new ArrayList<>();
        out.add(name);
        for (String[] pair : POTION_ALIASES) {
            if (pair[0].equals(name)) out.add(pair[1]);
            if (pair[1].equals(name)) out.add(pair[0]);
        }
        return out;
    }

    private static PotionType potionType(String name) {
        try {
            return PotionType.valueOf(name);
        } catch (Throwable e) {
            return null;
        }
    }

    // ── Item meta ──────────────────────────────────────────────────────────

    public static void setUnbreakable(ItemMeta meta) {
        try {
            meta.setUnbreakable(true);
        } catch (Throwable ignored) {}
    }

    // ── Player UI ──────────────────────────────────────────────────────────

    private static volatile boolean bungeeChatAvailable = classOrNull("net.md_5.bungee.api.chat.TextComponent") != null;

    /**
     * Action bar gönderir. Spigot'ta BungeeCord Chat API'si, o yoksa (ileride
     * kaldırılırsa) Paper'ın Adventure API'si reflection ile kullanılır.
     */
    public static void sendActionBar(Player player, String legacyMessage) {
        if (bungeeChatAvailable) {
            try {
                BungeeChatBridge.sendActionBar(player, legacyMessage);
                return;
            } catch (Throwable t) {
                bungeeChatAvailable = false;
            }
        }
        AdventureBridge.sendActionBar(player, legacyMessage);
    }

    /**
     * Tıklanabilir bir link mesajı gönderir. Chat API'si yoksa düz metin + URL.
     */
    public static void sendLink(Player player, String legacyText, String url) {
        if (bungeeChatAvailable) {
            try {
                BungeeChatBridge.sendLink(player, legacyText, url);
                return;
            } catch (Throwable t) {
                bungeeChatAvailable = false;
            }
        }
        player.sendMessage(legacyText + " " + url);
    }

    @SuppressWarnings("deprecation")
    public static void sendTitle(Player player, String title, String subtitle,
                                 int fadeIn, int stay, int fadeOut) {
        try {
            player.sendTitle(title, subtitle, fadeIn, stay, fadeOut);
        } catch (Throwable ignored) {}
    }

    // ── Reflection yardımcıları ───────────────────────────────────────────

    static Class<?> classOrNull(String name) {
        try {
            return Class.forName(name);
        } catch (Throwable e) {
            return null;
        }
    }

    static Method method(Class<?> owner, String name, Class<?>... params) {
        try {
            return owner.getMethod(name, params);
        } catch (Throwable e) {
            return null;
        }
    }

    private static Constructor<?> ctor(Class<?> owner, Class<?>... params) {
        try {
            return owner.getConstructor(params);
        } catch (Throwable e) {
            return null;
        }
    }

    private static boolean invoke(Method m, Object target, Object... args) {
        try {
            m.invoke(target, args);
            return true;
        } catch (Throwable e) {
            return false;
        }
    }

    /** Ayrı sınıf: BungeeCord Chat sınıfları yalnızca gerçekten çağrıldığında yüklenir. */
    private static final class BungeeChatBridge {
        static void sendActionBar(Player player, String legacy) {
            player.spigot().sendMessage(net.md_5.bungee.api.ChatMessageType.ACTION_BAR,
                    net.md_5.bungee.api.chat.TextComponent.fromLegacyText(legacy));
        }

        @SuppressWarnings("deprecation")
        static void sendLink(Player player, String legacy, String url) {
            net.md_5.bungee.api.chat.TextComponent link =
                    new net.md_5.bungee.api.chat.TextComponent(
                            net.md_5.bungee.api.chat.TextComponent.fromLegacyText(legacy));
            link.setClickEvent(new net.md_5.bungee.api.chat.ClickEvent(
                    net.md_5.bungee.api.chat.ClickEvent.Action.OPEN_URL, url));
            link.setHoverEvent(new net.md_5.bungee.api.chat.HoverEvent(
                    net.md_5.bungee.api.chat.HoverEvent.Action.SHOW_TEXT,
                    new net.md_5.bungee.api.chat.ComponentBuilder(url).create()));
            player.spigot().sendMessage(link);
        }
    }

    /** Paper/Adventure yolu, tamamen reflection ile (Spigot'ta hiç yüklenmez). */
    private static final class AdventureBridge {
        private static final Object SERIALIZER;
        private static final Method DESERIALIZE;
        private static final Method SEND_ACTION_BAR;

        static {
            Object serializer = null;
            Method deserialize = null;
            Method send = null;
            try {
                Class<?> ser = Class.forName(
                        "net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer");
                Class<?> component = Class.forName("net.kyori.adventure.text.Component");
                serializer = ser.getMethod("legacySection").invoke(null);
                deserialize = ser.getMethod("deserialize", String.class);
                send = Player.class.getMethod("sendActionBar", component);
            } catch (Throwable ignored) {}
            SERIALIZER = serializer;
            DESERIALIZE = deserialize;
            SEND_ACTION_BAR = send;
        }

        static void sendActionBar(Player player, String legacy) {
            if (SERIALIZER == null || DESERIALIZE == null || SEND_ACTION_BAR == null) return;
            try {
                SEND_ACTION_BAR.invoke(player, DESERIALIZE.invoke(SERIALIZER, legacy));
            } catch (Throwable ignored) {}
        }
    }

    /** Hata ayıklama için: hangi API yollarının aktif olduğunu özetler. */
    public static String describe() {
        return "potion=" + (SET_BASE_POTION_TYPE != null ? "type" : POTION_DATA_CTOR != null ? "data" : "none")
                + ", chat=" + (bungeeChatAvailable ? "bungee" : "adventure");
    }
}
