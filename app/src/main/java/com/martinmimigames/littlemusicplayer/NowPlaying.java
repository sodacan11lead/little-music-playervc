package com.martinmimigames.littlemusicplayer;

/**
 * In-process snapshot of the current playback used by the main screen.
 * Byte-sized state: no files or databases.
 */
final class NowPlaying {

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

  private NowPlaying() {
  }

  static void update(String title, String artist, long mediaId, boolean playing, boolean shuffle,
                     boolean hasNext, boolean hasPrevious, long positionMs, long durationMs) {
    current = new State(title, artist, mediaId, playing, shuffle, hasNext, hasPrevious,
        positionMs, durationMs);
  }

  static void clear() {
    current = EMPTY;
  }
}
