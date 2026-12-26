package com.martinmimigames.littlemusicplayer;


import static android.content.Intent.EXTRA_KEY_EVENT;

import android.content.Intent;
import android.media.MediaMetadata;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.view.KeyEvent;

/**
 * MediaSession and hardware button listener.
 */
public class HWListener implements MediaPlayerStateListener {

  private final Service service;
  private MediaSession mediaSession;

  /**
   * @param service the music service
   */
  public HWListener(Service service) {
    this.service = service;
  }

  void create() {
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
  }

  MediaSession.Token getSessionToken() {
    return mediaSession == null ? null : mediaSession.getSessionToken();
  }

  void updateMetadata(String title, String artist, long durationMs) {
    if (mediaSession == null)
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

  void updatePlaybackState(boolean playing, long positionMs, long durationMs, boolean shuffle) {
    if (mediaSession == null)
      return;
    try {
      final PlaybackState.Builder state = new PlaybackState.Builder();
      long actions = PlaybackState.ACTION_PLAY
          | PlaybackState.ACTION_PAUSE
          | PlaybackState.ACTION_PLAY_PAUSE
          | PlaybackState.ACTION_SKIP_TO_NEXT
          | PlaybackState.ACTION_SKIP_TO_PREVIOUS
          | PlaybackState.ACTION_STOP;
      if (durationMs > 0)
        actions |= PlaybackState.ACTION_SEEK_TO;
      state.setActions(actions);
      state.addCustomAction("shuffle", shuffle ? "Shuffle on" : "Shuffle off",
          shuffle ? R.drawable.ic_shuffle_on : R.drawable.ic_shuffle);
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

  @Override
  public void onMediaPlayerReset() {
    if (mediaSession != null) {
      mediaSession.setActive(false);
      mediaSession.release();
      mediaSession = null;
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
}
