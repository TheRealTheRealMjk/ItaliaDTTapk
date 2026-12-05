package it.dtt.tv;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.format.DateUtils;
import android.util.LruCache;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.ImageView;
import android.widget.ListView;
import android.widget.TextView;

import androidx.core.content.FileProvider;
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
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.zip.GZIPInputStream;

public class MainActivity extends Activity {

    // Community-maintained list of free, official Italian streams (Rai, Mediaset, La7...), with LCN numbers and logos.
    private static final String PLAYLIST_URL =
            "https://raw.githubusercontent.com/Free-TV/IPTV/master/playlists/playlist_italy.m3u8";
    // Italian XMLTV guide referenced by that playlist (its tvg-id values match this file).
    private static final String EPG_URL = "https://epgshare01.online/epgshare01/epg_ripper_IT1.xml.gz";
    // Published by the GitHub build: the APK and version.txt (its build number).
    private static final String RELEASE_URL =
            "https://github.com/TheRealTheRealMjk/ItaliaDTTapk/releases/download/latest/";
    private static final long MAX_AGE = 6 * 3600_000L; // refresh channel list and guide after this

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newFixedThreadPool(4);
    private final LruCache<String, Bitmap> logos = new LruCache<String, Bitmap>(8 * 1024 * 1024) {
        @Override
        protected int sizeOf(String key, Bitmap b) {
            return b.getByteCount();
        }
    };
    private final SimpleDateFormat hhmm = new SimpleDateFormat("HH:mm", Locale.ITALY);
    private final Runnable hideInfo = () -> findViewById(R.id.info).setVisibility(View.GONE);

