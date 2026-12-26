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
import java.util.Iterator;

import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLHandshakeException;

/**
 * service for playing music
 */
public class Service extends android.app.Service implements MediaPlayerStateListener {

    static final String ACTION_PLAY_LIBRARY = "com.martinmimigames.littlemusicplayer.action.PLAY_LIBRARY";
    static final String EXTRA_SONG_ID = "song_id";

    final HWListener hwListener;
    final Notifications notifications;
    private AudioPlayer audioPlayer;

    private final Playlist playlist;
    private Iterator<Playlist.Entry> iterator;
    private final Handler mainHandler = new Handler(Looper.getMainLooper());
    private int playToken;

    private AudioManager audioManager;
    private boolean hasAudioFocus;
    private boolean resumeOnFocusGain;
    private boolean noisyReceiverRegistered;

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
            if (type == Launcher.KILL) {
                stopSelf();
                return;
            }
            if (audioPlayer == null)
                return;
            final boolean isPlaying = audioPlayer.isPlaying();
            final boolean isLooping = audioPlayer.isLooping();
            switch (type) {
                case Launcher.PLAY_PAUSE -> setState(!isPlaying, isLooping);
                case Launcher.PLAY -> setState(true, isLooping);
                case Launcher.PAUSE -> setState(false, isLooping);
                case Launcher.LOOP -> setState(isPlaying, !isLooping);
                case Launcher.SKIP -> {
                    if (!playNextEntry())
                        onMediaPlayerDestroy();
                }
                default -> {
                }
            }
            return;
        }

        playToken++;
        releaseAudioPlayer();
        iterator = null;
        playlist.clear();
        notifications.onMediaPlayerReset();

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
            case ACTION_PLAY_LIBRARY -> generateLibraryPlaylist(intent.getLongExtra(EXTRA_SONG_ID, -1));
            default -> {
            }
        }

        iterator = playlist.iterator();
        if (!iterator.hasNext()) {
            Exceptions.throwError(this, "No playable audio found.");
            stopSelf();
            return;
        }
        playEntryFromPlaylist();
    }

    private void generateLibraryPlaylist(long songId) {
        final ArrayList<Library.Song> songs = Library.load(this);
        if (songs.isEmpty())
            return;
        int start = 0;
        for (int i = 0; i < songs.size(); i++) {
            if (songs.get(i).id == songId) {
                start = i;
                break;
            }
        }
        for (int i = start; i < songs.size(); i++) {
            final Library.Song song = songs.get(i);
            final Playlist.Entry entry = new Playlist.Entry();
            entry.title = song.title;
            entry.location = song.uri();
            entry.canLoop = true;
            playlist.add(entry);
        }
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

    private void playEntryFromPlaylist() {
        if (iterator == null || !iterator.hasNext()) {
            onMediaPlayerDestroy();
            return;
        }
        final Playlist.Entry entry = iterator.next();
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
            showNotification(entry);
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
            /* get audio playback logic and start async */
            audioPlayer = new AudioPlayer(this, entry.location);
            audioPlayer.start();
            showNotification(entry);
        } catch (IllegalArgumentException e) {
            Exceptions.throwError(this, Exceptions.IllegalArgument);
            playOrDestroy();
        } catch (SecurityException e) {
            Exceptions.throwError(this, Exceptions.Security);
            playOrDestroy();
        } catch (IllegalStateException e) {
            Exceptions.throwError(this, Exceptions.IllegalState);
            playOrDestroy();
        } catch (IOException e) {
            Exceptions.throwError(this, Exceptions.IO);
            playOrDestroy();
        }
    }

    private void showNotification(final Playlist.Entry entry) {
        notifications.getNotification(entry.title, entry.canLoop, iterator != null && iterator.hasNext());
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
            startForeground(Notifications.NOTIFICATION_ID, notifications.notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK);
        else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.ECLAIR)
            startForeground(Notifications.NOTIFICATION_ID, notifications.notification);
    }

    private void releaseAudioPlayer() {
        if (audioPlayer != null) {
            audioPlayer.interrupt();
            audioPlayer = null;
        }
    }

    public void playOrDestroy() {
        if (!playNextEntry())
            onMediaPlayerDestroy();
    }

    @Override
    public void setState(boolean playing, boolean looping) {
        if (audioPlayer == null)
            return;
        audioPlayer.setState(playing, looping);
        hwListener.setState(playing, looping);
        notifications.setState(playing, looping);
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
        notifications.onMediaPlayerReset();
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
        if (iterator != null && iterator.hasNext()) {
            releaseAudioPlayer();
            notifications.onMediaPlayerReset();
            playEntryFromPlaylist();
            return true;
        }
        return false;
    }

    /**
     * complete playback of current entry
     */
    void onMediaPlayerComplete() {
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
        notifications.onMediaPlayerReset();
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
        iterator = null;

        super.onDestroy();
    }
}
