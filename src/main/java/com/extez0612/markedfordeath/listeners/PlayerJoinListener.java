package com.extez0612.markedfordeath.listeners;

import com.extez0612.markedfordeath.MarkedForDeath;
import com.extez0612.markedfordeath.managers.GameManager;
import com.extez0612.markedfordeath.managers.UpdateChecker;
import com.extez0612.markedfordeath.utils.PlayerState;
import com.extez0612.markedfordeath.utils.VersionUtil;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;

public class PlayerJoinListener implements Listener {

    /** Güncelleme bildirimi, oyuncu girdikten kaç tick sonra gösterilsin (4.5s = 90 tick). */
    private static final long UPDATE_NOTICE_DELAY_TICKS = 90L;

    private final MarkedForDeath plugin;
    private final GameManager    gm;

    public PlayerJoinListener(MarkedForDeath plugin) {
        this.plugin = plugin;
        this.gm     = plugin.getGameManager();
    }

    @EventHandler(priority = EventPriority.NORMAL)
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();

        // ── Kurtarma 1: kit düzenlerken çökme/kapanma olduysa asıl envanteri geri ver ──
        if (!plugin.getKitEditCommand().isEditing(p)
                && plugin.getBackupManager().hasBackup(p.getUniqueId())) {
            if (plugin.getBackupManager().restore(p)) {
                plugin.getLangManager().success(p, "commands.kitedit-restored");
            }
        }

        // ── Kurtarma 2: önceki bir oyundan kalan (çevrimdışıyken biten) durumu temizle ──
        if (PlayerState.isMarked(p) && !gm.isInvolved(p)) {
            PlayerState.resetAfterGame(p);
        }
        if (PlayerState.isSpectatorMarked(p) && !gm.isInvolved(p)) {
            PlayerState.resetSpectator(p);
        }

        boolean isAdmin = p.isOp() || p.hasPermission("markedfordeath.admin");

        // ── Compass hint: her girişte gösterilir (kalıcı takip yok) ──────
        // Eski istemciler dil ayarını girişten hemen sonra gönderir; mesaj 1 sn bekletilir
        // ki oyuncunun kendi dilinde gelsin.
        if (isAdmin && !hasCompassPlugin()) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (p.isOnline()) p.sendMessage(plugin.getLangManager().getRaw(p, "compass-hint"));
            }, 20L);
        }

        // ── Skin: geçmiş menüsündeki kafalar için (SkinsRestorer'ın uygulamasını bekle) ──
        plugin.getSkinManager().captureLater(p, 40L);

        // ── Update notice: yeni versiyon varsa, girişten 4.5sn sonra gösterilir ──
        if (isAdmin
                && plugin.getConfig().getBoolean("update-checker.enabled", true)
                && plugin.getUpdateChecker().isUpdateAvailable()) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (p.isOnline()) sendUpdateNotice(p);
            }, UPDATE_NOTICE_DELAY_TICKS);
        }

        // ── Game in progress: put late-joiners into spectator ─────────────
        if (gm.isActive() && !gm.isPlayerInGame(p.getUniqueId())) {
            gm.addSpectator(p);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent e) {
        plugin.getSkinManager().capture(e.getPlayer());
    }

    /** OP/admin oyuncuya yeni versiyon bilgisini ve tıklanabilir indirme linkini gönderir. */
    @SuppressWarnings("deprecation")
    private void sendUpdateNotice(Player p) {
        p.sendMessage(plugin.getLangManager().get(p, "update-available",
                "{current}", plugin.getDescription().getVersion(),
                "{latest}",  plugin.getUpdateChecker().getLatestVersion()));

        VersionUtil.sendLink(p, plugin.getLangManager().getRaw(p, "update-download"),
                UpdateChecker.getDownloadUrl());
    }

    private boolean hasCompassPlugin() {
        for (Plugin pl : Bukkit.getPluginManager().getPlugins()) {
            if (pl.getName().toLowerCase(java.util.Locale.ROOT).contains("compass")) return true;
        }
        return false;
    }
}
