package com.martinmimigames.littlemusicplayer;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;

import java.io.File;

final class PlaylistGenerator {

    private final Context context;
    private final Playlist playlist;

    PlaylistGenerator(Context context, Playlist playlist) {
        this.context = context;
        this.playlist = playlist;
    }

    private String getTitle(Uri location) {
        if ("content".equals(location.getScheme())) {
            try (Cursor cursor = context.getContentResolver().query(
                    location, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
                if (cursor != null && cursor.moveToFirst()) {
                    String name = cursor.getString(0);
                    if (name != null && name.trim().length() > 0)
                        return name;
                }
            } catch (Exception ignored) {
            }
            String segment = location.getLastPathSegment();
            if (segment != null && segment.length() > 0)
                return segment;
            return location.toString();
        }
        String path = location.getPath();
        if (path != null) {
            String name = new File(path).getName();
            if (name.length() > 0)
                return name;
        }
        String segment = location.getLastPathSegment();
        return segment != null && segment.length() > 0 ? segment : location.toString();
    }

    void generate(Uri location) {
        if (location == null)
            return;
        final Playlist.Entry entry = new Playlist.Entry();
        entry.title = getTitle(location);
        entry.location = location;
        playlist.add(entry);
    }
}
