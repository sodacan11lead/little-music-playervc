package com.martinmimigames.littlemusicplayer;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.PorterDuff;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.DocumentsContract;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.Locale;

/**
 * main library screen and intent dispatcher
 */
public class Launcher extends Activity {

    public static final String TYPE = "type";
    public static final byte NULL = 0;
    public static final byte PLAY_PAUSE = 1;
    public static final byte KILL = 2;
    public static final byte PLAY = 3;
    public static final byte PAUSE = 4;
    public static final byte LOOP = 5;
    public static final byte SKIP = 6;
    public static final byte PREVIOUS = 7;
    public static final byte SHUFFLE = 8;
    public static final byte SEEK = 9;
    private static final int FILE_REQUEST_CODE = 44130840;
    private static final int FOLDER_REQUEST_CODE = 44130841;
    private static final int AUDIO_PERMISSION_REQUEST_CODE = 44130842;

    @SuppressLint("InlinedApi")
    private static final String[] FOLDER_PROJECTION = {
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_MIME_TYPE
    };

    private final ArrayList<Library.Song> allSongs = new ArrayList<>();
    private final ArrayList<Library.Song> songs = new ArrayList<>();
    private SongAdapter songAdapter;
    private ListView songList;
    private View emptyState;
    private TextView libraryStatus;
    private Button libraryPermission;
    private TextView libraryCount;
    private EditText searchInput;
    private View miniPlayer;
    private TextView miniTitle;
    private TextView miniArtist;
    private ImageButton miniPlay;
    private ImageButton miniNext;
    private ImageButton miniPrevious;
    private ImageButton miniShuffle;
    private ProgressBar miniProgress;
    private boolean loading;
    private boolean loaded;
    private boolean permissionRequested;
    private long lastHighlightMediaId = Long.MIN_VALUE;
    private boolean lastHighlightPlaying;
    private int colorAccent;
    private int colorForeground;
    private int colorSecondary;

    private final Handler uiHandler = new Handler(Looper.getMainLooper());
    private final Runnable uiTicker = new Runnable() {
        @Override
        public void run() {
            updateNowPlayingUi();
            uiHandler.postDelayed(this, 500);
        }
    };

