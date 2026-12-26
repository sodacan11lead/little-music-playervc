package com.martinmimigames.littlemusicplayer;

import android.content.Context;
import android.net.Uri;

import java.util.ArrayList;

final class Playlist extends ArrayList<Playlist.Entry> {

    private final PlaylistGenerator generator;

    Playlist(Context context) {
        generator = new PlaylistGenerator(context, this);
    }

    void generate(ArrayList<Uri> locations) {
        if (locations == null)
            return;
        for (var location : locations) {
            generator.generate(location);
        }
    }

    void generate(Uri location) {
        generator.generate(location);
    }

    void generate(String title, Uri location) {
        generator.generate(title, location);
    }

    static final class Entry {
        String title;
        String artist;
        Uri location;
        boolean canLoop;
        long duration;
        long mediaId = -1;
    }
}
