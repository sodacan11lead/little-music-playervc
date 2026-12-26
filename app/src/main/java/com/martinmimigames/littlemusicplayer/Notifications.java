package com.martinmimigames.littlemusicplayer;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Intent;
import android.media.AudioManager;
import android.media.session.MediaSession;
import android.os.Build;
import android.widget.RemoteViews;

import java.util.Locale;

import mg.utils.notify.NotificationHelper;

class Notifications {

  /**
   * notification channel id
   */
  public static final String NOTIFICATION_CHANNEL = "nc";
  /**
   * notification id
   */
  public static final int NOTIFICATION_ID = 1;
  private final Service service;
  /**
   * notification for playback control
   */
  Notification notification;

  public Notifications(Service service) {
    this.service = service;
  }

  public void create() {
    if (Build.VERSION.SDK_INT >= 26) {
      /* create a notification channel */
      final String name = "Playback Control";
      final String description = "Notification audio controls";
      final int importance = NotificationManager.IMPORTANCE_LOW;
      final android.app.NotificationChannel notificationChannel =
          NotificationHelper.setupNotificationChannel(service, NOTIFICATION_CHANNEL, name, description, importance);
      if (notificationChannel != null) {
        notificationChannel.setSound(null, null);
        notificationChannel.setVibrationPattern(null);
      }
    }
  }

  void show(String title, String artist, boolean playing, long positionMs, long durationMs,
            boolean canPrevious, boolean canNext, boolean shuffle) {
    if (title == null)
      title = "";
    if (positionMs < 0)
      positionMs = 0;
    if (durationMs < 0)
      durationMs = 0;
    if (durationMs > 0 && positionMs > durationMs)
      positionMs = durationMs;

    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.HONEYCOMB) {
      showLegacy(title);
      return;
    }

    final Notification.Builder builder;
    if (Build.VERSION.SDK_INT >= 26) {
      builder = new Notification.Builder(service, NOTIFICATION_CHANNEL);
    } else {
      builder = new Notification.Builder(service);
    }

    builder.setSmallIcon(R.drawable.ic_notif);
    builder.setContentTitle(title);
    builder.setContentText(buildContentText(artist, playing, positionMs, durationMs, shuffle));
    builder.setSound(null);
    builder.setVibrate(null);

    final PendingIntent playPauseIntent = controlIntent(2, Launcher.PLAY_PAUSE);
    final PendingIntent previousIntent = controlIntent(4, Launcher.PREVIOUS);
    final PendingIntent nextIntent = controlIntent(3, Launcher.SKIP);
    final PendingIntent shuffleIntent = controlIntent(5, Launcher.SHUFFLE);
    final PendingIntent killIntent = controlIntent(1, Launcher.KILL);

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN_MR1) {
      builder.setShowWhen(false);
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
      builder.setCategory(Notification.CATEGORY_TRANSPORT);
      builder.setVisibility(Notification.VISIBILITY_PUBLIC);
    }
    if (durationMs > 0)
      builder.setProgress((int) durationMs, (int) positionMs, false);
    builder.setContentIntent(openAppIntent(playPauseIntent));

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN) {
      builder.addAction(R.drawable.ic_previous, "Previous", previousIntent);
      builder.addAction(playing ? R.drawable.ic_pause : R.drawable.ic_play,
          playing ? "Pause" : "Play", playPauseIntent);
      builder.addAction(R.drawable.ic_next, "Next", nextIntent);
      builder.addAction(shuffle ? R.drawable.ic_shuffle_on : R.drawable.ic_shuffle,
          shuffle ? "Shuffle on" : "Shuffle off", shuffleIntent);
      builder.addAction(R.drawable.ic_close, "Close", killIntent);
    }

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
      final Notification.MediaStyle style = new Notification.MediaStyle();
      final MediaSession.Token token = service.hwListener.getSessionToken();
      if (token != null)
        style.setMediaSession(token);
      style.setShowActionsInCompactView(0, 1, 2);
      builder.setStyle(style);
    }

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN) {
      notification = builder.build();
    } else {
      notification = builder.getNotification();
    }
    NotificationHelper.send(service, NOTIFICATION_ID, notification);
  }

  private String buildContentText(String artist, boolean playing, long positionMs,
                                  long durationMs, boolean shuffle) {
    final StringBuilder text = new StringBuilder();
    if (artist != null && artist.trim().length() > 0)
      text.append(artist);
    if (durationMs > 0) {
      if (text.length() > 0)
        text.append(" · ");
      text.append(formatTime(positionMs)).append(" / ").append(formatTime(durationMs));
    }
    if (shuffle) {
      if (text.length() > 0)
        text.append(" · ");
      text.append("Shuffle on");
    }
    if (text.length() == 0) {
      text.append(playing ? "Playing" : "Paused");
    }
    return text.toString();
  }

  private static String formatTime(long durationMs) {
    final long totalSeconds = Math.max(0, durationMs / 1000);
    final long minutes = totalSeconds / 60;
    final long seconds = totalSeconds % 60;
    return String.format(Locale.US, "%d:%02d", minutes, seconds);
  }

  private PendingIntent controlIntent(int id, byte action) {
    int flags = PendingIntent.FLAG_UPDATE_CURRENT;
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M)
      flags |= PendingIntent.FLAG_IMMUTABLE;
    final Intent intent = new Intent(service, Service.class)
        .addFlags(Intent.FLAG_ACTIVITY_NO_HISTORY)
        .putExtra(Launcher.TYPE, action);
    return PendingIntent.getService(service, id, intent, flags);
  }

  private PendingIntent openAppIntent(PendingIntent fallback) {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.JELLY_BEAN)
      return fallback;
    int flags = PendingIntent.FLAG_UPDATE_CURRENT;
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M)
      flags |= PendingIntent.FLAG_IMMUTABLE;
    final Intent intent = new Intent(service, Launcher.class)
        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
    return PendingIntent.getActivity(service, 0, intent, flags);
  }

  private void showLegacy(String title) {
    notification = new Notification();
    notification.contentView = new RemoteViews("com.martinmimigames.littlemusicplayer", R.layout.notif);
    notification.icon = R.drawable.ic_notif;
    notification.audioStreamType = AudioManager.STREAM_MUSIC;
    notification.sound = null;
    notification.vibrate = null;
    notification.contentIntent = controlIntent(2, Launcher.PLAY_PAUSE);
    notification.contentView.setTextViewText(R.id.notif_title, title);
    NotificationHelper.send(service, NOTIFICATION_ID, notification);
  }

  void cancel() {
    NotificationHelper.unsend(service, NOTIFICATION_ID);
  }
}
