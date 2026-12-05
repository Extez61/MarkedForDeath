package com.extez0612.markedfordeath.utils;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.Locale;
import java.util.UUID;
import java.util.logging.Logger;

/**
 * İsteğe bağlı ViaVersion / ViaBackwards / ViaRewind entegrasyonu.
 *
 * Derleme bağımlılığı yoktur; tamamen reflection ile çalışır. ViaVersion yüklü değilse
 * her oyuncu sunucunun kendi sürümüyle bağlanıyor kabul edilir ve hiçbir şey değişmez.
 *
 * Kullanılan API (ViaVersion 4.x ve 5.x'te ortak):
 *   Via.getAPI()                         → ViaAPI
 *   ViaAPI#getPlayerVersion(UUID)        → int (bağlı değilse -1)
 *   ViaAPI#getServerVersion()            → ServerProtocolVersion
 *   ProtocolVersion.getProtocol(int)     → ProtocolVersion (#getName)
 */
public final class ViaHook {

    private ViaHook() {}

    /** 1.17'nin protokol numarası. Bunun altındaki istemcilerde ViaBackwards envanter senkron sorunları bildiriyor. */
    public static final int PROTOCOL_1_17 = 755;

    private static boolean enabled;
    private static Object api;
    private static Method getPlayerVersion;
    private static Method getProtocol;     // static ProtocolVersion getProtocol(int)
    private static Method protocolName;    // ProtocolVersion#getName()
    private static int serverProtocol = -1;
    private static String viaVersion = "";
    private static boolean backwards;
    private static boolean rewind;

    public static void init(Logger log) {
        enabled = false;
        Plugin via = Bukkit.getPluginManager().getPlugin("ViaVersion");
        if (via == null || !via.isEnabled()) return;
        try {
            ClassLoader cl = via.getClass().getClassLoader();
            Class<?> viaClass    = Class.forName("com.viaversion.viaversion.api.Via", true, cl);
            Class<?> apiClass    = Class.forName("com.viaversion.viaversion.api.ViaAPI", true, cl);
            Class<?> protoClass  = Class.forName("com.viaversion.viaversion.api.protocol.version.ProtocolVersion", true, cl);

            api = viaClass.getMethod("getAPI").invoke(null);
            getPlayerVersion = apiClass.getMethod("getPlayerVersion", UUID.class);
            getProtocol  = protoClass.getMethod("getProtocol", int.class);
            protocolName = protoClass.getMethod("getName");
            serverProtocol = readServerProtocol(apiClass, cl);
            try {
                viaVersion = String.valueOf(apiClass.getMethod("getVersion").invoke(api));
            } catch (Throwable ignored) {
                viaVersion = via.getDescription().getVersion();
            }
            enabled = true;
        } catch (Throwable t) {
            log.warning("ViaVersion found but its API could not be used (" + t.getClass().getSimpleName()
                    + "). Client version features are disabled.");
            return;
        }

        backwards = isPluginEnabled("ViaBackwards");
        rewind    = isPluginEnabled("ViaRewind");
        log.info("ViaVersion " + viaVersion + " hooked"
                + (backwards ? " + ViaBackwards" : "")
                + (rewind ? " + ViaRewind" : "")
                + " (server protocol: " + versionName(serverProtocol) + ").");
    }

    /** ServerProtocolVersion: 5.x'te highestSupportedProtocolVersion(), 4.x'te highestSupportedVersion(). */
    private static int readServerProtocol(Class<?> apiClass, ClassLoader cl) {
        try {
            Object spv = apiClass.getMethod("getServerVersion").invoke(api);
            Class<?> spvClass = Class.forName(
                    "com.viaversion.viaversion.api.protocol.version.ServerProtocolVersion", true, cl);
            try {
                Object pv = spvClass.getMethod("highestSupportedProtocolVersion").invoke(spv);
                return (int) pv.getClass().getMethod("getVersion").invoke(pv);
            } catch (NoSuchMethodException e) {
                return (int) spvClass.getMethod("highestSupportedVersion").invoke(spv);
            }
        } catch (Throwable t) {
            return -1;
        }
    }

    private static boolean isPluginEnabled(String name) {
        Plugin p = Bukkit.getPluginManager().getPlugin(name);
        return p != null && p.isEnabled();
    }

    public static boolean isEnabled()      { return enabled; }
    public static boolean hasBackwards()   { return enabled && backwards; }
    public static int getServerProtocol()  { return serverProtocol; }

    /** Oyuncunun istemci protokolü; ViaVersion yoksa veya bilinmiyorsa -1. */
    public static int getProtocol(Player p) {
        if (!enabled) return -1;
        try {
            return (int) getPlayerVersion.invoke(api, p.getUniqueId());
        } catch (Throwable t) {
            return -1;
        }
    }

    /**
     * Oyuncu sunucudan daha eski bir istemciyle mi bağlı (ViaBackwards/ViaRewind üzerinden)?
     * Snapshot protokolleri (çok büyük sayılar) ve bilinmeyen değerler "eski değil" sayılır.
     */
    public static boolean isOlderThanServer(Player p) {
        int client = getProtocol(p);
        return client > 0 && serverProtocol > 0 && client < serverProtocol && client < 0x40000000;
    }

    /** 1.17'den eski istemci mi (ViaBackwards envanter senkron uyarısı)? */
    public static boolean isBelow(Player p, int protocol) {
        int client = getProtocol(p);
        return client > 0 && client < protocol;
    }

    /**
     * Eski istemcilerde iptal edilen menü tıklamaları imlece "hayalet" eşya bırakabilir.
     * Bir tick sonra envanteri yeniden gönderir.
     */
    public static void resyncIfOld(org.bukkit.plugin.java.JavaPlugin plugin, Player p) {
        if (!enabled || !plugin.getConfig().getBoolean("compatibility.resync-old-client-menus", true)) return;
        if (!isOlderThanServer(p) && !isBelow(p, PROTOCOL_1_17)) return;
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (p.isOnline()) p.updateInventory();
        });
    }

    /** "1.21.4" gibi okunur sürüm adı; bulunamazsa "protocol 769". */
    public static String versionName(int protocol) {
        if (protocol <= 0) return "?";
        if (enabled) {
            try {
                Object pv = getProtocol.invoke(null, protocol);
                Object name = protocolName.invoke(pv);
                if (name != null && !String.valueOf(name).toLowerCase(Locale.ROOT).contains("unknown")) {
                    return String.valueOf(name);
                }
            } catch (Throwable ignored) {}
        }
        return "protocol " + protocol;
    }

    public static String versionName(Player p) {
        return versionName(getProtocol(p));
    }
}
