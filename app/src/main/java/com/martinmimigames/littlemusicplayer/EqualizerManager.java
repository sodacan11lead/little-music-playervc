package com.martinmimigames.littlemusicplayer;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.audiofx.Equalizer;

/**
 * Small wrapper around the framework Equalizer effect.
 * Settings are kept in memory and saved as a tiny preference string.
 */
final class EqualizerManager {

  private static final String PREFS = "equalizer";
  private static final String KEY_LEVELS = "band_levels";

  private static Equalizer equalizer;
  private static Context appContext;
  private static int attachedSessionId = -1;
  private static int bandCount;
  private static short[] bandRange;
  private static int[] centerFrequencies;
  private static short[] bandLevels;

  private EqualizerManager() {
  }

  static synchronized void attach(Context context, int sessionId) {
    releaseInternal();
    try {
      appContext = context.getApplicationContext();
      final Equalizer eq = new Equalizer(0, sessionId);
      equalizer = eq;
      final short count = eq.getNumberOfBands();
      final short[] range = eq.getBandLevelRange();
      if (count <= 0 || range == null || range.length < 2) {
        releaseInternal();
        return;
      }
      final int[] frequencies = new int[count];
      for (int i = 0; i < count; i++)
        frequencies[i] = eq.getCenterFreq((short) i);
      final short[] levels = loadLevels(appContext, count, range);
      for (int i = 0; i < count; i++) {
        try {
          eq.setBandLevel((short) i, levels[i]);
        } catch (Exception ignored) {
        }
      }
      attachedSessionId = sessionId;
      bandCount = count;
      bandRange = range;
      centerFrequencies = frequencies;
      bandLevels = levels;
    } catch (Throwable ignored) {
      releaseInternal();
    }
  }

  private static short[] loadLevels(Context context, int count, short[] range) {
    final short[] levels = new short[count];
    final short zero = clamp((short) 0, range[0], range[1]);
    for (int i = 0; i < count; i++)
      levels[i] = zero;
    if (context == null)
      return levels;
    try {
      final String saved = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
          .getString(KEY_LEVELS, null);
      if (saved == null || saved.length() == 0)
        return levels;
      final String[] parts = saved.split(",");
      for (int i = 0; i < count && i < parts.length; i++) {
        try {
          levels[i] = clamp(Short.parseShort(parts[i].trim()), range[0], range[1]);
        } catch (Exception ignored) {
        }
      }
    } catch (Exception ignored) {
    }
    return levels;
  }

  private static void persistLevels() {
    if (appContext == null || bandLevels == null)
      return;
    try {
      final StringBuilder csv = new StringBuilder();
      for (int i = 0; i < bandLevels.length; i++) {
        if (i > 0)
          csv.append(',');
        csv.append(bandLevels[i]);
      }
      final SharedPreferences prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
      prefs.edit().putString(KEY_LEVELS, csv.toString()).apply();
    } catch (Exception ignored) {
    }
  }

  private static short clamp(short value, short min, short max) {
    if (value < min)
      return min;
    if (value > max)
      return max;
    return value;
  }

  static synchronized boolean isReady() {
    return equalizer != null && bandCount > 0 && bandRange != null;
  }

  static synchronized int getBandCount() {
    return isReady() ? bandCount : 0;
  }

  static synchronized short[] getBandLevelRange() {
    if (!isReady())
      return new short[]{0, 0};
    return bandRange.clone();
  }

  static synchronized int[] getCenterFrequencies() {
    if (!isReady() || centerFrequencies == null)
      return new int[0];
    return centerFrequencies.clone();
  }

  static synchronized short getBandLevel(int band) {
    if (!isReady() || band < 0 || band >= bandCount || bandLevels == null)
      return 0;
    return bandLevels[band];
  }

  static synchronized void setBandLevel(int band, short level) {
    if (!isReady() || band < 0 || band >= bandCount || bandLevels == null)
      return;
    final short clamped = clamp(level, bandRange[0], bandRange[1]);
    try {
      equalizer.setBandLevel((short) band, clamped);
    } catch (Exception ignored) {
      return;
    }
    bandLevels[band] = clamped;
    persistLevels();
  }

  static synchronized String[] getPresetNames() {
    if (!isReady())
      return new String[0];
    try {
      final int count = equalizer.getNumberOfPresets();
      if (count <= 0)
        return new String[0];
      final String[] names = new String[count];
      for (int i = 0; i < count; i++) {
        final String name = equalizer.getPresetName((short) i);
        names[i] = name == null || name.length() == 0 ? "Preset " + (i + 1) : name;
      }
      return names;
    } catch (Exception e) {
      return new String[0];
    }
  }

  static synchronized void applyPreset(int preset) {
    if (!isReady())
      return;
    try {
      equalizer.usePreset((short) preset);
    } catch (Exception ignored) {
    }
    for (int i = 0; i < bandCount; i++) {
      try {
        bandLevels[i] = clamp(equalizer.getBandLevel((short) i), bandRange[0], bandRange[1]);
      } catch (Exception ignored) {
        bandLevels[i] = clamp((short) 0, bandRange[0], bandRange[1]);
      }
    }
    persistLevels();
  }

  static synchronized void reset() {
    if (!isReady() || bandLevels == null)
      return;
    final short zero = clamp((short) 0, bandRange[0], bandRange[1]);
    for (int i = 0; i < bandCount; i++) {
      try {
        equalizer.setBandLevel((short) i, zero);
      } catch (Exception ignored) {
      }
      bandLevels[i] = zero;
    }
    persistLevels();
  }

  static synchronized void release(int sessionId) {
    if (sessionId == attachedSessionId)
      releaseInternal();
  }

  private static void releaseInternal() {
    if (equalizer != null) {
      try {
        equalizer.release();
      } catch (Exception ignored) {
      }
    }
    equalizer = null;
    appContext = null;
    attachedSessionId = -1;
    bandCount = 0;
    bandRange = null;
    centerFrequencies = null;
    bandLevels = null;
  }
}
