package com.martinmimigames.littlemusicplayer;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

final class Exceptions {
  static final String IllegalArgument = "Cannot open this audio source.";
  static final String IllegalState = "Unusable player state, close app and try again.";
  static final String IO = "Read error, try giving storage permission.";
  static final String Security = "File location protected, cannot be accessed.";
  static final String FormatNotSupported = "Media Player Error, maybe format not support";
  static final String AudioFocus = "Another app is controlling audio playback.";

  private static final Handler MAIN = new Handler(Looper.getMainLooper());

  /**
   * create and display error toast to report errors
   */
  static void throwError(Context context, String msg) {
    if (context == null)
      return;
    final Context app = context.getApplicationContext();
    final Context target = app != null ? app : context;
    if (Looper.myLooper() == Looper.getMainLooper()) {
      Toast.makeText(target, msg, Toast.LENGTH_LONG).show();
    } else {
      MAIN.post(() -> Toast.makeText(target, msg, Toast.LENGTH_LONG).show());
    }
  }
}