    /**
     * setup screen or redirect incoming play requests to the service
     */
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);
        setupViews();

        if (!isPlayIntent(getIntent()))
            return;

        onIntent(getIntent());
    }

    @SuppressWarnings("deprecation")
    private int color(int resId) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M)
            return getResources().getColor(resId, getTheme());
        return getResources().getColor(resId);
    }

    private void setupViews() {
        colorAccent = color(R.color.accent);
        colorForeground = color(R.color.foreground);
        colorSecondary = color(R.color.secondary);

        findViewById(R.id.file_opener).setOnClickListener(v -> {
            final Intent fileIntent = new Intent(Intent.ACTION_GET_CONTENT);
            fileIntent.setType("audio/*");
            startActivityForResult(fileIntent, Launcher.FILE_REQUEST_CODE);
        });

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            findViewById(R.id.folder_opener).setVisibility(View.VISIBLE);
            findViewById(R.id.folder_opener).setOnClickListener(v -> {
                final Intent folderIntent = new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
                startActivityForResult(folderIntent, Launcher.FOLDER_REQUEST_CODE);
            });
        }

        findViewById(R.id.settings_button).setOnClickListener(v -> openSettings());
        findViewById(R.id.search_button).setOnClickListener(v -> toggleSearch());

        libraryCount = findViewById(R.id.library_count);
        searchInput = findViewById(R.id.search_input);
        searchInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                if (loaded)
                    applyFilter();
            }
        });

        songAdapter = new SongAdapter();
        songList = findViewById(R.id.song_list);
        songList.setAdapter(songAdapter);
        songList.setOnItemClickListener((parent, view, position, id) -> playSong(position));

        emptyState = findViewById(R.id.empty_state);
        libraryStatus = findViewById(R.id.library_status);
        libraryPermission = findViewById(R.id.library_permission);
        libraryPermission.setOnClickListener(v -> onPermissionButton());

        miniPlayer = findViewById(R.id.mini_player);
        miniTitle = findViewById(R.id.mini_title);
        miniArtist = findViewById(R.id.mini_artist);
        miniPlay = findViewById(R.id.mini_play);
        miniNext = findViewById(R.id.mini_next);
        miniPrevious = findViewById(R.id.mini_previous);
        miniShuffle = findViewById(R.id.mini_shuffle);
        miniProgress = findViewById(R.id.mini_progress);
        miniPlay.setOnClickListener(v -> sendControl(PLAY_PAUSE));
        miniNext.setOnClickListener(v -> sendControl(SKIP));
        miniPrevious.setOnClickListener(v -> sendControl(PREVIOUS));
        miniShuffle.setOnClickListener(v -> sendControl(SHUFFLE));
        miniShuffle.setColorFilter(colorSecondary, PorterDuff.Mode.SRC_ATOP);
    }

    private void sendControl(byte action) {
        final Intent intent = new Intent(this, Service.class);
        intent.putExtra(TYPE, action);
        startService(intent);
    }

    private void toggleSearch() {
        final boolean show = searchInput.getVisibility() != View.VISIBLE;
        searchInput.setVisibility(show ? View.VISIBLE : View.GONE);
        final InputMethodManager imm = (InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
        if (show) {
            searchInput.requestFocus();
            if (imm != null)
                imm.showSoftInput(searchInput, InputMethodManager.SHOW_IMPLICIT);
        } else {
            searchInput.setText("");
            if (imm != null)
                imm.hideSoftInputFromWindow(searchInput.getWindowToken(), 0);
        }
    }

    private static boolean isPlayIntent(Intent intent) {
        if (intent == null || intent.getAction() == null)
            return false;
        final String action = intent.getAction();
        return Intent.ACTION_VIEW.equals(action)
                || Intent.ACTION_SEND.equals(action)
                || Intent.ACTION_SEND_MULTIPLE.equals(action);
    }

    private void openSettings() {
        Intent intent;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS);
            intent.putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName());
        } else {
            intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
            intent.setData(Uri.fromParts("package", getPackageName(), null));
        }
        try {
            startActivity(intent);
        } catch (Exception ignored) {
        }
    }

    private void openAppSettings() {
        final Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
        intent.setData(Uri.fromParts("package", getPackageName(), null));
        try {
            startActivity(intent);
        } catch (Exception ignored) {
        }
    }

    private static String requiredAudioPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
            return Manifest.permission.READ_MEDIA_AUDIO;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M)
            return Manifest.permission.READ_EXTERNAL_STORAGE;
        return null;
    }

    private boolean hasAudioPermission() {
        final String permission = requiredAudioPermission();
        if (permission == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.M)
            return true;
        return checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED;
    }

    private void onPermissionButton() {
        final String permission = requiredAudioPermission();
        if (permission == null) {
            loadSongs();
            return;
        }
        if (permissionRequested && !shouldShowRequestPermissionRationale(permission)) {
            openAppSettings();
            return;
        }
        permissionRequested = true;
        requestPermissions(new String[]{permission}, AUDIO_PERMISSION_REQUEST_CODE);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != AUDIO_PERMISSION_REQUEST_CODE)
            return;
        final boolean granted = grantResults.length > 0
                && grantResults[0] == PackageManager.PERMISSION_GRANTED;
        if (granted) {
            loadSongs();
        } else {
            showPermissionNeeded();
        }
    }

    private void showEmptyState(String message) {
        libraryStatus.setText(message);
        libraryPermission.setVisibility(View.GONE);
        emptyState.setVisibility(View.VISIBLE);
        songList.setVisibility(View.GONE);
    }

    private void showList() {
        emptyState.setVisibility(View.GONE);
        songList.setVisibility(View.VISIBLE);
    }

    private void showPermissionNeeded() {
        loaded = false;
        allSongs.clear();
        songs.clear();
        songAdapter.notifyDataSetChanged();
        updateLibraryCount();
        libraryStatus.setText("Allow access to your music to list the songs on this device.");
        final String permission = requiredAudioPermission();
        final boolean mustOpenSettings = permission != null
                && permissionRequested
                && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M
                && !shouldShowRequestPermissionRationale(permission);
        libraryPermission.setText(mustOpenSettings ? "Open app settings" : "Allow music access");
        libraryPermission.setVisibility(View.VISIBLE);
        emptyState.setVisibility(View.VISIBLE);
        songList.setVisibility(View.GONE);
    }

    private void loadSongs() {
        if (loading)
            return;
        loading = true;
        libraryPermission.setVisibility(View.GONE);
        libraryStatus.setText("Loading songs…");
        emptyState.setVisibility(View.VISIBLE);
        songList.setVisibility(View.GONE);
        final Context appContext = getApplicationContext();

        new Thread(() -> {
            final ArrayList<Library.Song> result = Library.load(appContext);
            runOnUiThread(() -> {
                loading = false;
                if (isFinishing())
                    return;
                loaded = true;
                allSongs.clear();
                allSongs.addAll(result);
                applyFilter();
            });
        }, "library-loader").start();
    }

    private void updateLibraryCount() {
        if (!loaded) {
            libraryCount.setText("0 songs");
            return;
        }
        final String query = searchInput.getText().toString().trim();
        if (query.length() > 0)
            libraryCount.setText(songs.size() + " of " + allSongs.size() + " songs");
        else
            libraryCount.setText(allSongs.size() + (allSongs.size() == 1 ? " song" : " songs"));
    }

    private void applyFilter() {
        final String query = searchInput.getText().toString().trim().toLowerCase(Locale.US);
        songs.clear();
        if (query.length() == 0) {
            songs.addAll(allSongs);
        } else {
            for (Library.Song song : allSongs) {
                if (song.title.toLowerCase(Locale.US).contains(query)
                        || song.artist.toLowerCase(Locale.US).contains(query))
                    songs.add(song);
            }
        }
        songAdapter.notifyDataSetChanged();
        updateLibraryCount();
        if (songs.isEmpty()) {
            showEmptyState(allSongs.isEmpty()
                    ? "No songs found on this device."
                    : "No songs match your search.");
        } else {
            showList();
        }
    }

    private void playSong(int position) {
        if (position < 0 || position >= songs.size())
            return;
        final Library.Song song = songs.get(position);
        final Intent intent = new Intent(this, Service.class);
        intent.setAction(Service.ACTION_PLAY_LIBRARY);
        intent.putExtra(Service.EXTRA_SONG_ID, song.id);
        startService(intent);
    }

    private static String formatDuration(long durationMs) {
        final long totalSeconds = durationMs / 1000;
        final long minutes = totalSeconds / 60;
        final long seconds = totalSeconds % 60;
        return String.format(Locale.US, "%d:%02d", minutes, seconds);
    }

    private void updateNowPlayingUi() {
        final NowPlaying.State state = NowPlaying.current;
        if (state.title == null || state.title.length() == 0) {
            miniPlayer.setVisibility(View.GONE);
            if (lastHighlightMediaId != Long.MIN_VALUE) {
                lastHighlightMediaId = Long.MIN_VALUE;
                lastHighlightPlaying = false;
                songAdapter.notifyDataSetChanged();
            }
            return;
        }
        miniPlayer.setVisibility(View.VISIBLE);
        miniTitle.setText(state.title);
        miniArtist.setText(state.artist != null && state.artist.length() > 0
                ? state.artist : "Unknown artist");
        miniPlay.setImageResource(state.playing ? R.drawable.ic_pause : R.drawable.ic_play);
        miniPlay.setContentDescription(state.playing ? "Pause" : "Play");
        miniNext.setEnabled(state.hasNext);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.HONEYCOMB)
            miniNext.setAlpha(state.hasNext ? 1f : 0.35f);
        miniShuffle.setSelected(state.shuffle);
        miniShuffle.setImageResource(state.shuffle ? R.drawable.ic_shuffle_on : R.drawable.ic_shuffle);
        miniShuffle.setContentDescription(state.shuffle ? "Shuffle on" : "Shuffle off");
        miniShuffle.setColorFilter(state.shuffle ? colorAccent : colorSecondary, PorterDuff.Mode.SRC_ATOP);
        if (state.durationMs > 0) {
            final long progress = state.positionMs * 1000 / state.durationMs;
            miniProgress.setProgress((int) Math.max(0, Math.min(1000, progress)));
        } else {
            miniProgress.setProgress(0);
        }
        if (lastHighlightMediaId != state.mediaId || lastHighlightPlaying != state.playing) {
            lastHighlightMediaId = state.mediaId;
            lastHighlightPlaying = state.playing;
            songAdapter.notifyDataSetChanged();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (isFinishing())
            return;
        if (hasAudioPermission()) {
            if (!loaded && !loading)
                loadSongs();
        } else {
            showPermissionNeeded();
        }
        uiHandler.removeCallbacks(uiTicker);
        updateNowPlayingUi();
        uiHandler.postDelayed(uiTicker, 500);
    }

    @Override
    protected void onPause() {
        uiHandler.removeCallbacks(uiTicker);
        super.onPause();
    }

    /**
     * redirect call to actual logic
     */
    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (isPlayIntent(intent))
            onIntent(intent);
    }

    /**
     * restarts service
     */
    private void onIntent(Intent intent) {
        intent.setClass(this, Service.class);
        stopService(intent);
        startService(intent);

        /* does not need to keep this activity */
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP)
            finishAndRemoveTask();
        else
            finish();
    }

    /**
     * call service control on receiving file
     */
    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent intent) {
        /* if result unusable, discard */
        if (resultCode != Activity.RESULT_OK || intent == null)
            return;
        if (requestCode == Launcher.FILE_REQUEST_CODE) {/* redirect to service */
            intent.setClass(this, Launcher.class);
            intent.setAction(Intent.ACTION_VIEW);
            startActivity(intent);
        } else if (requestCode == Launcher.FOLDER_REQUEST_CODE && Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            final Uri treeUri = intent.getData();
            if (treeUri == null)
                return;
            try {
                getContentResolver().takePersistableUriPermission(
                        treeUri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            } catch (Exception ignored) {
            }
            final ArrayList<Uri> audioList = new ArrayList<>();
            collectAudioFiles(treeUri, DocumentsContract.getTreeDocumentId(treeUri), audioList);
            if (audioList.isEmpty()) {
                Toast.makeText(this, "No audio files found", Toast.LENGTH_SHORT).show();
                return;
            }
            final Intent playIntent = new Intent(this, Launcher.class);
            playIntent.setAction(Intent.ACTION_SEND_MULTIPLE);
            playIntent.putParcelableArrayListExtra(Intent.EXTRA_STREAM, audioList);
            playIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(playIntent);
        }
    }

    private void collectAudioFiles(Uri treeUri, String parentDocumentId, ArrayList<Uri> out) {
        if (parentDocumentId == null)
            return;
        final Uri childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocumentId);
        try (Cursor cursor = getContentResolver().query(childrenUri, FOLDER_PROJECTION, null, null, null)) {
            if (cursor == null)
                return;
            while (cursor.moveToNext()) {
                final String documentId = cursor.getString(0);
                final String mimeType = cursor.getString(1);
                if (documentId == null)
                    continue;
                if (DocumentsContract.Document.MIME_TYPE_DIR.equals(mimeType)) {
                    collectAudioFiles(treeUri, documentId, out);
                } else if (mimeType != null && mimeType.startsWith("audio/")) {
                    out.add(DocumentsContract.buildDocumentUriUsingTree(treeUri, documentId));
                }
            }
        } catch (Exception ignored) {
        }
    }

    private static final class RowHolder {
        TextView title;
        TextView details;
        TextView duration;
    }

    private final class SongAdapter extends BaseAdapter {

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
                row = getLayoutInflater().inflate(R.layout.song_row, parent, false);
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
    }
}
