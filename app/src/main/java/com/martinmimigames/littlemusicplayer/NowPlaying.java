package com.martinmimigames.littlemusicplayer;

import java.util.concurrent.CopyOnWriteArrayList;

/**
 * In-process snapshot of the current playback. Screens subscribe as listeners
 * instead of polling it.
 */
final class NowPlaying {

  interface Listener {
    void onPlaybackStateChanged();
  }

  static final class State {
    final String title;
    final String artist;
    final long mediaId;
    final boolean playing;
    final boolean shuffle;
    final boolean hasNext;
    final boolean hasPrevious;
    final long positionMs;
    final long durationMs;

    State(String title, String artist, long mediaId, boolean playing, boolean shuffle,
          boolean hasNext, boolean hasPrevious, long positionMs, long durationMs) {
      this.title = title;
      this.artist = artist;
      this.mediaId = mediaId;
      this.playing = playing;
      this.shuffle = shuffle;
      this.hasNext = hasNext;
      this.hasPrevious = hasPrevious;
      this.positionMs = positionMs;
      this.durationMs = durationMs;
    }
  }

  static final State EMPTY = new State("", "", -1, false, false, false, false, 0, 0);
  static volatile State current = EMPTY;

  private static final CopyOnWriteArrayList<Listener> listeners = new CopyOnWriteArrayList<>();

  private NowPlaying() {
  }

  static void update(String title, String artist, long mediaId, boolean playing, boolean shuffle,
                     boolean hasNext, boolean hasPrevious, long positionMs, long durationMs) {
    current = new State(title, artist, mediaId, playing, shuffle, hasNext, hasPrevious,
        positionMs, durationMs);
    notifyListeners();
  }

  static void clear() {
    current = EMPTY;
    notifyListeners();
  }

  static void addListener(Listener listener) {
    if (listener != null && !listeners.contains(listener))
      listeners.add(listener);
  }

  static void removeListener(Listener listener) {
    listeners.remove(listener);
  }

  private static void notifyListeners() {
    for (Listener listener : listeners) {
      listener.onPlaybackStateChanged();
    }
  }
}
