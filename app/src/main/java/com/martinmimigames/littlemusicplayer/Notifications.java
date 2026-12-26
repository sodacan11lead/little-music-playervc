package com.martinmimigames.littlemusicplayer;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.media.session.MediaSession;

import java.util.Locale;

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
  private NotificationManager notificationManager;
  /**
   * notification for playback control
   */
  Notification notification;

  public Notifications(Service service) {
    this.service = service;
  }

  private NotificationManager getNotificationManager() {
    if (notificationManager == null)
      notificationManager = (NotificationManager) service.getSystemService(Context.NOTIFICATION_SERVICE);
    return notificationManager;
  }

  public void create() {
    final NotificationManager manager = getNotificationManager();
    if (manager == null)
      return;
    final NotificationChannel notificationChannel = new NotificationChannel(
        NOTIFICATION_CHANNEL, "Playback Control", NotificationManager.IMPORTANCE_LOW);
    notificationChannel.setDescription("Notification audio controls");
    notificationChannel.setSound(null, null);
    notificationChannel.setVibrationPattern(null);
    manager.createNotificationChannel(notificationChannel);
  }

  void show(String title, String artist, boolean playing, long positionMs, long durationMs,
            boolean shuffle) {
    if (title == null)
      title = "";
    if (positionMs < 0)
      positionMs = 0;
    if (durationMs < 0)
      durationMs = 0;
    if (durationMs > 0 && positionMs > durationMs)
      positionMs = durationMs;

    final Notification.Builder builder = new Notification.Builder(service, NOTIFICATION_CHANNEL);
    builder.setSmallIcon(R.drawable.ic_notif);
    builder.setContentTitle(title);
    builder.setContentText(buildContentText(artist, playing, positionMs, durationMs, shuffle));
    builder.setSound(null);
    builder.setVibrate(null);
    builder.setShowWhen(false);
    builder.setCategory(Notification.CATEGORY_TRANSPORT);
    builder.setVisibility(Notification.VISIBILITY_PUBLIC);

    final PendingIntent playPauseIntent = controlIntent(2, Launcher.PLAY_PAUSE);
    final PendingIntent previousIntent = controlIntent(4, Launcher.PREVIOUS);
    final PendingIntent nextIntent = controlIntent(3, Launcher.SKIP);
    final PendingIntent shuffleIntent = controlIntent(5, Launcher.SHUFFLE);
    final PendingIntent killIntent = controlIntent(1, Launcher.KILL);

    if (durationMs > 0)
      builder.setProgress((int) durationMs, (int) positionMs, false);
    builder.setContentIntent(openAppIntent());

    builder.addAction(R.drawable.ic_previous, "Previous", previousIntent);
    builder.addAction(playing ? R.drawable.ic_pause : R.drawable.ic_play,
        playing ? "Pause" : "Play", playPauseIntent);
    builder.addAction(R.drawable.ic_next, "Next", nextIntent);
    builder.addAction(shuffle ? R.drawable.ic_shuffle_on : R.drawable.ic_shuffle,
        shuffle ? "Shuffle on" : "Shuffle off", shuffleIntent);
    builder.addAction(R.drawable.ic_close, "Close", killIntent);

    final Notification.MediaStyle style = new Notification.MediaStyle();
    final MediaSession.Token token = service.hwListener.getSessionToken();
    if (token != null)
      style.setMediaSession(token);
    style.setShowActionsInCompactView(0, 1, 2);
    builder.setStyle(style);

    notification = builder.build();
    final NotificationManager manager = getNotificationManager();
    if (manager != null)
      manager.notify(NOTIFICATION_ID, notification);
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
    final Intent intent = new Intent(service, Service.class)
        .addFlags(Intent.FLAG_ACTIVITY_NO_HISTORY)
        .putExtra(Launcher.TYPE, action);
    return PendingIntent.getService(service, id, intent,
        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
  }

  private PendingIntent openAppIntent() {
    final Intent intent = new Intent(service, NowPlayingActivity.class)
        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
    return PendingIntent.getActivity(service, 0, intent,
        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
  }

  void cancel() {
    final NotificationManager manager = getNotificationManager();
    if (manager != null)
      manager.cancel(NOTIFICATION_ID);
  }
}
