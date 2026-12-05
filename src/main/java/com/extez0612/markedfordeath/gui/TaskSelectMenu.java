package com.extez0612.markedfordeath.gui;

import com.extez0612.markedfordeath.MarkedForDeath;
import com.extez0612.markedfordeath.managers.LangManager;
import com.extez0612.markedfordeath.managers.TaskManager;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;

import java.util.List;

/**
 * /mfd selecttaskgui — sonraki maçın görevini seçme menüsü (tek seferlik).
 *
 *   Satır 0 : kenar
 *   Satır 1 : 7 görev (10-16)
 *   Satır 2 : 7 görev (19-25)
 *   Satır 3 : 1 görev, ortada (31)
 *   Satır 4 : kenar + [Rastgele=40]
 *
 * Seçili görev parlar ve tekrar tıklanınca seçim kalkar.
 */
public final class TaskSelectMenu implements ClickableMenu {

    public static final String ADMIN = "markedfordeath.admin";

    private static final int SIZE = 45;
    private static final int[] TASK_SLOTS = {10, 11, 12, 13, 14, 15, 16, 19, 20, 21, 22, 23, 24, 25, 31};
    private static final int SLOT_RANDOM = 40;

    private final MarkedForDeath plugin;
    private final Player viewer;
    private final Inventory inventory;

    private TaskSelectMenu(MarkedForDeath plugin, Player viewer) {
        this.plugin = plugin;
        this.viewer = viewer;
        this.inventory = Bukkit.createInventory(this, SIZE, plugin.getLangManager().getRaw(viewer, "taskgui.title"));
        render();
    }

    public static final String LOCK = "task-select";

    public static void open(MarkedForDeath plugin, Player p) {
        String busy = MenuLock.busyBy(LOCK, p);
        if (busy != null) {
            plugin.getLangManager().send(p, "commands.menu-busy", "{player}", busy);
            return;
        }
        TaskSelectMenu menu = new TaskSelectMenu(plugin, p);
        p.openInventory(menu.inventory);
        MenuLock.acquire(LOCK, p, menu.inventory);
    }

    @Override
    public void onClose(Player player) {
        MenuLock.release(LOCK, player);
    }

    @Override
    public Inventory getInventory() { return inventory; }

    private void render() {
        LangManager lang = plugin.getLangManager();
        TaskManager tasks = plugin.getTaskManager();
        String selected = plugin.getGameManager().getNextTaskKey();

        ItemStack border = HeadFactory.decorate(new ItemStack(Material.BLACK_STAINED_GLASS_PANE), " ", null);
        ItemStack inner  = HeadFactory.decorate(new ItemStack(Material.GRAY_STAINED_GLASS_PANE), " ", null);
        for (int i = 0; i < SIZE; i++) {
            boolean edge = i < 9 || i >= SIZE - 9 || i % 9 == 0 || i % 9 == 8;
            inventory.setItem(i, edge ? border : inner);
        }

        String[] keys = TaskManager.TASK_KEYS;
        for (int i = 0; i < keys.length && i < TASK_SLOTS.length; i++) {
            String key = keys[i];
            boolean isSelected = key.equals(selected);
            String name = lang.getRaw(viewer, isSelected ? "taskgui.task-name-selected" : "taskgui.task-name",
                    "{task}", lang.getRaw(viewer, "tasks." + key));
            List<String> lore = lang.getRawList(viewer, isSelected ? "taskgui.task-lore-selected" : "taskgui.task-lore",
                    "{id}", TaskManager.commandId(key));
            if (!tasks.isEnabled(key)) lore.addAll(lang.getRawList(viewer, "taskgui.task-disabled-lore"));

            Material m = Material.matchMaterial(TaskManager.icon(key));
            ItemStack item = HeadFactory.decorate(new ItemStack(m != null ? m : Material.PAPER), name, lore);
            if (isSelected) HeadFactory.glow(item);
            inventory.setItem(TASK_SLOTS[i], item);
        }

        inventory.setItem(SLOT_RANDOM, HeadFactory.decorate(
                new ItemStack(selected == null ? Material.ENDER_EYE : Material.ENDER_PEARL),
                lang.getRaw(viewer, selected == null ? "taskgui.random-name-selected" : "taskgui.random-name"),
                lang.getRawList(viewer, selected == null ? "taskgui.random-lore-selected" : "taskgui.random-lore")));
    }

    @Override
    public void handleClick(Player p, int slot) {
        if (!p.hasPermission(ADMIN)) {
            plugin.getLangManager().send(p, "commands.no-permission");
            Bukkit.getScheduler().runTask(plugin, p::closeInventory);
            return;
        }
        String current = plugin.getGameManager().getNextTaskKey();
        if (slot == SLOT_RANDOM) {
            if (current == null) return;
            plugin.getGameManager().setNextTaskKey(null);
            plugin.getLangManager().success(p, "commands.task-selection-cleared");
            render();
            return;
        }
        for (int i = 0; i < TASK_SLOTS.length && i < TaskManager.TASK_KEYS.length; i++) {
            if (TASK_SLOTS[i] != slot) continue;
            String key = TaskManager.TASK_KEYS[i];
            if (key.equals(current)) {
                // Seçili göreve tekrar tıklamak seçimi kaldırır.
                plugin.getGameManager().setNextTaskKey(null);
                plugin.getLangManager().success(p, "commands.task-selection-cleared");
            } else {
                plugin.getGameManager().setNextTaskKey(key);
                plugin.getLangManager().success(p, "commands.task-selected",
                        "{task}", plugin.getLangManager().getRaw(p, "tasks." + key));
            }
            render();
            return;
        }
    }
}
