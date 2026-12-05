package it.dtt.tv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.junit.Test;

public class EpgTest {
    @Test
    public void keepsWantedChannelsAndFindsNowAndNext() throws Exception {
        String xml = "<?xml version=\"1.0\" encoding=\"UTF-8\"?><tv>"
                + "<channel id=\"Rai1.it\"><display-name>Rai 1</display-name></channel>"
                // already finished: dropped
                + "<programme start=\"20261204180000 +0100\" stop=\"20261204190000 +0100\" channel=\"Rai1.it\"><title>Vecchio</title></programme>"
                // listed out of order on purpose
                + "<programme start=\"20261204203000 +0100\" stop=\"20261204220000 +0100\" channel=\"Rai1.it\"><title lang=\"it\">Film</title><title lang=\"en\">Movie</title></programme>"
                + "<programme start=\"20261204190000 +0100\" stop=\"20261204203000 +0100\" channel=\"Rai1.it\"><title>TG1 &amp; Meteo</title><desc>Notizie</desc></programme>"
                + "<programme start=\"20261204190000 +0100\" stop=\"20261204203000 +0100\" channel=\"Altro.it\"><title>No</title></programme>"
                + "</tv>";
        long now = 1796407200000L; // 2026-12-04 19:00 +0100
        Map<String, List<Epg.Programme>> g = Epg.parse(
                new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)), Collections.singleton("Rai1.it"), now);
        assertEquals(1, g.size());
        List<Epg.Programme> rai1 = g.get("Rai1.it");
        assertEquals(2, rai1.size());
        Epg.Programme on = Epg.at(rai1, now + 60_000, 0);
        assertEquals("TG1 & Meteo", on.title);
        assertEquals("Notizie", on.desc);
        Epg.Programme next = Epg.at(rai1, now + 60_000, 1);
        assertEquals("Film", next.title);
        assertNull(next.desc);
        assertNull(Epg.at(rai1, now + 60_000, 2));
        assertNull(Epg.at(null, now, 0));
    }
}
