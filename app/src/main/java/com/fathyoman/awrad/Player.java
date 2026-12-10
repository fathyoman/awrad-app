package com.fathyoman.awrad;

import android.content.Context;
import android.content.Intent;
import android.content.res.AssetFileDescriptor;
import android.media.MediaPlayer;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * The shared audio player (feature-list section 5): one queue for the whole
 * app, repeat modes (off / all / one / counted rounds), a sleep timer, and
 * favorites. The page audio bars stay independent; this drives the audio
 * library, playlists, and the foreground notification service.
 */
public final class Player {

    public interface Listener {
        void onTrack(JSONObject item, int index, boolean playing);

        void onProgress(int pos, int dur);
    }

    public static final int REPEAT_OFF = 0;
    public static final int REPEAT_ALL = 1;
    public static final int REPEAT_ONE = 2;

    private static MediaPlayer mp;
    private static final List<JSONObject> queue = new ArrayList<JSONObject>();
    private static int index = -1;
    private static int repeat = -1; // -1 = لم يُحمّل بعد من التفضيلات
    private static int roundsLeft;   // counted repetitions of the current track (0 = no counting)
    private static final Handler handler = new Handler(Looper.getMainLooper());
    private static Runnable sleepTask;
    private static Listener listener;
    private static Context app;

    private Player() {
    }

    public static void setListener(Listener l) {
        listener = l;
    }

