package com.extez0612.markedfordeath.commands;

import com.extez0612.markedfordeath.MarkedForDeath;
import com.extez0612.markedfordeath.gui.ConfirmMenu;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.persistence.PersistentDataType;
import com.extez0612.markedfordeath.utils.ViaHook;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.command.*;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.*;

public class KitEditCommand implements CommandExecutor, TabCompleter {

    public static final String PERMISSION = "markedfordeath.kitedit";

    private final MarkedForDeath plugin;
    private final Map<UUID, String> editing = new HashMap<>();

    public KitEditCommand(MarkedForDeath plugin) { this.plugin = plugin; }

    public boolean isEditing(Player p)     { return editing.containsKey(p.getUniqueId()); }
    public boolean isEditing(UUID uuid)    { return editing.containsKey(uuid); }
    public String  getEditingKit(Player p) { return editing.get(p.getUniqueId()); }

    /**
     * Herkesi düzenleme modundan çıkarır: kitleri kaydeder ve asıl envanterleri
     * geri yükler. Eklenti kapanırken çağrılır.
     */
    public void leaveAll() {
        for (Map.Entry<UUID, String> entry : new HashMap<>(editing).entrySet()) {
            Player p = Bukkit.getPlayer(entry.getKey());
            if (p != null && p.isOnline()) {
                dropEditState(p);
                plugin.getKitManager().saveKit(entry.getValue(), p.getInventory());
                plugin.getBackupManager().restore(p);
                plugin.getLangManager().success(p, "commands.kitedit-leave");
            }
        }
        editing.clear();
    }

    /**
     * Oyuncu sunucudan çıkarken çağrılır. Kiti kaydeder ve asıl envanteri
     * GERİ YÜKLER — oyuncu verisi quit event'inden SONRA diske yazıldığı için
     * geri yükleme kalıcı olur; aksi halde oyuncu Creative modda ve kit
     * eşyalarıyla kalır, asıl envanteri kaybolurdu.
     */
    /**
     * Creative'de imleçte tutulan eşya düzenleme bitince Survival'a taşınmasın (dupe):
     * imleç silinir, açık pencere kapatılır (2x2 üretim ızgarası envantere döner,
     * ardından envanter yedekten tamamen yeniden yazılır).
     */
    private static void dropEditState(Player p) {
        try {
            p.setItemOnCursor(null);
            p.closeInventory();
        } catch (Throwable ignored) {}
    }

    public void forceLeave(Player p) {
        dropEditState(p);
        String kit = editing.remove(p.getUniqueId());
        if (kit != null) {
            plugin.getKitManager().saveKit(kit, p.getInventory());
            plugin.getBackupManager().restore(p);
        }
    }

    // ── Public API (used by GUI) ───────────────────────────────────────────

    /**
     * Belirli bir kiti düzenleyen oyuncunun adını döner; yoksa null.
     * Çevrimdışı oyuncuları temizler.
     */
    public String getEditorNameForKit(String kitType) {
        for (Map.Entry<UUID, String> entry : new HashMap<>(editing).entrySet()) {
            if (!kitType.equals(entry.getValue())) continue;
            Player editor = Bukkit.getPlayer(entry.getKey());
            if (editor == null || !editor.isOnline()) {
                editing.remove(entry.getKey());
                continue;
            }
            return editor.getName();
        }
        return null;
    }

    private NamespacedKey oldClientAckKey;

    private NamespacedKey oldClientAckKey() {
        if (oldClientAckKey == null) oldClientAckKey = new NamespacedKey(plugin, "kitedit_oldclient_ack");
        return oldClientAckKey;
    }

    /** Eski istemci uyarısı: onaylanırsa bir daha gösterilmez (oyuncu verisinde saklanır). */
    private void openOldClientWarning(Player p, String kitType) {
        com.extez0612.markedfordeath.managers.LangManager lang = plugin.getLangManager();
        String client = ViaHook.versionName(p);
        String server = ViaHook.versionName(ViaHook.getServerProtocol());
        ItemStack info = com.extez0612.markedfordeath.gui.HeadFactory.decorate(new ItemStack(Material.PAPER),
                lang.getRaw(p, "gui.oldclient-info"),
                lang.getRawList(p, "gui.oldclient-info-lore", "{client}", client, "{server}", server));
        ConfirmMenu.open(plugin, p, lang.getRaw(p, "gui.oldclient-title"), info,
                lang.getRaw(p, "gui.oldclient-confirm"), lang.getRawList(p, "gui.oldclient-confirm-lore"),
                pl -> {
                    pl.getPersistentDataContainer().set(oldClientAckKey(), PersistentDataType.BYTE, (byte) 1);
                    enterEditMode(pl, kitType);
                },
                null);
    }

