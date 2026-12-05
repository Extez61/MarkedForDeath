package com.extez0612.markedfordeath.gui;

import com.extez0612.markedfordeath.MarkedForDeath;
import com.extez0612.markedfordeath.managers.LangManager;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * /mfd selectrunnergui — sonraki maçın Runner'ını oyuncu kafalarından seçme.
 *
 *   0-44 : çevrimiçi oyuncular (isme göre), seçili olan parlar
 *   45   : önceki sayfa      49 : Rastgele Runner      53 : sonraki sayfa
 *
 * Aynı anda tek yönetici kullanabilir (MenuLock).
 */
public final class RunnerSelectMenu implements ClickableMenu {

    public static final String LOCK = "runner-select";
    public static final String ADMIN = "markedfordeath.admin";

    private static final int SIZE = 54;
    private static final int PER_PAGE = 45;
    private static final int SLOT_PREV = 45;
    private static final int SLOT_RANDOM = 49;
    private static final int SLOT_NEXT = 53;

    private final MarkedForDeath plugin;
    private final Player viewer;
    private final Inventory inventory;
    private int page = 0;
    /** Ekranda gösterilen sıralı oyuncu listesi (tıklanan slotu oyuncuya eşlemek için). */
    private List<UUID> shown = new ArrayList<>();

    private RunnerSelectMenu(MarkedForDeath plugin, Player viewer) {
        this.plugin = plugin;
        this.viewer = viewer;
        this.inventory = Bukkit.createInventory(this, SIZE, plugin.getLangManager().getRaw(viewer, "runnergui.title"));
        render();
    }

    public static void open(MarkedForDeath plugin, Player p) {
        if (plugin.getGameManager().isActive() || plugin.getGameManager().isEnding()) {
            plugin.getLangManager().send(p, "commands.selectrunner-in-game");
            return;
        }
        String busy = MenuLock.busyBy(LOCK, p);
        if (busy != null) {
            plugin.getLangManager().send(p, "commands.menu-busy", "{player}", busy);
            return;
        }
        RunnerSelectMenu menu = new RunnerSelectMenu(plugin, p);
        p.openInventory(menu.inventory);
        MenuLock.acquire(LOCK, p, menu.inventory);
    }

    @Override
    public Inventory getInventory() { return inventory; }

    @Override
    public void onClose(Player player) {
        MenuLock.release(LOCK, player);
    }

    private void render() {
        LangManager lang = plugin.getLangManager();
        inventory.clear();

        List<Player> players = new ArrayList<>(Bukkit.getOnlinePlayers());
        players.sort((a, b) -> a.getName().compareToIgnoreCase(b.getName()));
        shown = new ArrayList<>();
        for (Player p : players) shown.add(p.getUniqueId());

        int pages = Math.max(1, (shown.size() + PER_PAGE - 1) / PER_PAGE);
        if (page >= pages) page = pages - 1;
        UUID selected = plugin.getGameManager().getRunnerUUID();

        int start = page * PER_PAGE;
        for (int i = 0; i < PER_PAGE && start + i < players.size(); i++) {
            Player p = players.get(start + i);
            boolean isSelected = p.getUniqueId().equals(selected);
            List<String> lore = lang.getRawList(viewer, isSelected ? "runnergui.player-lore-selected" : "runnergui.player-lore");
            if (plugin.getKitEditCommand().isEditing(p)) lore.addAll(lang.getRawList(viewer, "runnergui.editing-lore"));
            ItemStack head = plugin.getHeadFactory().playerHead(p.getUniqueId(), p.getName(),
                    lang.getRaw(viewer, isSelected ? "runnergui.player-name-selected" : "runnergui.player-name",
                            "{player}", p.getName()), lore);
            if (isSelected) HeadFactory.glow(head);
            inventory.setItem(i, head);
        }

        ItemStack bar = HeadFactory.decorate(new ItemStack(Material.BLACK_STAINED_GLASS_PANE), " ", null);
        for (int s = PER_PAGE; s < SIZE; s++) inventory.setItem(s, bar);

        String pageText = (page + 1) + "/" + pages;
        if (page > 0) {
            inventory.setItem(SLOT_PREV, HeadFactory.decorate(new ItemStack(Material.ARROW),
                    lang.getRaw(viewer, "history.prev"), lang.getRawList(viewer, "history.page-lore", "{page}", pageText)));
        }
        if (page + 1 < pages) {
            inventory.setItem(SLOT_NEXT, HeadFactory.decorate(new ItemStack(Material.ARROW),
                    lang.getRaw(viewer, "history.next"), lang.getRawList(viewer, "history.page-lore", "{page}", pageText)));
        }
        boolean random = selected == null;
        inventory.setItem(SLOT_RANDOM, HeadFactory.decorate(new ItemStack(random ? Material.ENDER_EYE : Material.ENDER_PEARL),
                lang.getRaw(viewer, random ? "runnergui.random-name-selected" : "runnergui.random-name"),
                lang.getRawList(viewer, random ? "runnergui.random-lore-selected" : "runnergui.random-lore")));
    }

    @Override
    public void handleClick(Player p, int slot) {
        LangManager lang = plugin.getLangManager();
        if (!p.hasPermission(ADMIN)) {
            lang.send(p, "commands.no-permission");
            Bukkit.getScheduler().runTask(plugin, p::closeInventory);
            return;
        }
        UUID selected = plugin.getGameManager().getRunnerUUID();

        if (slot == SLOT_PREV && page > 0) {
            page--;
            render();
        } else if (slot == SLOT_NEXT && (page + 1) * PER_PAGE < shown.size()) {
            page++;
            render();
        } else if (slot == SLOT_RANDOM) {
            if (selected == null) return;
            if (plugin.getGameManager().clearRunner(p)) lang.success(p, "commands.runner-cleared");
            render();
        } else if (slot >= 0 && slot < PER_PAGE) {
            int index = page * PER_PAGE + slot;
            if (index >= shown.size()) return;
            UUID target = shown.get(index);
            Player t = Bukkit.getPlayer(target);
            if (target.equals(selected)) {
                // Seçili oyuncuya tekrar tıklamak seçimi kaldırır.
                if (plugin.getGameManager().clearRunner(p)) lang.success(p, "commands.runner-cleared");
            } else if (t == null || !t.isOnline()) {
                lang.send(p, "commands.player-not-found", "{player}", "?");
            } else if (plugin.getGameManager().setRunner(p, t)) {
                lang.playSuccess(p);   // "Runner seçildi" mesajı zaten herkese gider
            }
            render();
        }
    }
}