    /** Collects every audio clip in the app (original page audio + admin-attached files). */
    public static List<JSONObject> library() {
        List<JSONObject> out = new ArrayList<JSONObject>();
        try {
            JSONArray ids = Data.pageIds();
            for (int i = 0; i < ids.length(); i++) {
                String id = ids.optString(i);
                if (id.length() == 0 || Data.isDeletedPage(id)) {
                    continue;
                }
                JSONObject page = Data.page(id);
                if (page == null) {
                    continue;
                }
                String label = Data.pageLabel(id);
                String override = page.optString("audioFile", "");
                if (override.length() > 0) {
                    JSONObject item = new JSONObject();
                    item.put("pageId", id);
                    item.put("file", override);
                    item.put("label", label);
                    out.add(item);
                    continue;
                }
                JSONArray audio = page.optJSONArray("audio");
                if (audio != null) {
                    for (int j = 0; j < audio.length(); j++) {
                        JSONObject a = audio.optJSONObject(j);
                        if (a == null || a.optString("file", "").length() == 0) {
                            continue;
                        }
                        JSONObject item = new JSONObject();
                        item.put("pageId", id);
                        item.put("file", a.optString("file"));
                        String clip = a.optString("label", "");
                        item.put("label", clip.length() > 0 ? label + " - " + clip : label);
                        out.add(item);
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    public static synchronized void play(Context c, List<JSONObject> items, int startAt) {
        app = c.getApplicationContext();
        queue.clear();
        queue.addAll(items);
        index = Math.max(0, Math.min(startAt, queue.size() - 1));
        playCurrent(1);
    }

    /** Starts the current queue entry; rounds = how many times this track plays. */
    private static void playCurrent(final int rounds) {
        stopPlayer();
        if (index < 0 || index >= queue.size() || app == null) {
            notifyTrack(false);
            return;
        }
        roundsLeft = rounds;
        final JSONObject item = queue.get(index);
        try {
            mp = new MediaPlayer();
            String fp = item.optString("file");
            File f = fp.startsWith("/") ? new File(fp) : Data.overlayFile(fp);
            if (f == null || !f.isFile()) {
                /* Fix #6: an audio file that arrived in a content pack lives in files/content,
                   which this never looked at, so pack audio was silent. It is a real file on disk,
                   so setDataSource(path) is enough; the APK asset stays the fallback. */
                File packed = Data.contentFile(fp);
                if (packed != null) {
                    f = packed;
                }
            }
            if (f != null && f.isFile()) {
                FileInputStream in = new FileInputStream(f);
                mp.setDataSource(in.getFD());
                in.close();
            } else {
                AssetFileDescriptor afd = app.getAssets().openFd(item.optString("file"));
                mp.setDataSource(afd.getFileDescriptor(), afd.getStartOffset(), afd.getLength());
                afd.close();
            }
            mp.prepare();
            applySpeed();
            mp.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                @Override
                public void onCompletion(MediaPlayer m) {
                    if (roundsLeft > 1) {
                        // another counted round of the same track
                        playCurrent(roundsLeft - 1);
                        return;
                    }
                    if (repeat == REPEAT_ONE) {
                        playCurrent(1);
                        return;
                    }
                    if (index + 1 < queue.size() && Data.audioAutoNext()) {
                        index++;
                        playCurrent(1);
                    } else if (repeat == REPEAT_ALL && queue.size() > 0) {
                        index = 0;
                        playCurrent(1);
                    } else {
                        notifyTrack(false);
                        stopService();
                    }
                }
            });
            mp.start();
            applySpeed();
            notifyTrack(true);
            startService();
            if (listener != null) {
                listener.onProgress(0, mp.getDuration());
            }
            tickProgress();
        } catch (Exception e) {
            notifyTrack(false);
        }
    }

    /** Speed step chosen in the UI: saved, and applied right away only while playing (a paused player must stay paused). */
    public static void setSpeedStep(float v) {
        Data.setAudioSpeed(v);
        if (playing()) {
            applySpeed();
        }
    }

    private static void applySpeed() {
        if (mp == null || Build.VERSION.SDK_INT < 23) {
            return;
        }
        try {
            float speed = Data.audioSpeed();
            if (speed > 0) {
                android.media.PlaybackParams params = mp.getPlaybackParams();
                params.setSpeed(speed);
                mp.setPlaybackParams(params);
            }
        } catch (Throwable ignored) {
        }
    }

    public static synchronized void toggle(Context c) {
        app = c.getApplicationContext();
        if (mp == null) {
            if (index >= 0 && index < queue.size()) {
                playCurrent(1);
            }
            return;
        }
        try {
            if (mp.isPlaying()) {
                mp.pause();
                notifyTrack(false);
            } else {
                mp.start();
                applySpeed();
                notifyTrack(true);
                tickProgress();
            }
        } catch (Throwable ignored) {
        }
        startService(); // refresh the notification actions after a toggle
    }

    public static synchronized void next(Context c) {
        if (queue.size() == 0) {
            return;
        }
        app = c.getApplicationContext();
        index = (index + 1) % queue.size();
        playCurrent(1);
    }

    public static synchronized void prev(Context c) {
        if (queue.size() == 0) {
            return;
        }
        app = c.getApplicationContext();
        index = (index - 1 + queue.size()) % queue.size();
        playCurrent(1);
    }

    public static synchronized void stop(Context c) {
        stopPlayer();
        cancelSleep();
        notifyTrack(false);
        if (c != null) {
            try {
                c.stopService(new Intent(c, AudioService.class));
            } catch (Throwable ignored) {
            }
        }
    }

    private static void stopPlayer() {
        if (mp != null) {
            try {
                mp.stop();
                mp.release();
            } catch (Throwable ignored) {
            }
            mp = null;
        }
        handler.removeCallbacks(progressTick);
    }

    private static void stopService() {
        if (app != null) {
            try {
                app.stopService(new Intent(app, AudioService.class));
            } catch (Throwable ignored) {
            }
        }
    }

    public static boolean playing() {
        try {
            return mp != null && mp.isPlaying();
        } catch (Throwable e) {
            return false;
        }
    }

    public static JSONObject current() {
        if (index < 0 || index >= queue.size()) {
            return null;
        }
        return queue.get(index);
    }

    public static int index() {
        return index;
    }

    public static int size() {
        return queue.size();
    }

    public static int repeat() {
        if (repeat < 0) {
            repeat = Data.audioRepeat();
        }
        return repeat;
    }

    public static void setRepeat(int mode) {
        repeat = mode;
        Data.setAudioRepeat(mode);
    }

    /** Position and duration in ms, or {-1,-1} when idle. */
    public static int[] position() {
        try {
            if (mp != null) {
                return new int[]{mp.getCurrentPosition(), mp.getDuration()};
            }
        } catch (Throwable ignored) {
        }
        return new int[]{-1, -1};
    }

    public static void seekTo(int ms) {
        try {
            if (mp != null) {
                mp.seekTo(ms);
            }
        } catch (Throwable ignored) {
        }
    }

    // ------------------------------------------------------------ sleep timer

    /** Stops playback after the given minutes; 0 cancels. */
    public static void sleepAfter(int minutes) {
        cancelSleep();
        if (minutes <= 0) {
            return;
        }
        sleepTask = new Runnable() {
            @Override
            public void run() {
                stop(app);
            }
        };
        handler.postDelayed(sleepTask, minutes * 60_000L);
    }

    public static void cancelSleep() {
        if (sleepTask != null) {
            handler.removeCallbacks(sleepTask);
            sleepTask = null;
        }
    }

    // ------------------------------------------------------------ favorites

    public static JSONArray favorites() {
        try {
            return new JSONArray(Extras.readRaw("audio_favs", "[]"));
        } catch (Exception e) {
            return new JSONArray();
        }
    }

    public static boolean isFavorite(JSONObject item) {
        String key = favKey(item);
        JSONArray favs = favorites();
        for (int i = 0; i < favs.length(); i++) {
            if (favs.optString(i).equals(key)) {
                return true;
            }
        }
        return false;
    }

    public static void toggleFavorite(JSONObject item) {
        String key = favKey(item);
        JSONArray favs = favorites();
        JSONArray out = new JSONArray();
        boolean found = false;
        for (int i = 0; i < favs.length(); i++) {
            String k = favs.optString(i);
            if (k.equals(key)) {
                found = true;
            } else {
                out.put(k);
            }
        }
        if (!found) {
            out.put(key);
        }
        Extras.writeRaw("audio_favs", out.toString());
    }

    private static String favKey(JSONObject item) {
        return item.optString("pageId") + "|" + item.optString("file");
    }

    // ------------------------------------------------------------ internals

    private static void notifyTrack(boolean playing) {
        if (listener != null) {
            listener.onTrack(current(), index, playing);
            if (mp == null) {
                listener.onProgress(0, 0);
            }
        }
    }

    private static final Runnable progressTick = new Runnable() {
        @Override
        public void run() {
            if (listener != null && mp != null) {
                int[] p = position();
                listener.onProgress(p[0], p[1]);
            }
            if (mp != null && playing()) {
                handler.postDelayed(this, 500);
            }
        }
    };

    private static void tickProgress() {
        handler.removeCallbacks(progressTick);
        handler.post(progressTick);
    }

    private static void startService() {
        if (app == null) {
            return;
        }
        try {
            Intent i = new Intent(app, AudioService.class);
            i.setAction(AudioService.ACTION_UPDATE);
            if (Build.VERSION.SDK_INT >= 26) {
                app.startForegroundService(i);
            } else {
                app.startService(i);
            }
        } catch (Throwable ignored) {
        }
    }

    /** Rebuilds a playable item from a stored favorite key. */
    public static JSONObject itemForKey(String key) {
        int cut = key.indexOf('|');
        if (cut < 0) {
            return null;
        }
        String pageId = key.substring(0, cut);
        String file = key.substring(cut + 1);
        for (JSONObject item : library()) {
            if (item.optString("pageId").equals(pageId) && item.optString("file").equals(file)) {
                return item;
            }
        }
        return null;
    }
}
