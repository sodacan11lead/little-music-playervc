package com.martinmimigames.littlemusicplayer;

import android.annotation.SuppressLint;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;

import java.io.IOException;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collections;

import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLHandshakeException;

/**
 * service for playing music
 */
public class Service extends android.app.Service implements MediaPlayerStateListener {

    static final String ACTION_PLAY_LIBRARY = "com.martinmimigames.littlemusicplayer.action.PLAY_LIBRARY";
    static final String EXTRA_SONG_ID = "song_id";
    static final String EXTRA_SEEK_MS = "seek_ms";

    final HWListener hwListener;
    final Notifications notifications;
    private AudioPlayer audioPlayer;

    private final Playlist playlist;
    private final ArrayList<Integer> playOrder = new ArrayList<>();
    private int orderPosition = -1;
    private boolean shuffleEnabled;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private int playToken;

    private AudioManager audioManager;
    private boolean hasAudioFocus;
    private boolean resumeOnFocusGain;
    private boolean noisyReceiverRegistered;

    private final Runnable progressTicker = new Runnable() {
        @Override
        public void run() {
            if (audioPlayer == null || !audioPlayer.isPlaying())
                return;
            refreshPlaybackUi(false);
            mainHandler.postDelayed(this, 1000);
        }
    };

    private final BroadcastReceiver noisyReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (AudioManager.ACTION_AUDIO_BECOMING_NOISY.equals(intent.getAction())) {
                if (audioPlayer != null && audioPlayer.isPlaying())
                    setState(false, audioPlayer.isLooping());
            }
        }
    };

    private final AudioManager.OnAudioFocusChangeListener focusListener = focusChange -> {
        if (focusChange == AudioManager.AUDIOFOCUS_LOSS) {
            resumeOnFocusGain = false;
            hasAudioFocus = false;
            pauseForFocusLoss();
        } else if (focusChange == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT
                || focusChange == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK) {
            resumeOnFocusGain = audioPlayer != null && audioPlayer.isPlaying();
            pauseForFocusLoss();
        } else if (focusChange == AudioManager.AUDIOFOCUS_GAIN) {
            if (resumeOnFocusGain && audioPlayer != null && !audioPlayer.isPlaying())
                setState(true, audioPlayer.isLooping());
            resumeOnFocusGain = false;
        }
    };

    public Service() {
        hwListener = new HWListener(this);
        notifications = new Notifications(this);
        playlist = new Playlist(this);
    }

    /**
     * unused
     */
    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    /**
     * setup
     */
    @Override
    public void onCreate() {
        hwListener.create();
        notifications.create();
        audioManager = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.FROYO)
            registerNoisyReceiver();

        super.onCreate();
    }

    private void registerNoisyReceiver() {
        if (noisyReceiverRegistered)
            return;
        final IntentFilter filter = new IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY);
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
                registerReceiver(noisyReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
            else
                registerReceiver(noisyReceiver, filter);
            noisyReceiverRegistered = true;
        } catch (Exception ignored) {
        }
    }

    @SuppressWarnings("deprecation")
    private boolean requestAudioFocus() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.FROYO)
            return true;
        if (hasAudioFocus)
            return true;
        if (audioManager == null)
            return true;
        final int result = audioManager.requestAudioFocus(
                focusListener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN);
        hasAudioFocus = result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
        return hasAudioFocus;
    }

    @SuppressWarnings("deprecation")
    private void abandonAudioFocus() {
        if (hasAudioFocus && Build.VERSION.SDK_INT >= Build.VERSION_CODES.FROYO && audioManager != null)
            audioManager.abandonAudioFocus(focusListener);
        hasAudioFocus = false;
        resumeOnFocusGain = false;
    }

    private void pauseForFocusLoss() {
        if (audioPlayer != null && audioPlayer.isPlaying())
            setState(false, audioPlayer.isLooping());
    }

    /**
     * startup logic
     */
    @Override
    public void onStart(final Intent intent, final int startId) {
        if (intent == null)
            return;

        final String action = intent.getAction();
        if (action == null) {
            final byte type = intent.getByteExtra(Launcher.TYPE, Launcher.NULL);
            if (type == Launcher.SEEK) {
                seekTo(intent.getIntExtra(EXTRA_SEEK_MS, 0));
                return;
            }
            onMediaControl(type);
            return;
        }

        playToken++;
        stopProgressUpdates();
        releaseAudioPlayer();
        playlist.clear();
        playOrder.clear();
        orderPosition = -1;
        notifications.cancel();

        int startIndex = 0;
        switch (action) {
            case Intent.ACTION_VIEW -> {
                final Uri data = intent.getData();
                if (data != null)
                    playlist.generate(data);
            }
            case Intent.ACTION_SEND -> {
                final String text = intent.getStringExtra(Intent.EXTRA_TEXT);
                final Uri stream;
                if (text != null)
                    stream = Uri.parse(text);
                else
                    stream = intent.getParcelableExtra(Intent.EXTRA_STREAM);
                if (stream != null)
                    playlist.generate(stream);
            }
            case Intent.ACTION_SEND_MULTIPLE -> {
                final ArrayList<Uri> streams = intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM);
                if (streams != null)
                    playlist.generate(streams);
            }
            case ACTION_PLAY_LIBRARY -> startIndex = generateLibraryPlaylist(intent.getLongExtra(EXTRA_SONG_ID, -1));
            default -> {
            }
        }

        if (playlist.isEmpty()) {
            Exceptions.throwError(this, "No playable audio found.");
            stopSelf();
            return;
        }
        buildPlayOrder(startIndex);
        playCurrentEntry();
    }

    private int generateLibraryPlaylist(long songId) {
        final ArrayList<Library.Song> songs = Library.load(this);
        if (songs.isEmpty())
            return 0;
        int start = 0;
        for (int i = 0; i < songs.size(); i++) {
            final Library.Song song = songs.get(i);
            final Playlist.Entry entry = new Playlist.Entry();
            entry.title = song.title;
            entry.artist = song.artist;
            entry.duration = song.duration;
            entry.mediaId = song.id;
            entry.location = song.uri();
            playlist.add(entry);
            if (song.id == songId)
                start = i;
        }
        return start;
    }

    private void buildPlayOrder(int startIndex) {
        playOrder.clear();
        final int count = playlist.size();
        if (count == 0) {
            orderPosition = -1;
            return;
        }
        if (startIndex < 0 || startIndex >= count)
            startIndex = 0;
        if (shuffleEnabled) {
            playOrder.add(startIndex);
            final ArrayList<Integer> rest = new ArrayList<>(Math.max(0, count - 1));
            for (int i = 0; i < count; i++) {
                if (i != startIndex)
                    rest.add(i);
            }
            Collections.shuffle(rest);
            playOrder.addAll(rest);
            orderPosition = 0;
        } else {
            for (int i = 0; i < count; i++)
                playOrder.add(i);
            orderPosition = startIndex;
        }
    }

    private void rebuildPlayOrderKeepingCurrent(int currentOriginalIndex) {
        playOrder.clear();
        final int count = playlist.size();
        if (count == 0) {
            orderPosition = -1;
            return;
        }
        if (shuffleEnabled) {
            playOrder.add(currentOriginalIndex);
            final ArrayList<Integer> rest = new ArrayList<>(Math.max(0, count - 1));
            for (int i = 0; i < count; i++) {
                if (i != currentOriginalIndex)
                    rest.add(i);
            }
            Collections.shuffle(rest);
            playOrder.addAll(rest);
            orderPosition = 0;
        } else {
            for (int i = 0; i < count; i++)
                playOrder.add(i);
            orderPosition = currentOriginalIndex;
        }
    }

    private Playlist.Entry currentEntry() {
        if (orderPosition < 0 || orderPosition >= playOrder.size())
            return null;
        final int index = playOrder.get(orderPosition);
        if (index < 0 || index >= playlist.size())
            return null;
        return playlist.get(index);
    }

    private boolean hasNextEntry() {
        return orderPosition >= 0 && orderPosition + 1 < playOrder.size();
    }

    private boolean hasPreviousEntry() {
        return orderPosition > 0 && orderPosition < playOrder.size();
    }

    void onMediaControl(final byte action) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post(() -> onMediaControl(action));
            return;
        }
        switch (action) {
            case Launcher.PLAY_PAUSE -> {
                if (audioPlayer != null)
                    setState(!audioPlayer.isPlaying(), audioPlayer.isLooping());
            }
            case Launcher.PLAY -> {
                if (audioPlayer != null)
                    setState(true, audioPlayer.isLooping());
            }
            case Launcher.PAUSE -> {
                if (audioPlayer != null)
                    setState(false, audioPlayer.isLooping());
            }
            case Launcher.LOOP -> {
                if (audioPlayer != null)
                    setState(audioPlayer.isPlaying(), !audioPlayer.isLooping());
            }
            case Launcher.SKIP -> skipNext();
            case Launcher.PREVIOUS -> previous();
            case Launcher.SHUFFLE -> toggleShuffle();
            case Launcher.KILL -> stopSelf();
            default -> {
            }
        }
    }

    private void skipNext() {
        if (playlist.isEmpty() || orderPosition < 0)
            return;
        if (hasNextEntry()) {
            playToken++;
            stopProgressUpdates();
            releaseAudioPlayer();
            orderPosition++;
            playCurrentEntry();
        }
        // At the last track the Next button stays visible but does not stop playback.
    }

    private void previous() {
        if (playlist.isEmpty() || orderPosition < 0)
            return;
        if (audioPlayer != null && audioPlayer.getCurrentPosition() > 3000) {
            audioPlayer.seekTo(0);
            refreshPlaybackUi(false);
            if (audioPlayer.isPlaying())
                startProgressUpdates();
            else
                stopProgressUpdates();
            return;
        }
        if (hasPreviousEntry()) {
            playToken++;
            stopProgressUpdates();
            releaseAudioPlayer();
            orderPosition--;
            playCurrentEntry();
        } else if (audioPlayer != null) {
            audioPlayer.seekTo(0);
            refreshPlaybackUi(false);
            if (audioPlayer.isPlaying())
                startProgressUpdates();
        }
    }

    private void toggleShuffle() {
        shuffleEnabled = !shuffleEnabled;
        if (!playlist.isEmpty() && orderPosition >= 0 && orderPosition < playOrder.size())
            rebuildPlayOrderKeepingCurrent(playOrder.get(orderPosition));
        refreshPlaybackUi(false);
    }

    /**
     * Try to upgrade an http stream to https without blocking the main thread.
     * Called from a background resolver thread.
     */
    private Uri getStreamUri(Uri location) {
        final String original = String.valueOf(location);
        if (!original.startsWith("http://"))
            return location;
        HttpsURLConnection connection = null;
        try {
            final URL url = new URL("https://" + original.substring("http://".length()));
            connection = (HttpsURLConnection) url.openConnection();
            connection.setConnectTimeout(3000);
            connection.setReadTimeout(3000);
            connection.connect();
            return Uri.parse(url.toString());
        } catch (SSLHandshakeException ignored) {
            return location;
        } catch (IOException | RuntimeException ignored) {
            return location;
        } finally {
            if (connection != null) {
                try {
                    connection.disconnect();
                } catch (Exception ignored) {
                }
            }
        }
    }

    private void playCurrentEntry() {
        final Playlist.Entry entry = currentEntry();
        if (entry == null || entry.location == null) {
            playOrDestroy();
            return;
        }
        if (!requestAudioFocus()) {
            Exceptions.throwError(this, Exceptions.AudioFocus);
            onMediaPlayerDestroy();
            return;
        }
        if ("http".equals(entry.location.getScheme())) {
            final int token = ++playToken;
            refreshPlaybackUi(true);
            new Thread(() -> {
                final Uri resolved = getStreamUri(entry.location);
                mainHandler.post(() -> {
                    if (token != playToken || audioPlayer != null)
                        return;
                    entry.location = resolved;
                    if ("http".equals(resolved.getScheme()))
                        Exceptions.throwError(this, Exceptions.UsingHttp);
                    startAudio(entry);
                });
            }, "stream-resolver").start();
            return;
        }
        startAudio(entry);
    }

    private void startAudio(final Playlist.Entry entry) {
        if (entry == null || entry.location == null) {
            playOrDestroy();
            return;
        }
        releaseAudioPlayer();
        try {
            audioPlayer = new AudioPlayer(this, entry.location);
            audioPlayer.start();
        } catch (IllegalArgumentException e) {
            Exceptions.throwError(this, Exceptions.IllegalArgument);
            playOrDestroy();
            return;
        } catch (SecurityException e) {
            Exceptions.throwError(this, Exceptions.Security);
            playOrDestroy();
            return;
        } catch (IllegalStateException e) {
            Exceptions.throwError(this, Exceptions.IllegalState);
            playOrDestroy();
            return;
        } catch (IOException e) {
            Exceptions.throwError(this, Exceptions.IO);
            playOrDestroy();
            return;
        }
        refreshPlaybackUi(true);
    }

    private void refreshPlaybackUi(boolean startForeground) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post(() -> refreshPlaybackUi(startForeground));
            return;
        }
        final Playlist.Entry entry = currentEntry();
        if (entry == null)
            return;
        final boolean playing = audioPlayer != null && audioPlayer.isPlaying();
        final long position = audioPlayer != null ? audioPlayer.getCurrentPosition() : 0;
        long duration = audioPlayer != null ? audioPlayer.getDuration() : -1;
        if (duration <= 0)
            duration = entry.duration;
        if (duration < 0)
            duration = 0;
        final boolean canNext = hasNextEntry();
        final boolean canPrevious = hasPreviousEntry();

        hwListener.updateMetadata(entry.title, entry.artist, duration);
        hwListener.updatePlaybackState(playing, position, duration, shuffleEnabled);
        notifications.show(entry.title, entry.artist, playing, position, duration, shuffleEnabled);
        NowPlaying.update(entry.title, entry.artist == null ? "" : entry.artist, entry.mediaId,
            playing, shuffleEnabled, canNext, canPrevious, position, duration);

        if (startForeground) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
                startForeground(Notifications.NOTIFICATION_ID, notifications.notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
            else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.ECLAIR)
                startForeground(Notifications.NOTIFICATION_ID, notifications.notification);
        }
    }

    private void startProgressUpdates() {
        mainHandler.removeCallbacks(progressTicker);
        if (audioPlayer != null && audioPlayer.isPlaying())
            mainHandler.postDelayed(progressTicker, 1000);
    }

    private void stopProgressUpdates() {
        mainHandler.removeCallbacks(progressTicker);
    }

    void seekTo(final int positionMs) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post(() -> seekTo(positionMs));
            return;
        }
        if (audioPlayer == null)
            return;
        audioPlayer.seekTo(positionMs);
        refreshPlaybackUi(false);
        if (audioPlayer.isPlaying())
            startProgressUpdates();
        else
            stopProgressUpdates();
    }

    private void releaseAudioPlayer() {
        stopProgressUpdates();
        if (audioPlayer != null) {
            audioPlayer.interrupt();
            audioPlayer = null;
        }
    }

    public void playOrDestroy() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post(this::playOrDestroy);
            return;
        }
        if (!playNextEntry())
            onMediaPlayerDestroy();
    }

    @Override
    public void setState(final boolean playing, final boolean looping) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post(() -> setState(playing, looping));
            return;
        }
        if (audioPlayer == null)
            return;
        audioPlayer.setState(playing, looping);
        hwListener.setState(playing, looping);
        refreshPlaybackUi(false);
        if (playing)
            startProgressUpdates();
        else
            stopProgressUpdates();
    }

    /**
     * forward to startup logic for newer androids
     */
    @SuppressLint("InlinedApi")
    @Override
    public int onStartCommand(final Intent intent, final int flags, final int startId) {
        if (intent == null) {
            stopSelf();
            return START_NOT_STICKY;
        }
        onStart(intent, startId);
        return START_NOT_STICKY;
    }

    @Override
    public void onMediaPlayerReset() {
        notifications.cancel();
        hwListener.onMediaPlayerReset();
        if (audioPlayer != null)
            audioPlayer.onMediaPlayerReset();
    }

    @Override
    public void onMediaPlayerDestroy() {
        // calls onDestroy()
        stopSelf();
    }

    boolean playNextEntry() {
        playToken++;
        stopProgressUpdates();
        if (hasNextEntry()) {
            releaseAudioPlayer();
            orderPosition++;
            playCurrentEntry();
            return true;
        }
        return false;
    }

    /**
     * complete playback of current entry
     */
    void onMediaPlayerComplete() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            mainHandler.post(this::onMediaPlayerComplete);
            return;
        }
        if (!playNextEntry())
            onMediaPlayerDestroy();
    }

    /**
     * service killing logic
     */
    @Override
    public void onDestroy() {
        playToken++;
        mainHandler.removeCallbacksAndMessages(null);
        releaseAudioPlayer();
        notifications.cancel();
        hwListener.onMediaPlayerReset();
        if (noisyReceiverRegistered) {
            try {
                unregisterReceiver(noisyReceiver);
            } catch (Exception ignored) {
            }
            noisyReceiverRegistered = false;
        }
        abandonAudioFocus();
        playlist.clear();
        playOrder.clear();
        orderPosition = -1;
        NowPlaying.clear();

        super.onDestroy();
    }
}
