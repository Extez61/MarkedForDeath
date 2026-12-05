package com.extez0612.markedfordeath.utils;

import org.bukkit.ChatColor;

/**
 * Metin biçimlendirme: renk kodları ve "small caps" (ѕᴍᴀʟʟ ᴄᴀᴘѕ) yazı tipi.
 *
 * Desteklenen renk kodları:
 *   &a, &l ... klasik kodlar
 *   &#RRGGBB    hex renk (1.16+ istemciler)
 *
 * Small caps dönüşümü yalnızca mesaj ŞABLONUNA uygulanır; {player} gibi
 * yer tutucular, renk kodları ve URL'ler olduğu gibi kalır. Böylece oyuncu
 * isimleri (Extez061) bozulmaz.
 */
public final class TextStyle {

    private TextStyle() {}

    private static final String FROM = "abcdefghijklmnopqrstuvwxyz";
    private static final String TO   = "ᴀʙᴄᴅᴇꜰɢʜɪᴊᴋʟᴍɴᴏᴘǫʀѕᴛᴜᴠᴡxʏᴢ";

    /** Metni small caps'e çevirir; renk kodlarını, {yer tutucuları} ve URL'leri atlar. */
    public static String smallCaps(String input) {
        if (input == null || input.isEmpty()) return input;
        StringBuilder out = new StringBuilder(input.length());
        int i = 0;
        int n = input.length();
        while (i < n) {
            char ch = input.charAt(i);

            // &#RRGGBB
            if ((ch == '&' || ch == '§') && i + 8 <= n && input.charAt(i + 1) == '#') {
                out.append(input, i, i + 8);
                i += 8;
                continue;
            }
            // &x / §x renk kodu
            if ((ch == '&' || ch == '§') && i + 1 < n) {
                out.append(ch).append(input.charAt(i + 1));
                i += 2;
                continue;
            }
            // {placeholder}
            if (ch == '{') {
                int end = input.indexOf('}', i);
                if (end > i) {
                    out.append(input, i, end + 1);
                    i = end + 1;
                    continue;
                }
            }
            // `ters tırnak` içi olduğu gibi kalır, tırnaklar silinir (örn. `/kitedit leave`)
            if (ch == '`') {
                int end = input.indexOf('`', i + 1);
                if (end > i) {
                    out.append(input, i + 1, end);
                    i = end + 1;
                    continue;
                }
            }
            // Komut argümanları <a|b> — oyuncunun yazacağı metin, dokunma
            if (ch == '<') {
                int end = input.indexOf('>', i);
                if (end > i) {
                    out.append(input, i, end + 1);
                    i = end + 1;
                    continue;
                }
            }
            // URL veya /komut (kelime başında) — boşluğa kadar dokunma
            boolean wordStart = i == 0 || Character.isWhitespace(input.charAt(i - 1))
                    || input.charAt(i - 1) == '(' || (i >= 2 && (input.charAt(i - 2) == '&' || input.charAt(i - 2) == '§'));
            if (input.startsWith("http://", i) || input.startsWith("https://", i)
                    || (ch == '/' && wordStart)) {
                int end = i;
                while (end < n && !Character.isWhitespace(input.charAt(end))) end++;
                out.append(input, i, end);
                i = end;
                continue;
            }

            out.append(convert(ch));
            i++;
        }
        return out.toString();
    }

    private static char convert(char ch) {
        if (ch == 'ı' || ch == 'İ' || ch == 'I') return 'ɪ';
        char lower = Character.toLowerCase(ch);
        int idx = FROM.indexOf(lower);
        if (idx >= 0) return TO.charAt(idx);
        // Türkçe özel harfler (ç ğ ö ş ü) okunabilirlik için korunur, sadece küçültülür.
        return lower;
    }

    /** &-kodlarını ve &#RRGGBB hex renklerini Minecraft § biçimine çevirir. */
    @SuppressWarnings("deprecation")
    public static String color(String s) {
        if (s == null) return "";
        StringBuilder out = new StringBuilder(s.length() + 16);
        int n = s.length();
        for (int i = 0; i < n; i++) {
            char ch = s.charAt(i);
            if (ch == '&' && i + 7 < n && s.charAt(i + 1) == '#' && isHex(s, i + 2, 6)) {
                // §x§R§R§G§G§B§B
                out.append('§').append('x');
                for (int k = i + 2; k < i + 8; k++) out.append('§').append(Character.toLowerCase(s.charAt(k)));
                i += 7;
                continue;
            }
            out.append(ch);
        }
        return ChatColor.translateAlternateColorCodes('&', out.toString());
    }

    private static boolean isHex(String s, int from, int len) {
        if (from + len > s.length()) return false;
        for (int i = from; i < from + len; i++) {
            if (Character.digit(s.charAt(i), 16) < 0) return false;
        }
        return true;
    }
}
