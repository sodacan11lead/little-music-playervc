package com.martinmimigames.littlemusicplayer;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.PorterDuff;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Locale;

/**
 * Full player screen opened from the notification.
 */
public class NowPlayingActivity extends Activity {

  private TextView titleView;
  private TextView artistView;
  private TextView positionView;
  private TextView durationView;
  private SeekBar seekBar;
  private ImageButton playPauseButton;
  private ImageButton shuffleButton;
  private boolean userSeeking;
  private int colorAccent;
  private int colorSecondary;
  private int colorForeground;

  private final Handler handler = new Handler(Looper.getMainLooper());
  private final Runnable ticker = new Runnable() {
    @Override
    public void run() {
      updateUi();
      handler.postDelayed(this, 500);
    }
  };

  private int color(int resId) {
    return getResources().getColor(resId, getTheme());
  }

  @Override
  protected void onCreate(Bundle savedInstanceState) {
    super.onCreate(savedInstanceState);
    setContentView(R.layout.activity_now_playing);
    colorAccent = color(R.color.accent);
    colorSecondary = color(R.color.secondary);
    colorForeground = color(R.color.foreground);

    titleView = findViewById(R.id.now_title);
    artistView = findViewById(R.id.now_artist);
    positionView = findViewById(R.id.now_position);
    durationView = findViewById(R.id.now_duration);
    seekBar = findViewById(R.id.now_seek);
    playPauseButton = findViewById(R.id.now_play);
    shuffleButton = findViewById(R.id.now_shuffle);

    findViewById(R.id.now_back).setOnClickListener(v -> finish());
    findViewById(R.id.now_previous).setOnClickListener(v -> sendControl(Launcher.PREVIOUS));
    playPauseButton.setOnClickListener(v -> sendControl(Launcher.PLAY_PAUSE));
    findViewById(R.id.now_next).setOnClickListener(v -> sendControl(Launcher.SKIP));
    shuffleButton.setOnClickListener(v -> sendControl(Launcher.SHUFFLE));
    findViewById(R.id.now_equalizer).setOnClickListener(v -> showEqualizer());

    seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
      @Override
      public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
        if (fromUser && NowPlaying.current.durationMs > 0) {
          final long position = NowPlaying.current.durationMs * progress / 1000;
          positionView.setText(formatTime(position));
        }
      }

      @Override
      public void onStartTrackingTouch(SeekBar bar) {
        userSeeking = true;
      }