    public void enterEditMode(Player p, String kitType) {
        if (!p.hasPermission(PERMISSION)) {
            p.sendMessage(plugin.getLangManager().get(p, "commands.no-permission"));
            return;
        }

        if (editing.containsKey(p.getUniqueId())) {
            String current = editing.get(p.getUniqueId());
            if (current.equals(kitType)) {
                p.sendMessage(plugin.getLangManager().get(p, 
                        "commands.kitedit-already-editing", "{kit}", current));
            } else {
                p.sendMessage(plugin.getLangManager().get(p, 
                        "commands.kitedit-switch-blocked", "{kit}", current));
            }
            return;
        }

        // Aktif bir oyunun katılımcısı/izleyicisi kit düzenleyemez (Creative + kit eşyası istismarı).
        if (plugin.getGameManager().isInvolved(p)) {
            p.sendMessage(plugin.getLangManager().get(p, "commands.kitedit-in-game"));
            return;
        }

        // Sadece aynı kit başkası tarafından düzenleniyorsa engelle
        String editorName = getEditorNameForKit(kitType);
        if (editorName != null) {
            p.sendMessage(plugin.getLangManager().get(p, 
                    "commands.kitedit-busy", "{player}", editorName));
            return;
        }

        // Sunucudan eski istemci (ViaBackwards): Creative envanteri yeni eşyaları/verileri
        // taşıyamayabilir. Engellemek yerine bir kez uyarı ekranı gösterilir; onaylayınca
        // bir daha sorulmaz (onay oyuncunun verisinde saklanır).
        if (plugin.getConfig().getBoolean("compatibility.old-client-kitedit-warning", true)
                && ViaHook.isOlderThanServer(p)
                && !p.getPersistentDataContainer().has(oldClientAckKey(), PersistentDataType.BYTE)) {
            openOldClientWarning(p, kitType);
            return;
        }

        // Önceki bir oturumdan kalmış yedek varsa önce onu geri ver (üzerine yazıp kaybetmemek için).
        plugin.getBackupManager().restore(p);

        if (!plugin.getBackupManager().save(p)) {
            p.sendMessage(plugin.getLangManager().get(p, "commands.kitedit-backup-failed"));
            return;
        }
        editing.put(p.getUniqueId(), kitType);

        p.getInventory().clear();
        Map<Integer, ItemStack> kit = plugin.getKitManager().getKit(kitType);
        for (Map.Entry<Integer, ItemStack> e : kit.entrySet()) {
            plugin.getKitManager().placeItem(p.getInventory(), e.getKey(), e.getValue());
        }

        p.setGameMode(GameMode.CREATIVE);
        p.updateInventory();
        plugin.getLangManager().success(p, 
                "commands.kitedit-enter", "{kit}", kitType);
    }

    /**
     * Oyuncuyu kit düzenleme modundan çıkarır, kiti kaydeder ve envanteri geri yükler.
     */
    public void leaveEditMode(Player p) {
        if (!editing.containsKey(p.getUniqueId())) {
            p.sendMessage(plugin.getLangManager().get(p, "commands.kitedit-not-editing"));
            return;
        }
        dropEditState(p);
        String kit = editing.remove(p.getUniqueId());
        plugin.getKitManager().saveKit(kit, p.getInventory());
        plugin.getBackupManager().restore(p);
        plugin.getLangManager().success(p, "commands.kitedit-leave");
    }

    // ── Command handler ────────────────────────────────────────────────────

    @Override
    public boolean onCommand(CommandSender sender, Command cmd,
                             String label, String[] args) {
        if (!(sender instanceof Player)) {
            sender.sendMessage(plugin.getLangManager().get(sender, "commands.player-only"));
            return true;
        }
        Player p = (Player) sender;

        if (!p.hasPermission(PERMISSION)) {
            p.sendMessage(plugin.getLangManager().get(p, "commands.no-permission"));
            return true;
        }
        if (args.length == 0) {
            p.sendMessage(plugin.getLangManager().get(p, "commands.kitedit-usage"));
            return true;
        }

        // ── Leave ──────────────────────────────────────────────────────────
        if (args[0].equalsIgnoreCase("leave")) {
            leaveEditMode(p);
            return true;
        }

        // ── Kit tipini çöz ─────────────────────────────────────────────────
        final String kitType;
        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "runner":              kitType = "runner";   break;
            case "guardians":
            case "guardian":            kitType = "guardian"; break;
            case "imposter":            kitType = "imposter"; break;
            default:
                p.sendMessage(plugin.getLangManager().get(p, "commands.kitedit-usage"));
                return true;
        }

        enterEditMode(p, kitType);
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command cmd,
                                      String alias, String[] args) {
        if (!(sender instanceof Player) || !sender.hasPermission(PERMISSION)) {
            return Collections.emptyList();
        }

        if (args.length == 1) {
            String q = args[0].toLowerCase(Locale.ROOT);
            List<String> list = new ArrayList<>(Arrays.asList(
                    "runner", "guardians", "imposter", "leave"));
            list.removeIf(s -> !s.startsWith(q));
            return list;
        }
        return Collections.emptyList();
    }
}
