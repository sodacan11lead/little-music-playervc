package com.martinmimigames.littlemusicplayer;

import android.content.Context;
import android.net.Uri;

import java.util.ArrayList;

final class Playlist {

    private final ArrayList<Entry> entries = new ArrayList<>();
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

    void add(Entry entry) {
        entries.add(entry);
    }

    Entry get(int index) {
        return entries.get(index);
    }

    int size() {
        return entries.size();
    }

    boolean isEmpty() {
        return entries.isEmpty();
    }

    void clear() {
        entries.clear();
    }

    static final class Entry {
        String title;
        String artist;
        Uri location;
        long duration;
        long mediaId = -1;
    }
}
