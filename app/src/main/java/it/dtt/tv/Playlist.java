package it.dtt.tv;

import java.util.ArrayList;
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
        final List<String> urls = new ArrayList<>();

        Channel(int number, String name) {
            this.number = number;
            this.name = name;
        }

        @Override
        public String toString() {
            return (number > 0 ? number : "  ") + "   " + name;
        }
    }

    private static final Pattern CHNO = Pattern.compile("tvg-chno=\"(\\d+)\"");

    static List<Channel> parse(String m3u) {
        Map<String, Channel> byKey = new LinkedHashMap<>();
        String name = null;
        int number = 0;
        for (String raw : m3u.split("\r?\n")) {
            String line = raw.trim();
            if (line.startsWith("#EXTINF")) {
                int lastQuote = line.lastIndexOf('"');
                int comma = line.indexOf(',', Math.max(lastQuote, 0));
                name = comma < 0 ? null : line.substring(comma + 1).replace("Ⓖ", "").trim();
                Matcher m = CHNO.matcher(line);
                number = m.find() ? Integer.parseInt(m.group(1)) : 0;
            } else if (!line.isEmpty() && !line.startsWith("#") && name != null) {
                String key = number > 0 ? "#" + number : name;
                Channel ch = byKey.get(key);
                if (ch == null) byKey.put(key, ch = new Channel(number, name));
                ch.urls.add(line);
                name = null;
            }
        }
        List<Channel> list = new ArrayList<>(byKey.values());
        // Numbered (national DTT) channels first by number; unnumbered keep playlist order (stable sort).
        list.sort((a, b) -> Integer.compare(a.number == 0 ? Integer.MAX_VALUE : a.number,
                                            b.number == 0 ? Integer.MAX_VALUE : b.number));
        return list;
    }
}
