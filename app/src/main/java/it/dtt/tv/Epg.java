package it.dtt.tv;

import java.io.InputStream;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import javax.xml.parsers.SAXParserFactory;

import org.xml.sax.Attributes;
import org.xml.sax.helpers.DefaultHandler;

/** XMLTV programme guide: keeps only the given channels and programmes not yet finished. */
final class Epg {

    static final class Programme {
        final long start, stop;
        final String title, desc;

        Programme(long start, long stop, String title, String desc) {
            this.start = start;
            this.stop = stop;
            this.title = title;
            this.desc = desc;
        }
    }

    static Map<String, List<Programme>> parse(InputStream xml, Set<String> ids, long now) throws Exception {
        Map<String, List<Programme>> guide = new HashMap<>();
        SimpleDateFormat time = new SimpleDateFormat("yyyyMMddHHmmss Z", Locale.US);
        // SAX (not android.util.Xml) so the same code runs in plain-JVM unit tests.
        SAXParserFactory.newInstance().newSAXParser().parse(xml, new DefaultHandler() {
            String channel, title, desc;
            long start, stop;
            StringBuilder text;

            @Override
            public void startElement(String uri, String local, String qName, Attributes a) {
                if (qName.equals("programme")) {
                    channel = ids.contains(a.getValue("channel")) ? a.getValue("channel") : null;
                    start = parseTime(time, a.getValue("start"));
                    stop = parseTime(time, a.getValue("stop"));
                    title = desc = null;
                } else if (channel != null && (qName.equals("title") || qName.equals("desc"))) {
                    text = new StringBuilder();
                }
            }

            @Override
            public void characters(char[] ch, int startIndex, int length) {
                if (text != null) text.append(ch, startIndex, length);
            }

            @Override
            public void endElement(String uri, String local, String qName) {
                if (text != null) {
                    // keep the first one when several languages are present
                    if (qName.equals("title") && title == null) title = text.toString().trim();
                    if (qName.equals("desc") && desc == null) desc = text.toString().trim();
                    text = null;
                } else if (qName.equals("programme") && channel != null && title != null && stop > now) {
                    List<Programme> list = guide.get(channel);
                    if (list == null) guide.put(channel, list = new ArrayList<>());
                    list.add(new Programme(start, stop, title, desc));
                    channel = null;
                }
            }
        });
        for (List<Programme> list : guide.values()) Collections.sort(list, (x, y) -> Long.compare(x.start, y.start));
        return guide;
    }

    /** offset 0 = programme on air at time t, 1 = the one after it; null if unknown. */
    static Programme at(List<Programme> list, long t, int offset) {
        if (list == null) return null;
        for (int i = 0; i < list.size(); i++) {
            Programme p = list.get(i);
            if (p.start <= t && t < p.stop) return i + offset < list.size() ? list.get(i + offset) : null;
        }
        return null;
    }

    private static long parseTime(SimpleDateFormat f, String s) {
        try {
            return s == null ? 0 : f.parse(s).getTime();
        } catch (ParseException e) {
            return 0; // stop=0 means the programme is dropped
        }
    }
}