    private ExoPlayer player;
    private ListView list;
    private ArrayAdapter<Playlist.Channel> adapter;
    private View info;
    private TextView infoTitle, infoNow, infoDesc, infoNext;
    private ImageView infoLogo;
    private View guide;
    private ListView guideChannels, guideProgs;
    private ArrayAdapter<Epg.Programme> progAdapter;
    private List<Playlist.Channel> guideList = new ArrayList<>();
    private Playlist.Channel guideChannel;
    private AlertDialog reminderDialog;
    private SharedPreferences prefs;
    private List<Playlist.Channel> channels = new ArrayList<>();
    private Map<String, List<Epg.Programme>> epg = new HashMap<>();
    private long epgLoadedAt;
    private long playlistLoadedAt;
    private boolean epgLoading;
    private int current;
    private int urlIndex;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        list = findViewById(R.id.list);
        info = findViewById(R.id.info);
        infoTitle = findViewById(R.id.info_title);
        infoNow = findViewById(R.id.info_now);
        infoDesc = findViewById(R.id.info_desc);
        infoNext = findViewById(R.id.info_next);
        infoLogo = findViewById(R.id.info_logo);
        prefs = getPreferences(MODE_PRIVATE);
        guide = findViewById(R.id.guide);
        guideChannels = findViewById(R.id.guide_channels);
        guideProgs = findViewById(R.id.guide_progs);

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
        // Phones have no Menu key: long press opens the full TV guide.
        findViewById(R.id.root).setOnLongClickListener(v -> {
            showGuide();
            return true;
        });
        guideChannels.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                showSchedule(guideList.get(position));
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) { }
        });
        guideChannels.setOnItemClickListener((parent, view, position, id) -> {
            showSchedule(guideList.get(position));
            guideProgs.requestFocus();
        });
        guideProgs.setOnItemClickListener((parent, view, position, id) -> onProgramme(progAdapter.getItem(position)));

        showInfo("Caricamento canali…", false);
        io.execute(this::loadPlaylist);
        checkUpdate();
    }

    private void checkUpdate() {
        io.execute(() -> {
            try {
                int latest = Integer.parseInt(new String(download(RELEASE_URL + "version.txt"), StandardCharsets.UTF_8).trim());
                int mine = getPackageManager().getPackageInfo(getPackageName(), 0).versionCode;
                if (latest > mine) ui.post(this::askUpdate);
            } catch (Exception ignored) { } // offline or no release yet: check again next time
        });
    }

    private void askUpdate() {
        if (isFinishing() || isDestroyed()) return;
        new AlertDialog.Builder(this)
                .setTitle("Aggiornamento disponibile")
                .setMessage("È disponibile una nuova versione di Italia DTT. Vuoi installarla adesso?")
                .setPositiveButton("Aggiorna", (d, w) -> installUpdate())
                .setNegativeButton("Più tardi", null)
                .show();
    }

    private void installUpdate() {
        // shortcut: Android < 7 (Fire OS 5) can't install from a content:// link; update by hand there.
        if (Build.VERSION.SDK_INT < 24) {
            showInfo("Aggiorna con Downloader: is.gd/italiadtt", true);
            return;
        }
        showInfo("Download aggiornamento…", false);
        io.execute(() -> {
            try {
                File dir = new File(getCacheDir(), "update"); // shared through FileProvider (res/xml/file_paths.xml)
                dir.mkdirs();
                File apk = new File(dir, "ItaliaDTT.apk");
                try (FileOutputStream out = new FileOutputStream(apk)) {
                    out.write(download(RELEASE_URL + "ItaliaDTT.apk"));
                }
                Uri uri = FileProvider.getUriForFile(this, "it.dtt.tv.files", apk);
                Intent install = new Intent(Intent.ACTION_VIEW)
                        .setDataAndType(uri, "application/vnd.android.package-archive")
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                ui.post(() -> {
                    info.setVisibility(View.GONE);
                    startActivity(install); // system installer asks the user to confirm
                });
            } catch (Exception e) {
                ui.post(() -> showInfo("Aggiornamento non riuscito, riprova più tardi", true));
            }
        });
    }

    private void loadPlaylist() {
        File cache = new File(getFilesDir(), "playlist.m3u");
        String text = null;
        try {
            text = new String(download(PLAYLIST_URL), StandardCharsets.UTF_8);
            try (FileOutputStream out = new FileOutputStream(cache)) {
                out.write(text.getBytes(StandardCharsets.UTF_8));
            }
        } catch (IOException e) {
            try { // offline or list unreachable: use the last list that worked
                if (cache.exists()) text = new String(read(new FileInputStream(cache)), StandardCharsets.UTF_8);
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
            adapter = channelAdapter(channels);
            list.setAdapter(adapter);
            playlistLoadedAt = System.currentTimeMillis();
            play(Math.max(0, indexOfKey(prefs.getString("channel_key", null))));
            loadEpg();
        });
    }

    /** Channel rows with logo and programme on air; used by the channel list and the guide. */
    private ArrayAdapter<Playlist.Channel> channelAdapter(List<Playlist.Channel> items) {
        return new ArrayAdapter<Playlist.Channel>(this, R.layout.channel_item, items) {
            @Override
            public View getView(int position, View row, ViewGroup parent) {
                if (row == null) row = getLayoutInflater().inflate(R.layout.channel_item, parent, false);
                Playlist.Channel ch = getItem(position);
                Epg.Programme now = Epg.at(epg.get(ch.id), System.currentTimeMillis(), 0);
                ((TextView) row.findViewById(R.id.name)).setText(ch.toString());
                setText(row.findViewById(R.id.now), now == null ? null : now.title);
                loadLogo(row.findViewById(R.id.logo), ch.logo);
                return row;
            }
        };
    }

    private int indexOfKey(String key) {
        for (int i = 0; i < channels.size(); i++) if (channels.get(i).key().equals(key)) return i;
        return -1;
    }

    private void loadEpg() {
        if (epgLoading) return;
        epgLoading = true;
        Set<String> ids = new HashSet<>();
        for (Playlist.Channel ch : channels) if (ch.id != null) ids.add(ch.id);
        io.execute(() -> {
            Map<String, List<Epg.Programme>> parsed = null;
            try {
                HttpURLConnection c = open(EPG_URL);
                try (InputStream in = new GZIPInputStream(c.getInputStream())) {
                    parsed = Epg.parse(in, ids, System.currentTimeMillis());
                }
            } catch (Exception ignored) { } // no guide: channels still work, banner shows only the name
            Map<String, List<Epg.Programme>> result = parsed;
            ui.post(() -> {
                epgLoading = false;
                if (result == null || isDestroyed()) return;
                epg = result;
                epgLoadedAt = System.currentTimeMillis();
                adapter.notifyDataSetChanged();
                // first launch: the banner was shown before the guide arrived
                if (info.getVisibility() == View.VISIBLE
                        && infoTitle.getText().toString().equals(channels.get(current).toString().trim())) {
                    showChannelInfo();
                }
            });
        });
    }

    private void loadLogo(ImageView view, String url) {
        view.setTag(url);
        view.setImageDrawable(null);
        if (url == null) return;
        Bitmap cached = logos.get(url);
        if (cached != null) {
            view.setImageBitmap(cached);
            return;
        }
        io.execute(() -> {
            Bitmap b = null;
            try {
                byte[] data = download(url);
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inJustDecodeBounds = true;
                BitmapFactory.decodeByteArray(data, 0, data.length, o);
                o.inSampleSize = 1;
                while (o.outHeight / (o.inSampleSize * 2) >= 144) o.inSampleSize *= 2; // logos are shown ≤72dp tall
                o.inJustDecodeBounds = false;
                b = BitmapFactory.decodeByteArray(data, 0, data.length, o);
            } catch (IOException ignored) { } // no logo: row shows just the name
            Bitmap bitmap = b;
            if (bitmap == null) return;
            ui.post(() -> {
                logos.put(url, bitmap);
                if (url.equals(view.getTag())) view.setImageBitmap(bitmap); // row not recycled meanwhile
            });
        });
    }

    private static HttpURLConnection open(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(30000);
        return c;
    }

    private static byte[] download(String url) throws IOException {
        return read(open(url).getInputStream());
    }

    private static byte[] read(InputStream in) throws IOException {
        try (InputStream is = in) {
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            byte[] chunk = new byte[16384];
            for (int n; (n = is.read(chunk)) > 0; ) buf.write(chunk, 0, n);
            return buf.toByteArray();
        }
    }

    private void play(int index) {
        if (channels.isEmpty()) return;
        current = (index + channels.size()) % channels.size();
        urlIndex = 0;
        prefs.edit().putString("channel_key", channels.get(current).key()).apply();
        showChannelInfo();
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

    /** Banner with logo, programme on air (with description) and the next one. */
    private void showChannelInfo() {
        Playlist.Channel ch = channels.get(current);
        List<Epg.Programme> guide = epg.get(ch.id);
        long now = System.currentTimeMillis();
        Epg.Programme on = Epg.at(guide, now, 0);
        Epg.Programme next = Epg.at(guide, now, 1);
        showInfo(ch.toString().trim(), true);
        infoLogo.setVisibility(View.VISIBLE);
        loadLogo(infoLogo, ch.logo);
        setText(infoNow, on == null ? null : hhmm.format(on.start) + " – " + hhmm.format(on.stop) + "   " + on.title);
        setText(infoDesc, on == null ? null : on.desc);
        setText(infoNext, next == null ? null : "Dopo: " + hhmm.format(next.start) + "   " + next.title);
        ui.removeCallbacks(hideInfo);
        ui.postDelayed(hideInfo, 7000);
    }

    /** Plain message banner. */
    private void showInfo(String text, boolean autoHide) {
        infoTitle.setText(text);
        infoLogo.setVisibility(View.GONE);
        setText(infoNow, null);
        setText(infoDesc, null);
        setText(infoNext, null);
        info.setVisibility(View.VISIBLE);
        ui.removeCallbacks(hideInfo);
        if (autoHide) ui.postDelayed(hideInfo, 4000);
    }

    private static void setText(TextView view, String text) {
        view.setText(text);
        view.setVisibility(text == null || text.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private void showList() {
        if (channels.isEmpty()) return;
        adapter.notifyDataSetChanged(); // refresh "now on air"
        list.setVisibility(View.VISIBLE);
        list.setSelection(current);
        list.requestFocus();
    }

    private void hideList() {
        list.setVisibility(View.GONE);
        findViewById(R.id.root).requestFocus();
    }

    /** Full TV guide: only channels that have programme data. */
    private void showGuide() {
        if (channels.isEmpty()) return;
        guideList = new ArrayList<>();
        for (Playlist.Channel ch : channels) if (epg.containsKey(ch.id)) guideList.add(ch);
        if (guideList.isEmpty()) {
            showInfo(epgLoading ? "Guida TV in caricamento…" : "Guida TV non disponibile", true);
            return;
        }
        hideList();
        guideChannels.setAdapter(channelAdapter(guideList));
        int sel = Math.max(0, guideList.indexOf(channels.get(current)));
        showSchedule(guideList.get(sel));
        guide.setVisibility(View.VISIBLE);
        guideChannels.setSelection(sel);
        guideChannels.requestFocus();
    }

    private void hideGuide() {
        guide.setVisibility(View.GONE);
        findViewById(R.id.root).requestFocus();
    }

    private void showSchedule(Playlist.Channel ch) {
        guideChannel = ch;
        long now = System.currentTimeMillis();
        List<Epg.Programme> progs = new ArrayList<>();
        List<Epg.Programme> all = epg.get(ch.id); // null if a guide refresh dropped this channel
        if (all != null) for (Epg.Programme p : all) if (p.stop > now) progs.add(p);
        progAdapter = new ArrayAdapter<Epg.Programme>(this, R.layout.channel_item, progs) {
            @Override
            public View getView(int position, View row, ViewGroup parent) {
                if (row == null) row = getLayoutInflater().inflate(R.layout.channel_item, parent, false);
                Epg.Programme p = getItem(position);
                row.findViewById(R.id.logo).setVisibility(View.GONE);
                String label = p.start <= System.currentTimeMillis() ? "IN ONDA  " : when(p) + "  ";
                boolean reminded = reminders().contains(reminderOf(guideChannel, p));
                ((TextView) row.findViewById(R.id.name)).setText(label + p.title + (reminded ? "  🔔" : ""));
                setText(row.findViewById(R.id.now), p.desc);
                return row;
            }
        };
        guideProgs.setAdapter(progAdapter);
    }

    private String when(Epg.Programme p) {
        return DateUtils.isToday(p.start) ? hhmm.format(p.start)
                : new SimpleDateFormat("EEE HH:mm", Locale.ITALY).format(p.start);
    }

    /** On air: watch it. Future: add or remove a reminder. */
    private void onProgramme(Epg.Programme p) {
        if (p.start <= System.currentTimeMillis()) {
            int i = indexOfKey(guideChannel.key());
            hideGuide();
            if (i >= 0) play(i);
            return;
        }
        String r = reminderOf(guideChannel, p);
        boolean has = reminders().contains(r);
        new AlertDialog.Builder(this)
                .setTitle(p.title)
                .setMessage(when(p) + " su " + guideChannel.name + (p.desc == null ? "" : "\n\n" + p.desc))
                .setPositiveButton(has ? "Rimuovi promemoria" : "Aggiungi promemoria", (d, w) -> {
                    Set<String> set = reminders();
                    if (has) set.remove(r);
                    else set.add(r);
                    prefs.edit().putStringSet("reminders", set).apply();
                    progAdapter.notifyDataSetChanged();
                    showInfo(has ? "Promemoria rimosso" : "Promemoria aggiunto: avviso 3 minuti prima", true);
                })
                .setNegativeButton("Annulla", null)
                .show();
    }

    /** A modifiable copy: the set returned by SharedPreferences must not be changed. */
    private Set<String> reminders() {
        return new HashSet<>(prefs.getStringSet("reminders", new HashSet<>()));
    }

    private static String reminderOf(Playlist.Channel ch, Epg.Programme p) {
        return new Reminder(ch.key(), p.start, p.stop, p.title).toString();
    }

    // shortcut: checks only while the app is open (Fire TV has no useful background notifications); an
    // AlarmManager + notification would be needed to alert from other apps.
    private final Runnable checkReminders = new Runnable() {
        @Override
        public void run() {
            ui.postDelayed(this, 20_000);
            if (channels.isEmpty() || (reminderDialog != null && reminderDialog.isShowing())) return;
            long now = System.currentTimeMillis();
            Set<String> set = reminders();
            Reminder due = null;
            for (String s : new ArrayList<>(set)) {
                Reminder r = Reminder.parse(s);
                if (r == null || now >= r.stop) set.remove(s); // missed or damaged: drop it
                else if (due == null && r.due(now)) {
                    due = r;
                    set.remove(s);
                }
            }
            prefs.edit().putStringSet("reminders", set).apply();
            if (due == null) return;
            String key = due.channelKey;
            int i = indexOfKey(key);
            String msg = due.title + (due.start > now ? " inizia alle " : " è iniziato alle ") + hhmm.format(due.start)
                    + (i < 0 ? "" : " su " + channels.get(i).name + ".\n\nVuoi andare al canale?");
            AlertDialog.Builder b = new AlertDialog.Builder(MainActivity.this)
                    .setTitle("🔔 Promemoria")
                    .setMessage(msg)
                    .setNegativeButton(i < 0 ? "OK" : "No", null);
            if (i >= 0) b.setPositiveButton("Sì", (d, w) -> {
                hideGuide();
                hideList();
                int j = indexOfKey(key); // list may have been refreshed meanwhile
                if (j >= 0) play(j);
            });
            reminderDialog = b.show();
        }
    };

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_MENU) { // "≡" key: full TV guide
            if (guide.getVisibility() == View.VISIBLE) hideGuide();
            else showGuide();
            return true;
        }
        if (list.getVisibility() == View.VISIBLE || guide.getVisibility() == View.VISIBLE) {
            return super.onKeyDown(keyCode, event);
        }
        switch (keyCode) {
            case KeyEvent.KEYCODE_DPAD_UP:
            case KeyEvent.KEYCODE_CHANNEL_UP:
                play(current + 1);
                return true;
            case KeyEvent.KEYCODE_DPAD_DOWN:
            case KeyEvent.KEYCODE_CHANNEL_DOWN:
                play(current - 1);
                return true;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
            case KeyEvent.KEYCODE_INFO:
                if (!channels.isEmpty()) showChannelInfo();
                return true;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_DPAD_LEFT:
                showList();
                return true;
            default:
                return super.onKeyDown(keyCode, event);
        }
    }

    @Override
    public void onBackPressed() {
        if (guide.getVisibility() == View.VISIBLE) hideGuide();
        else if (list.getVisibility() == View.VISIBLE) hideList();
        else super.onBackPressed();
    }

    @Override
    protected void onStart() {
        super.onStart();
        ui.removeCallbacks(checkReminders);
        ui.post(checkReminders);
        if (channels.isEmpty()) return;
        if (System.currentTimeMillis() - playlistLoadedAt > MAX_AGE) {
            io.execute(this::loadPlaylist); // back from background after hours: get the updated list, then play
            return;
        }
        startUrl();
        if (System.currentTimeMillis() - epgLoadedAt > MAX_AGE) loadEpg();
    }

    @Override
    protected void onStop() {
        super.onStop();
        ui.removeCallbacks(checkReminders);
        player.stop(); // live TV: restart at the live edge when coming back
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        ui.removeCallbacksAndMessages(null);
        io.shutdownNow();
        player.release();
    }
}
