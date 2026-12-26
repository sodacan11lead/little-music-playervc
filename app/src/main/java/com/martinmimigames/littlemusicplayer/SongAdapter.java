package com.martinmimigames.littlemusicplayer;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.TextView;

import java.util.List;
import java.util.Locale;

final class SongAdapter extends BaseAdapter {

  private final LayoutInflater inflater;
  private final List<Library.Song> songs;
  private final int colorAccent;
  private final int colorForeground;
  private final int colorSecondary;

  SongAdapter(LayoutInflater inflater, List<Library.Song> songs,
              int colorAccent, int colorForeground, int colorSecondary) {
    this.inflater = inflater;
    this.songs = songs;
    this.colorAccent = colorAccent;
    this.colorForeground = colorForeground;
    this.colorSecondary = colorSecondary;
  }

  @Override
  public int getCount() {
    return songs.size();
  }

  @Override
  public Library.Song getItem(int position) {
    return songs.get(position);
  }

  @Override
  public long getItemId(int position) {
    return songs.get(position).id;
  }

  @Override
  public boolean hasStableIds() {
    return true;
  }

  @Override
  public View getView(int position, View convertView, ViewGroup parent) {
    View row = convertView;
    if (row == null) {
      row = inflater.inflate(R.layout.song_row, parent, false);
      final RowHolder holder = new RowHolder();
      holder.title = row.findViewById(R.id.song_title);
      holder.details = row.findViewById(R.id.song_details);
      holder.duration = row.findViewById(R.id.song_duration);
      row.setTag(holder);
    }
    final RowHolder holder = (RowHolder) row.getTag();
    final Library.Song song = songs.get(position);
    final NowPlaying.State state = NowPlaying.current;
    final boolean current = state.title.length() > 0 && state.mediaId >= 0 && state.mediaId == song.id;
    holder.title.setText(song.title);
    holder.details.setText(song.artist);
    holder.duration.setText(song.duration > 0 ? formatDuration(song.duration) : "");
    holder.title.setTextColor(current ? colorAccent : colorForeground);
    holder.details.setTextColor(colorSecondary);
    holder.duration.setTextColor(current ? colorAccent : colorSecondary);
    return row;
  }

  static String formatDuration(long durationMs) {
    final long totalSeconds = durationMs / 1000;
    final long minutes = totalSeconds / 60;
    final long seconds = totalSeconds % 60;
    return String.format(Locale.US, "%d:%02d", minutes, seconds);
  }

  private static final class RowHolder {
    TextView title;
    TextView details;
    TextView duration;
  }
}
