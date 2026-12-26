package com.martinmimigames.littlemusicplayer;


import static android.content.Intent.EXTRA_KEY_EVENT;

import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Build;
import android.view.KeyEvent;

/**
 * MediaSession and hardware button listener.
 */
public class HWListener extends BroadcastReceiver implements MediaPlayerStateListener {

  private final Service service;
  private MediaSession mediaSession;
  private ComponentName cn;

  /**
   * Required for older android versions,
   * initialized by the system
   */
  public HWListener() {
    super();
    service = null;
  }

  /**
   * Returns an instance, only useful when SDK_INT >= LOLLIPOP
   *
   * @param service the music service
   */
  public HWListener(Service service) {
    this.service = service;
  }

  /**
   * Initializer, only useful when SDK_INT >= LOLLIPOP
   */
  void create() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
      mediaSession = new MediaSession(service, "LittleMusicPlayer");

      mediaSession.setCallback(new MediaSession.Callback() {
        @Override
        public void onPlay() {
          service.onMediaControl(Launcher.PLAY);
        }

        @Override
        public void onPause() {
          service.onMediaControl(Launcher.PAUSE);
        }

        @Override
        public void onSkipToNext() {
          service.onMediaControl(Launcher.SKIP);
        }

        @Override
        public void onSkipToPrevious() {
          service.onMediaControl(Launcher.PREVIOUS);
        }

        @Override
        public void onSeekTo(long pos) {
          service.seekTo((int) pos);
        }

        @Override
        public void onStop() {
          service.onMediaControl(Launcher.KILL);
        }

        @Override
        public void onCustomAction(String action, android.os.Bundle args) {
          if ("shuffle".equals(action)) {
            service.onMediaControl(Launcher.SHUFFLE);
          } else if ("close".equals(action)) {
            service.onMediaControl(Launcher.KILL);
          }
        }

        @Override
        public boolean onMediaButtonEvent(Intent mediaButtonIntent) {
          final KeyEvent event = mediaButtonIntent == null
              ? null : mediaButtonIntent.getParcelableExtra(EXTRA_KEY_EVENT);
          if (event != null && event.getAction() == KeyEvent.ACTION_DOWN) {
            final byte action = actionForKeyCode(event.getKeyCode());
            if (action != Launcher.NULL) {
              service.onMediaControl(action);
              return true;
            }
          }
          return super.onMediaButtonEvent(mediaButtonIntent);
        }
      });

      mediaSession.setActive(true);
    } else {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.FROYO) {
        cn = new ComponentName(service, HWListener.class);
        ((AudioManager) service.getSystemService(Context.AUDIO_SERVICE)).registerMediaButtonEventReceiver(cn);
      }
      service.registerReceiver(this, new IntentFilter(Intent.ACTION_MEDIA_BUTTON));
    }
  }

  MediaSession.Token getSessionToken() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP && mediaSession != null)
      return mediaSession.getSessionToken();
    return null;
  }

  void updateMetadata(String title, String artist, long durationMs) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP || mediaSession == null)
      return;
    try {
      final MediaMetadata.Builder metadata = new MediaMetadata.Builder();
      metadata.putString(MediaMetadata.METADATA_KEY_TITLE, title == null ? "" : title);
      if (artist != null && artist.length() > 0)
        metadata.putString(MediaMetadata.METADATA_KEY_ARTIST, artist);
      if (durationMs > 0)
        metadata.putLong(MediaMetadata.METADATA_KEY_DURATION, durationMs);
      mediaSession.setMetadata(metadata.build());
    } catch (Exception ignored) {
    }
  }

  void updatePlaybackState(boolean playing, long positionMs, long durationMs,
                           boolean canPrevious, boolean canNext, boolean shuffle) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP || mediaSession == null)
      return;
    try {
      final PlaybackState.Builder state = new PlaybackState.Builder();
      long actions = PlaybackState.ACTION_PLAY
          | PlaybackState.ACTION_PAUSE
          | PlaybackState.ACTION_PLAY_PAUSE
          | PlaybackState.ACTION_STOP;
      if (canNext)
        actions |= PlaybackState.ACTION_SKIP_TO_NEXT;
      if (canPrevious)
        actions |= PlaybackState.ACTION_SKIP_TO_PREVIOUS;
      if (durationMs > 0)
        actions |= PlaybackState.ACTION_SEEK_TO;
      state.setActions(actions);
      state.addCustomAction("shuffle", shuffle ? "Shuffle on" : "Shuffle off", R.drawable.ic_shuffle);
      state.addCustomAction("close", "Close", R.drawable.ic_close);

      final int playbackState = playing ? PlaybackState.STATE_PLAYING : PlaybackState.STATE_PAUSED;
      state.setState(playbackState, Math.max(0, positionMs), playing ? 1f : 0f);
      mediaSession.setPlaybackState(state.build());
    } catch (Exception ignored) {
    }
  }

  @Override
  public void setState(boolean playing, boolean looping) {
    // Playback state is pushed with position/duration via updatePlaybackState().
  }

  /**
   * Get ready to be destroyed, only useful when SDK_INT >= LOLLIPOP
   */
  @Override
  public void onMediaPlayerReset() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
      if (mediaSession != null) {
        mediaSession.setActive(false);
        mediaSession.release();
        mediaSession = null;
      }
    } else {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.FROYO) {
        ((AudioManager) service.getSystemService(Context.AUDIO_SERVICE)).unregisterMediaButtonEventReceiver(cn);
      }
      try {
        service.unregisterReceiver(this);
      } catch (Exception ignored) {
      }
    }
  }

  @Override
  public void onMediaPlayerDestroy() {
  }

  private static byte actionForKeyCode(int keyCode) {
    switch (keyCode) {
      case KeyEvent.KEYCODE_MEDIA_PLAY:
        return Launcher.PLAY;
      case KeyEvent.KEYCODE_MEDIA_PAUSE:
        return Launcher.PAUSE;
      case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
        return Launcher.PLAY_PAUSE;
      case KeyEvent.KEYCODE_MEDIA_NEXT:
        return Launcher.SKIP;
      case KeyEvent.KEYCODE_MEDIA_PREVIOUS:
        return Launcher.PREVIOUS;
      case KeyEvent.KEYCODE_MEDIA_STOP:
        return Launcher.KILL;
      default:
        return Launcher.NULL;
    }
  }

  /**
   * Responds to media keycodes (ie. from bluetooth ear phones, etc.).
   */
  @Override
  public void onReceive(Context context, Intent intent) {
    if (intent == null)
      return;
    final KeyEvent event = intent.getParcelableExtra(EXTRA_KEY_EVENT);
    if (event != null && event.getAction() == KeyEvent.ACTION_DOWN) {
      final byte action = actionForKeyCode(event.getKeyCode());
      if (action != Launcher.NULL) {
        final Intent serviceIntent = new Intent(context, Service.class);
        serviceIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_HISTORY);
        serviceIntent.putExtra(Launcher.TYPE, action);
        context.startService(serviceIntent);
      }
    }
  }
}
