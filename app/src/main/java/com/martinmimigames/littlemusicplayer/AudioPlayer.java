package com.martinmimigames.littlemusicplayer;

import android.media.AudioAttributes;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.net.Uri;
import android.os.Build;

import java.io.IOException;

/**
 * audio playing logic class
 */
class AudioPlayer implements MediaPlayer.OnPreparedListener, MediaPlayer.OnCompletionListener,
    MediaPlayer.OnErrorListener, MediaPlayerStateListener {

  private final Service service;
  private final MediaPlayer mediaPlayer;
  private boolean released;
  private boolean prepared;
  private int audioSessionId;

  /**
   * Initiate an audio player, throws exceptions if failed.
   *
   * @param service  the service initialising this.
   * @param location the Uri containing the location of the audio.
   * @throws IllegalArgumentException when the media player need cookies, but we do not supply it.
   * @throws IllegalStateException    when the media player is not in the correct state.
   * @throws SecurityException        when the audio file is protected and cannot be played.
   * @throws IOException              when the audio file cannot be read.
   */
  public AudioPlayer(Service service, Uri location)
      throws IllegalArgumentException, IllegalStateException, SecurityException, IOException {
    this.service = service;
    /* initiate new audio player */
    mediaPlayer = new MediaPlayer();

    /* configure everything while still in Idle state, before setting the data source */
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.LOLLIPOP) {
      mediaPlayer.setAudioStreamType(AudioManager.STREAM_MUSIC);
    } else {
      mediaPlayer.setAudioAttributes(
          new AudioAttributes.Builder()
              .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
              .setUsage(AudioAttributes.USAGE_MEDIA)
              .build()
      );
    }
    mediaPlayer.setOnPreparedListener(this);
    mediaPlayer.setOnCompletionListener(this);
    mediaPlayer.setOnErrorListener(this);
    mediaPlayer.setDataSource(service, location);
  }

  /**
   * Start preparing asynchronously. Callbacks are delivered on the main looper.
   */
  void start() {
    if (released)
      return;
    try {
      mediaPlayer.prepareAsync();
    } catch (IllegalStateException e) {
      if (released)
        return;
      Exceptions.throwError(service, Exceptions.IllegalState);
      service.playOrDestroy();
    }
  }

  @Override
  public void onPrepared(MediaPlayer mp) {
    if (released)
      return;
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.GINGERBREAD) {
      audioSessionId = mp.getAudioSessionId();
      if (audioSessionId != 0)
        EqualizerManager.attach(service, audioSessionId);
    }
    prepared = true;
    service.setState(true, false);
  }

  /**
   * check if audio is playing
   */
  public boolean isPlaying() {
    if (released || !prepared)
      return false;
    try {
      return mediaPlayer.isPlaying();
    } catch (IllegalStateException e) {
      return false;
    }
  }

  int getCurrentPosition() {
    if (released || !prepared)
      return 0;
    try {
      final int position = mediaPlayer.getCurrentPosition();
      return Math.max(0, position);
    } catch (IllegalStateException e) {
      return 0;
    }
  }

  int getDuration() {
    if (released || !prepared)
      return -1;
    try {
      return mediaPlayer.getDuration();
    } catch (IllegalStateException e) {
      return -1;
    }
  }

  void seekTo(int positionMs) {
    if (released || !prepared)
      return;
    try {
      mediaPlayer.seekTo(Math.max(0, positionMs));
    } catch (IllegalStateException ignored) {
    }
  }

  /**
   * check if audio is looping, always false on < android cupcake (sdk 3)
   */
  public boolean isLooping() {
    if (released || !prepared)
      return false;
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.CUPCAKE) {
      try {
        return mediaPlayer.isLooping();
      } catch (IllegalStateException e) {
        return false;
      }
    } else {
      return false;
    }
  }

  @Override
  public void setState(boolean playing, boolean looping) {
    if (released || !prepared)
      return;
    try {
      mediaPlayer.setLooping(looping);
      if (playing) {
        mediaPlayer.start();
      } else {
        mediaPlayer.pause();
      }
    } catch (IllegalStateException ignored) {
    }
  }

  /**
   * notifies playback completion
   */
  @Override
  public void onCompletion(MediaPlayer mp) {
    if (!released)
      service.onMediaPlayerComplete();
  }

  @Override
  public boolean onError(MediaPlayer mp, int what, int extra) {
    if (released)
      return true;
    Exceptions.throwError(service, Exceptions.FormatNotSupported);
    service.playOrDestroy();
    return true;
  }

  @Override
  public void onMediaPlayerDestroy() {
    interrupt();
  }

  @Override
  public void onMediaPlayerReset() {
    if (released)
      return;
    prepared = false;
    try {
      mediaPlayer.reset();
    } catch (IllegalStateException ignored) {
    }
  }

  /**
   * release and kill service
   */
  void interrupt() {
    if (released)
      return;
    released = true;
    prepared = false;
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.GINGERBREAD && audioSessionId != 0) {
      EqualizerManager.release(audioSessionId);
      audioSessionId = 0;
    }
    try {
      mediaPlayer.release();
    } catch (Exception ignored) {
    }
  }
}
