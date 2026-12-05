package it.dtt.tv;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Parses an M3U playlist; entries with the same channel number (or name) become one channel with backup URLs. */
final class Playlist {

    static final class Channel {
        final int number; // 0 = no LCN number
        final String name;
        final String id;   // tvg-id, used to find the programme guide
        final String logo;
        final List<String> urls = new ArrayList<>();

        Channel(int number, String name, String id, String logo) {
            this.number = number;
            this.name = name;
            this.id = id;
            this.logo = logo;
        }

        /** Stable identity across playlist updates (positions shift when channels are added or removed). */
        String key() {
            return number > 0 ? "#" + number : name;
        }

        @Override
        public String toString() {
            return (number > 0 ? number : "  ") + "   " + name;
        }
    }

    static List<Channel> parse(String m3u) {
        Map<String, Channel> byKey = new LinkedHashMap<>();
        Channel pending = null;
        for (String raw : m3u.split("\r?\n")) {
            String line = raw.trim();
            if (line.startsWith("#EXTINF")) {
                int lastQuote = line.lastIndexOf('"');
                int comma = line.indexOf(',', Math.max(lastQuote, 0));
                String chno = attr(line, "tvg-chno");
                pending = comma < 0 ? null : new Channel(
                        chno != null && chno.matches("\\d+") ? Integer.parseInt(chno) : 0,
                        line.substring(comma + 1).replace("Ⓖ", "").trim(),
                        attr(line, "tvg-id"),
                        attr(line, "tvg-logo"));
            } else if (!line.isEmpty() && !line.startsWith("#") && pending != null) {
                Channel ch = byKey.get(pending.key());
                if (ch == null) byKey.put(pending.key(), ch = pending);
                ch.urls.add(line);
                pending = null;
            }
        }
        List<Channel> list = new ArrayList<>(byKey.values());
        // Numbered (national DTT) channels first by number; unnumbered keep playlist order (stable sort).
        // Collections.sort, not List.sort: the latter needs Android 7 and Fire OS 5 is Android 5.1.
        Collections.sort(list, (a, b) -> Integer.compare(a.number == 0 ? Integer.MAX_VALUE : a.number,
                                                         b.number == 0 ? Integer.MAX_VALUE : b.number));
        return list;
    }

    private static String attr(String line, String name) {
        Matcher m = Pattern.compile(name + "=\"([^\"]*)\"").matcher(line);
        return m.find() && !m.group(1).isEmpty() ? m.group(1) : null;
    }
}
