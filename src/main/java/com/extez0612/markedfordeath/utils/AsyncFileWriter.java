package com.extez0612.markedfordeath.utils;

import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

/**
 * Bir veri dosyasını ana thread'i dondurmadan yazar.
 * Metin ana thread'de hazırlanır; yazma ayrı thread'de, önce .tmp dosyasına sonra
 * atomik taşıma ile yapılır. Sıra numarası eski bir anlık görüntünün yenisinin
 * üzerine yazmasını engeller.
 */
public final class AsyncFileWriter {

    private final Plugin plugin;
    private final File file;
    private final Object lock = new Object();
    private long seq = 0;
    private long written = -1;

    public AsyncFileWriter(Plugin plugin, File file) {
        this.plugin = plugin;
        this.file = file;
    }

    public void saveAsync(String data) {
        final long s = ++seq;
        if (!plugin.isEnabled()) {
            write(data, s);
            return;
        }
        Bukkit.getScheduler().runTaskAsynchronously(plugin, () -> write(data, s));
    }

    public void saveNow(String data) {
        write(data, ++seq);
    }

    private void write(String data, long s) {
        synchronized (lock) {
            if (s <= written) return;
            written = s;
            try {
                File dir = file.getParentFile();
                if (dir != null && !dir.exists()) dir.mkdirs();
                File tmp = new File(dir, file.getName() + ".tmp");
                Files.write(tmp.toPath(), data.getBytes(StandardCharsets.UTF_8));
                Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException e) {
                plugin.getLogger().warning("Could not save " + file.getName() + ": " + e.getMessage());
            }
        }
    }
}
