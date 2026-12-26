package com.martinmimigames.littlemusicplayer;

import android.content.ContentUris;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.MediaStore;

import java.util.ArrayList;

/**
 * Small, dependency-free wrapper around the system MediaStore audio index.
 * The songs are not copied or stored by the app: every load queries the
 * index that Android already maintains.
 */
final class Library {

  static final class Song {
    final long id;
    final String title;
    final String artist;
    final String album;
    final long duration;

    Song(long id, String title, String artist, String album, long duration) {
      this.id = id;
      this.title = title;
      this.artist = artist;
      this.album = album;
      this.duration = duration;
    }

    Uri uri() {
      return ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id);
    }
  }

  private static final String[] PROJECTION = {
      MediaStore.Audio.Media._ID,
      MediaStore.Audio.Media.TITLE,
      MediaStore.Audio.Media.DISPLAY_NAME,
      MediaStore.Audio.Media.ARTIST,
      MediaStore.Audio.Media.ALBUM,
      MediaStore.Audio.Media.DURATION
  };

  private Library() {
  }

  static ArrayList<Song> load(Context context) {
    final ArrayList<Song> songs = new ArrayList<>();
    final String selection = MediaStore.Audio.Media.IS_MUSIC + " != 0";
    final String sortOrder = MediaStore.Audio.Media.DATE_MODIFIED + " DESC, "
        + MediaStore.Audio.Media.TITLE + " COLLATE NOCASE ASC";
    try (Cursor cursor = context.getContentResolver().query(
        MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
        PROJECTION,
        selection,
        null,
        sortOrder)) {
      if (cursor == null)
        return songs;

      final int idColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID);
      final int titleColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE);
      final int displayNameColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME);
      final int artistColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST);
      final int albumColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM);
      final int durationColumn = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION);

      while (cursor.moveToNext()) {
        final long id = cursor.getLong(idColumn);

        String title = cursor.getString(titleColumn);
        if (title == null || title.trim().length() == 0)
          title = cursor.getString(displayNameColumn);
        if (title == null || title.trim().length() == 0)
          title = "Unknown title";

        String artist = cursor.getString(artistColumn);
        if (artist == null || artist.trim().length() == 0 || "<unknown>".equals(artist))
          artist = "Unknown artist";

        String album = cursor.getString(albumColumn);
        if (album == null)
          album = "";

        final long duration = cursor.getLong(durationColumn);
        songs.add(new Song(id, title, artist, album, duration));
      }
    } catch (Exception ignored) {
      // If the index is temporarily unavailable, simply return what we have.
    }
    return songs;
  }
}
