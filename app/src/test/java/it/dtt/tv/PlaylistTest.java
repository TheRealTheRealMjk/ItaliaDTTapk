package it.dtt.tv;

import static org.junit.Assert.assertEquals;

import java.util.List;
import org.junit.Test;

public class PlaylistTest {
    @Test
    public void mergesByNumberAndSorts() {
        String m3u = "#EXTM3U x-tvg-url=\"a,b\"\n"
                + "#EXTINF:-1 tvg-name=\"Locale\" group-title=\"Italy\",Tele Locale, Roma\n"
                + "http://local/x.m3u8\n"
                + "#EXTINF:-1 tvg-name=\"Rai 2\" tvg-chno=\"2\" group-title=\"Italy\",Rai 2\n"
                + "http://a/rai2.m3u8\r\n"
                + "#EXTINF:-1 tvg-name=\"Rai 1\" tvg-logo=\"http://l/r1.png\" tvg-id=\"Rai1.it\" tvg-chno=\"1\" group-title=\"Italy\",Rai 1 Ⓖ\n"
                + "http://a/rai1.m3u8\n"
                + "#EXTINF:-1 tvg-name=\"Rai 1\" tvg-chno=\"1\" group-title=\"Italy\",Rai 1\n"
                + "http://b/rai1.m3u8\n";
        List<Playlist.Channel> ch = Playlist.parse(m3u);
        assertEquals(3, ch.size());
        assertEquals("Rai 1", ch.get(0).name);
        assertEquals(2, ch.get(0).urls.size());
        assertEquals("Rai1.it", ch.get(0).id);
        assertEquals("http://l/r1.png", ch.get(0).logo);
        assertEquals(null, ch.get(1).logo);
        assertEquals("http://b/rai1.m3u8", ch.get(0).urls.get(1));
        assertEquals(2, ch.get(1).number);
        assertEquals("Tele Locale, Roma", ch.get(2).name);
        assertEquals(0, ch.get(2).number);
        assertEquals("#1", ch.get(0).key());
        assertEquals("Tele Locale, Roma", ch.get(2).key());
    }
}
