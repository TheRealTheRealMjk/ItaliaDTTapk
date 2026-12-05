package it.dtt.tv;

import android.app.Activity;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.ListView;
import android.widget.TextView;

import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.ui.PlayerView;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

public class MainActivity extends Activity {

    // Community-maintained list of free, official Italian streams (Rai, Mediaset, La7...), with LCN numbers.
    private static final String PLAYLIST_URL =
            "https://raw.githubusercontent.com/Free-TV/IPTV/master/playlists/playlist_italy.m3u8";

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Runnable hideInfo = () -> findViewById(R.id.info).setVisibility(View.GONE);

    private ExoPlayer player;
    private ListView list;
    private TextView info;
    private SharedPreferences prefs;
    private List<Playlist.Channel> channels = new ArrayList<>();
    private int current;
    private int urlIndex;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        list = findViewById(R.id.list);
        info = findViewById(R.id.info);
        prefs = getPreferences(MODE_PRIVATE);

        DefaultHttpDataSource.Factory http = new DefaultHttpDataSource.Factory()
                .setAllowCrossProtocolRedirects(true) // Rai links redirect http <-> https
                .setUserAgent("Mozilla/5.0 (Linux; Android 9; AFTMM) AppleWebKit/537.36 Chrome/120 Safari/537.36");
        player = new ExoPlayer.Builder(this)
                .setMediaSourceFactory(new DefaultMediaSourceFactory(http))
                .build();
        player.addListener(new Player.Listener() {
            @Override
            public void onPlayerError(PlaybackException e) {
                if (e.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
                    player.seekToDefaultPosition();
                    player.prepare();
                } else {
                    tryNextUrl();
                }
            }
        });
        ((PlayerView) findViewById(R.id.player)).setPlayer(player);

        // Phones: a tap opens the guide (PlayerView without controller passes touches to the parent).
        findViewById(R.id.root).setOnClickListener(v -> showList());
        list.setOnItemClickListener((parent, view, position, id) -> {
            hideList();
            play(position);
        });

        showInfo("Caricamento canali…", false);
        new Thread(this::loadPlaylist).start();
    }

    private void loadPlaylist() {
        File cache = new File(getFilesDir(), "playlist.m3u");
        String text = null;
        try {
            HttpURLConnection c = (HttpURLConnection) new URL(PLAYLIST_URL).openConnection();
            c.setConnectTimeout(15000);
            c.setReadTimeout(15000);
            text = read(c.getInputStream());
            try (FileOutputStream out = new FileOutputStream(cache)) {
                out.write(text.getBytes(StandardCharsets.UTF_8));
            }
        } catch (IOException e) {
            try { // offline or list unreachable: use the last list that worked
                if (cache.exists()) text = read(new FileInputStream(cache));
            } catch (IOException ignored) { }
        }
        List<Playlist.Channel> parsed = text == null ? new ArrayList<>() : Playlist.parse(text);
        ui.post(() -> {
            if (isDestroyed()) return;
            channels = parsed;
            if (channels.isEmpty()) {
                showInfo("Nessun canale: controlla la connessione e riavvia l'app", false);
                return;
            }
            list.setAdapter(new ArrayAdapter<>(this, R.layout.channel_item, channels));
            play(Math.min(prefs.getInt("channel", 0), channels.size() - 1));
        });
    }

    private static String read(InputStream in) throws IOException {
        try (InputStream is = in) {
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            byte[] chunk = new byte[16384];
            for (int n; (n = is.read(chunk)) > 0; ) buf.write(chunk, 0, n);
            return buf.toString("UTF-8");
        }
    }

    private void play(int index) {
        if (channels.isEmpty()) return;
        current = (index + channels.size()) % channels.size();
        urlIndex = 0;
        prefs.edit().putInt("channel", current).apply();
        showInfo(channels.get(current).toString().trim(), true);
        startUrl();
    }

    private void startUrl() {
        String url = channels.get(current).urls.get(urlIndex);
        player.setMediaItem(new MediaItem.Builder()
                .setUri(url)
                // Most links don't end in .m3u8 (e.g. Rai redirects), so tell the player the format.
                .setMimeType(url.contains(".mpd") ? MimeTypes.APPLICATION_MPD : MimeTypes.APPLICATION_M3U8)
                .build());
        player.prepare();
        player.play();
    }

    private void tryNextUrl() {
        Playlist.Channel ch = channels.get(current);
        if (++urlIndex < ch.urls.size()) startUrl();
        else showInfo(ch.name + " – non disponibile al momento", true);
    }

    private void showInfo(String text, boolean autoHide) {
        info.setText(text);
        info.setVisibility(View.VISIBLE);
        ui.removeCallbacks(hideInfo);
        if (autoHide) ui.postDelayed(hideInfo, 4000);
    }

    private void showList() {
        if (channels.isEmpty()) return;
        list.setVisibility(View.VISIBLE);
        list.setSelection(current);
        list.requestFocus();
    }

    private void hideList() {
        list.setVisibility(View.GONE);
        findViewById(R.id.root).requestFocus();
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (list.getVisibility() == View.VISIBLE) return super.onKeyDown(keyCode, event);
        switch (keyCode) {
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_CHANNEL_UP:
                play(current + 1);
                return true;
            case KeyEvent.KEYCODE_DPAD_DOWN:
            case KeyEvent.KEYCODE_CHANNEL_DOWN:
                play(current - 1);
                return true;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_MENU:
                showList();
                return true;
            default:
                return super.onKeyDown(keyCode, event);
        }
    }

    @Override
    public void onBackPressed() {
        if (list.getVisibility() == View.VISIBLE) hideList();
        else super.onBackPressed();
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (!channels.isEmpty()) startUrl();
    }

    @Override
    protected void onStop() {
        super.onStop();
        player.stop(); // live TV: restart at the live edge when coming back
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        ui.removeCallbacksAndMessages(null);
        player.release();
    }
}
