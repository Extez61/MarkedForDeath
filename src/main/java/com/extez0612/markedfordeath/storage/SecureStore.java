package com.extez0612.markedfordeath.storage;

import org.bukkit.plugin.Plugin;

import javax.crypto.Cipher;
import javax.crypto.Mac;
import javax.crypto.SecretKey;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.PBEKeySpec;
import javax.crypto.spec.SecretKeySpec;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Şifreli, kurcalamaya karşı korumalı kayıt deposu (maç geçmişi, istatistikler).
 *
 * ── Depolama ────────────────────────────────────────────────────────────────
 *  data/matches.db  SQLite veritabanı (sunucunun SQLite sürücüsü, ör. Paper'daki).
 *                   Sürücü yoksa aynı şifreli biçimde data/matches.dat dosyası kullanılır.
 *  data/.key        Rastgele 256-bit ana anahtar, kendisi de şifrelenmiş olarak.
 *
 *  Veritabanında okunabilir hiçbir şey yoktur: tablo adı bile anahtardan türetilmiş
 *  bir HMAC'tir; her kayıt tek bir şifreli BLOB'dur (oyuncu adı, UUID, saat... görünmez).
 *
 * ── Şifreleme ───────────────────────────────────────────────────────────────
 *  - Her kayıt AES-256-GCM ile, her yazımda yeni rastgele 96-bit IV ile şifrelenir.
 *    GCM kimlik doğrulamalıdır: tek bir bit değişse kayıt reddedilir.
 *  - Kaydın tablo ve sıra numarası ek doğrulama verisine (AAD) bağlıdır: kayıtlar
 *    başka satıra/tabloya kopyalanamaz, yer değiştirilemez.
 *  - Her tablonun şifreli bir "manifest"i vardır: kayıt sayısı + tüm şifreli kayıtların
 *    SHA-256 özeti. Kayıt silmek, eklemek veya eski bir kopyayı geri koymak tespit edilir.
 *  - Ana anahtar, PBKDF2-HMAC-SHA256 (210.000 tur) ile türetilen bir anahtarla sarılıdır.
 *
 *  Not: Sunucu dosyalarına tam erişimi olan biri depoyu silebilir; ama içeriği
 *  okuyamaz ve fark edilmeden değiştiremez.
 */
public final class SecureStore {

    private static final byte FORMAT = 1;
    private static final int IV_LEN = 12;
    private static final int TAG_BITS = 128;
    private static final int KDF_ROUNDS = 210_000;
    private static final byte[] KEY_MAGIC = {'M', 'F', 'K', 1};
    private static final byte[] FILE_MAGIC = {'M', 'F', 'D', 1};

    private final Logger log;
    private final File dir;
    private final File dbFile;
    private final File datFile;
    private final File keyFile;
    private final SecureRandom random = new SecureRandom();
    private final ExecutorService io;

    private SecretKey key;
    private byte[] macKey;
    private Connection sql;           // null → şifreli dosya
    private volatile boolean closed;

    public SecureStore(Plugin plugin) {
        this.log = plugin.getLogger();
        this.dir = new File(plugin.getDataFolder(), "data");
        this.dbFile = new File(dir, "matches.db");
        this.datFile = new File(dir, "matches.dat");
        this.keyFile = new File(dir, ".key");
        this.io = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "MarkedForDeath-Storage");
            t.setDaemon(true);
            return t;
        });
        run(this::init);
    }

    /** Anahtar kurulamadıysa depo devre dışıdır (veri okunmaz/yazılmaz, sunucu çökmez). */
    public boolean isReady() {
        return key != null;
    }

    /** "SQLite" veya "encrypted file". */
    public String backend() {
        return sql != null ? "SQLite" : "encrypted file";
    }

    // ── Açılış ──────────────────────────────────────────────────────────────

    private void init() {
        if (!dir.exists() && !dir.mkdirs()) log.warning("Could not create " + dir);
        boolean hadData = dbFile.exists() || datFile.exists();
        try {
            loadOrCreateKey(hadData);
        } catch (Exception e) {
            throw new IllegalStateException("Could not set up the storage key: " + e.getMessage(), e);
        }

        try {
            Class.forName("org.sqlite.JDBC");
            sql = DriverManager.getConnection("jdbc:sqlite:" + dbFile.getAbsolutePath());
            try (Statement st = sql.createStatement()) {
                st.execute("PRAGMA journal_mode=WAL");
                st.execute("PRAGMA synchronous=NORMAL");
                st.execute("CREATE TABLE IF NOT EXISTS v (t TEXT NOT NULL, n INTEGER NOT NULL, d BLOB NOT NULL, PRIMARY KEY (t, n))");
            }
            sql.setAutoCommit(false);
        } catch (Throwable t) {
            sql = null;
            log.warning("SQLite driver not available (" + t.getClass().getSimpleName()
                    + "), storing matches in the encrypted file data/matches.dat instead.");
        }
    }

    /**
     * Ana anahtar: rastgele 32 bayt, PBKDF2 ile türetilen bir anahtarla AES-GCM sarılı.
     * Anahtar dosyası yoksa ama veri varsa eski veri okunamaz: yenisi açılır, eskisi saklanır.
     */
    private void loadOrCreateKey(boolean hadData) throws Exception {
        if (keyFile.exists()) {
            byte[] all = Files.readAllBytes(keyFile.toPath());
            ByteBuffer b = ByteBuffer.wrap(all);
            byte[] magic = new byte[4];
            b.get(magic);
            if (!Arrays.equals(magic, KEY_MAGIC)) throw new GeneralSecurityException("bad key file");
            byte[] salt = new byte[16];
            b.get(salt);
            byte[] iv = new byte[IV_LEN];
            b.get(iv);
            byte[] wrapped = new byte[b.remaining()];
            b.get(wrapped);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, kek(salt), new GCMParameterSpec(TAG_BITS, iv));
            c.updateAAD(KEY_MAGIC);
            setMaster(c.doFinal(wrapped));
            return;
        }

        if (hadData) {
            // Anahtar silinmiş: eski şifreli veri artık çözülemez. Silmeyiz, kenara alırız.
            String stamp = String.valueOf(System.currentTimeMillis());
            for (File f : new File[]{dbFile, datFile, new File(dir, "matches.db-wal"), new File(dir, "matches.db-shm")}) {
                if (f.exists()) Files.move(f.toPath(), new File(dir, f.getName() + ".unreadable-" + stamp).toPath());
            }
            log.severe("data/.key is missing: the old match data can't be decrypted and was moved aside "
                    + "(*.unreadable-" + stamp + "). Starting with an empty history.");
        }

        byte[] master = new byte[32];
        random.nextBytes(master);
        byte[] salt = new byte[16];
        random.nextBytes(salt);
        byte[] iv = new byte[IV_LEN];
        random.nextBytes(iv);
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, kek(salt), new GCMParameterSpec(TAG_BITS, iv));
        c.updateAAD(KEY_MAGIC);
        byte[] wrapped = c.doFinal(master);

        ByteBuffer out = ByteBuffer.allocate(4 + 16 + IV_LEN + wrapped.length);
        out.put(KEY_MAGIC).put(salt).put(iv).put(wrapped);
        writeAtomic(keyFile, out.array());
        setMaster(master);
    }

    private void setMaster(byte[] master) throws GeneralSecurityException {
        // Şifreleme ve HMAC için ayrı alt anahtarlar (aynı anahtar iki işte kullanılmaz).
        key = new SecretKeySpec(hmac(master, "mfd/enc".getBytes(StandardCharsets.UTF_8)), "AES");
        macKey = hmac(master, "mfd/mac".getBytes(StandardCharsets.UTF_8));
        Arrays.fill(master, (byte) 0);
    }

    /** Anahtar şifreleme anahtarı: kodun içine dağıtılmış bir "pepper" + dosyadaki tuz. */
    private static SecretKey kek(byte[] salt) throws GeneralSecurityException {
        char[] pepper = pepper();
        try {
            PBEKeySpec spec = new PBEKeySpec(pepper, salt, KDF_ROUNDS, 256);
            byte[] k = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
            spec.clearPassword();
            return new SecretKeySpec(k, "AES");
        } finally {
            Arrays.fill(pepper, '\0');
        }
    }

    private static char[] pepper() {
        int[] a = {0x4d ^ 0x2a, 0x66 ^ 0x2a, 0x64 ^ 0x2a, 0x7e ^ 0x2a, 0x39 ^ 0x2a, 0x51 ^ 0x2a, 0x6b ^ 0x2a, 0x23 ^ 0x2a};
        int[] b = {0x76, 0x0c, 0x5e, 0x2f, 0x48, 0x31, 0x6a, 0x15, 0x3b, 0x72, 0x07, 0x54};
        char[] out = new char[a.length + b.length];
        for (int i = 0; i < a.length; i++) out[i] = (char) (a[i] ^ 0x2a);
        for (int i = 0; i < b.length; i++) out[a.length + i] = (char) (0x21 + ((b[i] * 31 + i * 7) % 94));
        return out;
    }

    // ── Genel API ───────────────────────────────────────────────────────────

    /** Bir tablonun kayıtlarını çözülmüş olarak döndürür. Kurcalanmış kayıtlar atlanır ve loglanır. */
    public List<byte[]> load(String table) {
        if (!isReady()) return new ArrayList<>();
        List<byte[]> result = call(() -> {
            List<byte[]> blobs = readBlobs(tableId(table));
            return verifyAndDecrypt(table, blobs);
        });
        return result != null ? result : new ArrayList<>();
    }

    /** Tablonun tamamını arka planda yeniden yazar (veri ana thread'de hazırlanmış olmalı). */
    public void saveAsync(String table, List<byte[]> records) {
        if (closed || !isReady()) return;
        io.submit(() -> {
            try {
                write(table, records);
            } catch (Exception e) {
                log.log(Level.WARNING, "Could not save " + table + ": " + e.getMessage());
            }
        });
    }

    /** Senkron kayıt (kapanışta). */
    public void saveNow(String table, List<byte[]> records) {
        if (closed || !isReady()) return;
        run(() -> {
            try {
                write(table, records);
            } catch (Exception e) {
                log.log(Level.WARNING, "Could not save " + table + ": " + e.getMessage());
            }
        });
    }

    public void close() {
        if (closed) return;
        closed = true;
        io.submit(() -> {
            if (sql != null) {
                try {
                    sql.close();
                } catch (SQLException ignored) {}
            }
        });
        io.shutdown();
        try {
            io.awaitTermination(10, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    // ── Şifreleme ───────────────────────────────────────────────────────────

    private byte[] seal(byte[] plain, String aad) throws GeneralSecurityException {
        byte[] iv = new byte[IV_LEN];
        random.nextBytes(iv);
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, iv));
        c.updateAAD(aad.getBytes(StandardCharsets.UTF_8));
        byte[] ct = c.doFinal(plain);
        ByteBuffer out = ByteBuffer.allocate(1 + IV_LEN + ct.length);
        out.put(FORMAT).put(iv).put(ct);
        return out.array();
    }

    private byte[] open(byte[] blob, String aad) throws GeneralSecurityException {
        if (blob.length < 1 + IV_LEN + 16 || blob[0] != FORMAT) throw new GeneralSecurityException("bad record");
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(TAG_BITS, blob, 1, IV_LEN));
        c.updateAAD(aad.getBytes(StandardCharsets.UTF_8));
        return c.doFinal(blob, 1 + IV_LEN, blob.length - 1 - IV_LEN);
    }

    private String tableId(String table) {
        try {
            byte[] h = hmac(macKey, ("table:" + table).getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 12; i++) sb.append(String.format("%02x", h[i]));
            return sb.toString();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String rowAad(String tid, int n) { return tid + ":" + n; }

    private static String metaAad(String tid) { return tid + ":manifest"; }

    private static byte[] digest(List<byte[]> blobs) throws GeneralSecurityException {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        for (byte[] b : blobs) {
            md.update(ByteBuffer.allocate(4).putInt(b.length).array());
            md.update(b);
        }
        return md.digest();
    }

    private static byte[] hmac(byte[] k, byte[] data) throws GeneralSecurityException {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(k, "HmacSHA256"));
        return mac.doFinal(data);
    }

    // ── Yazma / okuma ───────────────────────────────────────────────────────

    /** Kayıtlar + manifest (blobs[0] = manifest, sonra kayıtlar sırayla). */
    private void write(String table, List<byte[]> records) throws Exception {
        String tid = tableId(table);
        List<byte[]> rows = new ArrayList<>(records.size());
        for (int i = 0; i < records.size(); i++) rows.add(seal(records.get(i), rowAad(tid, i)));

        ByteBuffer manifest = ByteBuffer.allocate(4 + 32);
        manifest.putInt(rows.size()).put(digest(rows));
        byte[] meta = seal(manifest.array(), metaAad(tid));

        if (sql != null) {
            try {
                try (PreparedStatement del = sql.prepareStatement("DELETE FROM v WHERE t = ?")) {
                    del.setString(1, tid);
                    del.executeUpdate();
                }
                try (PreparedStatement ins = sql.prepareStatement("INSERT INTO v (t, n, d) VALUES (?, ?, ?)")) {
                    ins.setString(1, tid);
                    ins.setInt(2, -1);
                    ins.setBytes(3, meta);
                    ins.addBatch();
                    for (int i = 0; i < rows.size(); i++) {
                        ins.setString(1, tid);
                        ins.setInt(2, i);
                        ins.setBytes(3, rows.get(i));
                        ins.addBatch();
                    }
                    ins.executeBatch();
                }
                sql.commit();
            } catch (SQLException e) {
                try {
                    sql.rollback();
                } catch (SQLException ignored) {}
                throw e;
            }
        } else {
            writeFileTable(tid, meta, rows);
        }
    }

    /** null → tablo hiç yok. Değilse [manifest, kayıt0, kayıt1, ...]; manifest yoksa ilk eleman null. */
    private List<byte[]> readBlobs(String tid) throws Exception {
        if (sql != null) {
            List<byte[]> out = new ArrayList<>();
            byte[] meta = null;
            try (PreparedStatement q = sql.prepareStatement("SELECT n, d FROM v WHERE t = ? ORDER BY n")) {
                q.setString(1, tid);
                try (ResultSet rs = q.executeQuery()) {
                    int expected = 0;
                    boolean any = false;
                    while (rs.next()) {
                        any = true;
                        int n = rs.getInt(1);
                        byte[] d = rs.getBytes(2);
                        if (n == -1) { meta = d; continue; }
                        // Silinmiş satır (sırada boşluk) → boş kayıt: doğrulama düşer, tespit edilir.
                        while (expected < n) { out.add(new byte[0]); expected++; }
                        out.add(d);
                        expected = n + 1;
                    }
                    if (!any) return null;
                }
            }
            out.add(0, meta);
            return out;
        }
        return readFileTable(tid);
    }

    private List<byte[]> verifyAndDecrypt(String table, List<byte[]> blobs) {
        List<byte[]> out = new ArrayList<>();
        if (blobs == null) return out;
        String tid = tableId(table);
        byte[] meta = blobs.get(0);
        List<byte[]> rows = blobs.subList(1, blobs.size());

        boolean intact = false;
        if (meta != null) {
            try {
                ByteBuffer m = ByteBuffer.wrap(open(meta, metaAad(tid)));
                int count = m.getInt();
                byte[] hash = new byte[32];
                m.get(hash);
                intact = count == rows.size() && MessageDigest.isEqual(hash, digest(rows));
            } catch (GeneralSecurityException ignored) {}
        }

        int bad = 0;
        for (int i = 0; i < rows.size(); i++) {
            try {
                out.add(open(rows.get(i), rowAad(tid, i)));
            } catch (GeneralSecurityException e) {
                bad++;
            }
        }
        if (!intact || bad > 0) {
            log.severe("Stored " + table + " data was modified outside the plugin! "
                    + (bad > 0 ? bad + " forged/damaged record(s) were ignored. " : "")
                    + "Records were added, removed or replaced by hand.");
        }
        return out;
    }

    // ── Şifreli dosya (SQLite yoksa) ───────────────────────────────────────

    private void writeFileTable(String tid, byte[] meta, List<byte[]> rows) throws IOException {
        // Dosya: MAGIC, tablo sayısı, her tablo: id, blob sayısı, blob'lar (uzunluk + veri)
        java.util.Map<String, List<byte[]>> tables = readAllFileTables();
        List<byte[]> blobs = new ArrayList<>();
        blobs.add(meta);
        blobs.addAll(rows);
        tables.put(tid, blobs);

        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(bos)) {
            out.write(FILE_MAGIC);
            out.writeInt(tables.size());
            for (java.util.Map.Entry<String, List<byte[]>> e : tables.entrySet()) {
                out.writeUTF(e.getKey());
                out.writeInt(e.getValue().size());
                for (byte[] b : e.getValue()) {
                    out.writeInt(b == null ? -1 : b.length);
                    if (b != null) out.write(b);
                }
            }
        }
        writeAtomic(datFile, bos.toByteArray());
    }

    private List<byte[]> readFileTable(String tid) throws IOException {
        return readAllFileTables().get(tid);
    }

    private java.util.Map<String, List<byte[]>> readAllFileTables() throws IOException {
        java.util.Map<String, List<byte[]>> tables = new java.util.LinkedHashMap<>();
        if (!datFile.exists()) return tables;
        try (DataInputStream in = new DataInputStream(new java.io.ByteArrayInputStream(Files.readAllBytes(datFile.toPath())))) {
            byte[] magic = new byte[4];
            in.readFully(magic);
            if (!Arrays.equals(magic, FILE_MAGIC)) throw new IOException("matches.dat is not a MarkedForDeath file");
            int count = in.readInt();
            for (int t = 0; t < count; t++) {
                String id = in.readUTF();
                int n = in.readInt();
                List<byte[]> blobs = new ArrayList<>(n);
                for (int i = 0; i < n; i++) {
                    int len = in.readInt();
                    if (len < 0) { blobs.add(null); continue; }
                    byte[] b = new byte[len];
                    in.readFully(b);
                    blobs.add(b);
                }
                tables.put(id, blobs);
            }
        } catch (IOException e) {
            log.severe("data/matches.dat is damaged or was edited by hand: " + e.getMessage());
        }
        return tables;
    }

    private static void writeAtomic(File file, byte[] data) throws IOException {
        File tmp = new File(file.getParentFile(), file.getName() + ".tmp");
        Files.write(tmp.toPath(), data);
        try {
            Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException e) {
            Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
        }
    }

    // ── Thread ──────────────────────────────────────────────────────────────

    private interface IoCall<T> { T call() throws Exception; }

    private <T> T call(IoCall<T> c) {
        Future<T> f = io.submit(c::call);
        try {
            return f.get();
        } catch (Exception e) {
            Throwable cause = e.getCause() != null ? e.getCause() : e;
            log.log(Level.SEVERE, "Storage error: " + cause.getMessage(), cause);
            return null;
        }
    }

    private void run(Runnable r) {
        call(() -> { r.run(); return null; });
    }
}
