package com.martinmimigames.littlemusicplayer;

import android.content.Context;
import android.net.Uri;

import java.util.ArrayList;
import java.util.Collections;

/**
 * Owns the current playlist, playback order, shuffle state and position.
 */
final class PlaybackQueue {

    private final Playlist playlist;
    private final ArrayList<Integer> order = new ArrayList<>();
    private int orderPosition = -1;
    private boolean shuffleEnabled;

    PlaybackQueue(Context context) {
        playlist = new Playlist(context);
    }

    void generate(Uri location) {
        playlist.generate(location);
    }

    void generate(ArrayList<Uri> locations) {
        playlist.generate(locations);
    }

    void add(Playlist.Entry entry) {
        playlist.add(entry);
    }

    void clear() {
        playlist.clear();
        order.clear();
        orderPosition = -1;
    }

    boolean isEmpty() {
        return playlist.isEmpty();
    }

    void buildOrder(int startIndex) {
        order.clear();
        final int count = playlist.size();
        if (count == 0) {
            orderPosition = -1;
            return;
        }
        if (startIndex < 0 || startIndex >= count)
            startIndex = 0;
        if (shuffleEnabled) {
            order.add(startIndex);
            final ArrayList<Integer> rest = new ArrayList<>(Math.max(0, count - 1));
            for (int i = 0; i < count; i++) {
                if (i != startIndex)
                    rest.add(i);
            }
            Collections.shuffle(rest);
            order.addAll(rest);
            orderPosition = 0;
        } else {
            for (int i = 0; i < count; i++)
                order.add(i);
            orderPosition = startIndex;
        }
    }

    Playlist.Entry current() {
        if (orderPosition < 0 || orderPosition >= order.size())
            return null;
        final int index = order.get(orderPosition);
        if (index < 0 || index >= playlist.size())
            return null;
        return playlist.get(index);
    }

    boolean hasNext() {
        return orderPosition >= 0 && orderPosition + 1 < order.size();
    }

    boolean hasPrevious() {
        return orderPosition > 0 && orderPosition < order.size();
    }

    boolean moveNext() {
        if (!hasNext())
            return false;
        orderPosition++;
        return true;
    }

    boolean movePrevious() {
        if (!hasPrevious())
            return false;
        orderPosition--;
        return true;
    }

    boolean isShuffle() {
        return shuffleEnabled;
    }

    void toggleShuffle() {
        shuffleEnabled = !shuffleEnabled;
        if (playlist.isEmpty() || orderPosition < 0 || orderPosition >= order.size())
            return;
        final int currentOriginal = order.get(orderPosition);
        final int count = playlist.size();
        order.clear();
        if (shuffleEnabled) {
            order.add(currentOriginal);
            final ArrayList<Integer> rest = new ArrayList<>(Math.max(0, count - 1));
            for (int i = 0; i < count; i++) {
                if (i != currentOriginal)
                    rest.add(i);
            }
            Collections.shuffle(rest);
            order.addAll(rest);
            orderPosition = 0;
        } else {
            for (int i = 0; i < count; i++)
                order.add(i);
            orderPosition = currentOriginal;
        }
    }
}