      @Override
      public void onStopTrackingTouch(SeekBar bar) {
        userSeeking = false;
        final long duration = NowPlaying.current.durationMs;
        if (duration <= 0)
          return;
        final long position = duration * bar.getProgress() / 1000;
        final Intent intent = new Intent(NowPlayingActivity.this, Service.class);
        intent.putExtra(Launcher.TYPE, Launcher.SEEK);
        intent.putExtra(Service.EXTRA_SEEK_MS, (int) position);
        startService(intent);
      }
    });

    updateUi();
  }

  private void sendControl(byte action) {
    final Intent intent = new Intent(this, Service.class);
    intent.putExtra(Launcher.TYPE, action);
    startService(intent);
  }

  private void updateUi() {
    final NowPlaying.State state = NowPlaying.current;
    if (state.title == null || state.title.length() == 0) {
      finish();
      return;
    }
    titleView.setText(state.title);
    artistView.setText(state.artist != null && state.artist.length() > 0
        ? state.artist : "Unknown artist");
    playPauseButton.setImageResource(state.playing ? R.drawable.ic_pause : R.drawable.ic_play);
    playPauseButton.setColorFilter(0xFF00120D, PorterDuff.Mode.SRC_ATOP);
    playPauseButton.setContentDescription(state.playing ? "Pause" : "Play");
    shuffleButton.setSelected(state.shuffle);
    shuffleButton.setImageResource(state.shuffle
        ? R.drawable.ic_shuffle_on : R.drawable.ic_shuffle);
    shuffleButton.setContentDescription(state.shuffle ? "Shuffle on" : "Shuffle off");
    shuffleButton.setColorFilter(state.shuffle ? colorAccent : colorSecondary, PorterDuff.Mode.SRC_ATOP);

    durationView.setText(formatTime(Math.max(0, state.durationMs)));
    if (!userSeeking) {
      if (state.durationMs > 0) {
        final long progress = state.positionMs * 1000 / state.durationMs;
        seekBar.setProgress((int) Math.max(0, Math.min(1000, progress)));
      } else {
        seekBar.setProgress(0);
      }
      positionView.setText(formatTime(Math.max(0, state.positionMs)));
    }
  }

  private static String formatTime(long durationMs) {
    final long totalSeconds = Math.max(0, durationMs / 1000);
    final long minutes = totalSeconds / 60;
    final long seconds = totalSeconds % 60;
    return String.format(Locale.US, "%d:%02d", minutes, seconds);
  }

  private void showEqualizer() {
    if (!EqualizerManager.isReady()) {
      Toast.makeText(this, "Equalizer not supported on this device", Toast.LENGTH_SHORT).show();
      return;
    }
    final int bands = EqualizerManager.getBandCount();
    final short[] range = EqualizerManager.getBandLevelRange();
    if (bands <= 0 || range == null || range.length < 2) {
      Toast.makeText(this, "Equalizer not supported on this device", Toast.LENGTH_SHORT).show();
      return;
    }
    final int min = range[0];
    final int max = range[1];
    final int maxProgress = Math.max(1, max - min);
    final int[] frequencies = EqualizerManager.getCenterFrequencies();
    final float density = getResources().getDisplayMetrics().density;
    final int padding = (int) (16 * density);

    final LinearLayout content = new LinearLayout(this);
    content.setOrientation(LinearLayout.VERTICAL);
    content.setPadding(padding, padding, padding, padding);

    final TextView presetLabel = new TextView(this);
    presetLabel.setText("Preset");
    presetLabel.setTextSize(13f);
    presetLabel.setTextColor(colorForeground);
    content.addView(presetLabel);

    final String[] presetNames = EqualizerManager.getPresetNames();
    final String[] presetOptions = new String[presetNames.length + 1];
    presetOptions[0] = "Custom";
    System.arraycopy(presetNames, 0, presetOptions, 1, presetNames.length);
    final Spinner presetSpinner = new Spinner(this);
    final ArrayAdapter<String> presetAdapter = new ArrayAdapter<>(
        this, android.R.layout.simple_spinner_item, presetOptions);
    presetAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
    presetSpinner.setAdapter(presetAdapter);
    content.addView(presetSpinner);

    final TextView[] labels = new TextView[bands];
    final SeekBar[] bars = new SeekBar[bands];

    for (int i = 0; i < bands; i++) {
      final int index = i;
      final TextView label = new TextView(this);
      label.setTextSize(13f);
      label.setTextColor(colorForeground);
      label.setText(formatBandLabel(frequencies, index, EqualizerManager.getBandLevel(index)));
      labels[i] = label;
      content.addView(label);

      final SeekBar bar = new SeekBar(this);
      bar.setMax(maxProgress);
      bar.setProgress(clamp(EqualizerManager.getBandLevel(index) - min, 0, maxProgress));
      bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
        @Override
        public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
          final short level = (short) (progress + min);
          if (fromUser) {
            EqualizerManager.setBandLevel(index, level);
            if (presetSpinner.getSelectedItemPosition() != 0)
              presetSpinner.setSelection(0);
          }
          labels[index].setText(formatBandLabel(frequencies, index, level));
        }

        @Override
        public void onStartTrackingTouch(SeekBar seekBar) {
        }

        @Override
        public void onStopTrackingTouch(SeekBar seekBar) {
        }
      });
      bars[i] = bar;
      content.addView(bar);
    }

    presetSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
      @Override
      public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
        if (position <= 0)
          return;
        EqualizerManager.applyPreset(position - 1);
        for (int i = 0; i < bands; i++) {
          bars[i].setProgress(clamp(EqualizerManager.getBandLevel(i) - min, 0, maxProgress));
          labels[i].setText(formatBandLabel(frequencies, i, EqualizerManager.getBandLevel(i)));
        }
      }

      @Override
      public void onNothingSelected(AdapterView<?> parent) {
      }
    });

    final Button reset = new Button(this);
    reset.setText("Reset");
    reset.setAllCaps(false);
    reset.setBackgroundResource(R.drawable.bg_button_ghost);
    reset.setTextColor(colorForeground);
    reset.setPadding(padding, padding / 2, padding, padding / 2);
    reset.setOnClickListener(v -> {
      EqualizerManager.reset();
      if (presetSpinner.getSelectedItemPosition() != 0)
        presetSpinner.setSelection(0);
      for (int i = 0; i < bands; i++) {
        final int progress = clamp(EqualizerManager.getBandLevel(i) - min, 0, maxProgress);
        bars[i].setProgress(progress);
        labels[i].setText(formatBandLabel(frequencies, i, EqualizerManager.getBandLevel(i)));
      }
    });
    content.addView(reset);

    final ScrollView scroll = new ScrollView(this);
    scroll.addView(content);
    new AlertDialog.Builder(this)
        .setTitle("Equalizer")
        .setView(scroll)
        .setPositiveButton("Close", null)
        .show();
  }

  private static String formatBandLabel(int[] frequencies, int band, short level) {
    final int milliHz = frequencies != null && band < frequencies.length ? frequencies[band] : 0;
    final double hz = milliHz / 1000.0;
    final String frequency;
    if (hz >= 1000)
      frequency = String.format(Locale.US, "%.1f kHz", hz / 1000.0);
    else
      frequency = String.format(Locale.US, "%d Hz", Math.round(hz));
    return String.format(Locale.US, "%s  %+.1f dB", frequency, level / 100.0);
  }

  private static int clamp(int value, int min, int max) {
    if (value < min)
      return min;
    if (value > max)
      return max;
    return value;
  }

  @Override
  protected void onResume() {
    super.onResume();
    handler.removeCallbacks(ticker);
    updateUi();
    handler.postDelayed(ticker, 500);
  }

  @Override
  protected void onPause() {
    handler.removeCallbacks(ticker);
    super.onPause();
  }
}
