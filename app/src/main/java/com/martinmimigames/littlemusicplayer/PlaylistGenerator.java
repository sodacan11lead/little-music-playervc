package com.martinmimigames.littlemusicplayer;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.webkit.MimeTypeMap;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.InputStream;
import java.util.Locale;
import java.util.Scanner;

final class PlaylistGenerator {

    private final Context context;
    private final Playlist playlist;
    private final M3UParser m3UParser;

    PlaylistGenerator(Context context, Playlist playlist) {
        this.context = context;
        this.playlist = playlist;
        this.m3UParser = new M3UParser(context, this);
    }

    /**
     * Get the mime type of the Uri.
     *
     * @param location the Uri to obtain the mime type from
     * @return mime type, or null if invalid/unavailable
     */
    private String getMimeType(Uri location) {
        String scheme = location.getScheme();
        if ("content".equals(scheme)) {
            return context.getContentResolver().getType(location);
        }
        String path = location.getPath();
        if (path == null)
            path = location.toString();
        String name = new File(path).getName();
        int lastDot = name.lastIndexOf('.');
        if (lastDot >= 0 && lastDot + 1 < name.length()) {
            String extension = name.substring(lastDot + 1).toLowerCase(Locale.US);
            return MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension);
        }
        return null;
    }

    private String getTitle(Uri location) {
        if ("content".equals(location.getScheme())) {
            try (Cursor cursor = context.getContentResolver().query(
                    location, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
                if (cursor != null && cursor.moveToFirst()) {
                    String name = cursor.getString(0);
                    if (name != null && name.trim().length() > 0)
                        return name;
                }
            } catch (Exception ignored) {
            }
            String segment = location.getLastPathSegment();
            if (segment != null && segment.length() > 0)
                return segment;
            return location.toString();
        }
        String path = location.getPath();
        if (path != null) {
            String name = new File(path).getName();
            if (name.length() > 0)
                return name;
        }
        String segment = location.getLastPathSegment();
        return segment != null && segment.length() > 0 ? segment : location.toString();
    }

    private boolean isPlaylist(Uri location) {
        String mimeType = getMimeType(location);
        if (mimeType != null) {
            mimeType = mimeType.toLowerCase(Locale.US);
            if (mimeType.equals("audio/x-mpegurl")
                    || mimeType.equals("audio/mpegurl")
                    || mimeType.equals("application/vnd.apple.mpegurl")
                    || mimeType.equals("application/x-mpegurl"))
                return true;
        }
        String path = location.getPath();
        if (path == null)
            path = location.getLastPathSegment();
        if (path == null)
            return false;
        path = path.toLowerCase(Locale.US);
        return path.endsWith(".m3u") || path.endsWith(".m3u8");
    }

    void generate(Uri location) {
        if (location == null)
            return;
        generate(getTitle(location), location);
    }

    void generate(String title, Uri location) {
        if (location == null)
            return;
        boolean allowLoop = true;
        String scheme = location.getScheme();
        // if statement to handle null
        if ("http".equals(scheme) || "https".equals(scheme)) {
            allowLoop = false;
        } else if (isPlaylist(location)) {
            // special processing if it is a m3u file
            m3UParser.parse(location);
            return;
        }

        var entry = new Playlist.Entry();
        entry.title = title;
        entry.location = location;
        entry.canLoop = allowLoop;
        playlist.add(entry);
    }

    static final class M3UParser {

        private final Context context;
        private final PlaylistGenerator generator;

        M3UParser(Context context, PlaylistGenerator generator) {
            this.context = context;
            this.generator = generator;
        }

        void parse(Uri m3uLocation) {
            try (Scanner input = openScanner(m3uLocation)) {
                parse(input);
            } catch (FileNotFoundException e) {
                Exceptions.throwError(context, "File not found!\nLocation: " + m3uLocation);
            } catch (SecurityException e) {
                Exceptions.throwError(context, Exceptions.Security);
            }
        }

        private Scanner openScanner(Uri location) throws FileNotFoundException {
            if ("content".equals(location.getScheme())) {
                InputStream stream = context.getContentResolver().openInputStream(location);
                if (stream == null)
                    throw new FileNotFoundException(location.toString());
                return new Scanner(stream);
            }
            String path = location.getPath();
            if (path == null)
                path = location.toString();
            return new Scanner(new File(path));
        }

        private void parse(Scanner input) {
            while (input.hasNextLine()) {
                String line = input.nextLine().trim();
                if (line.length() == 0)
                    continue;
                if (line.startsWith("#EXTINF:")) {
                    String title = null;
                    int comma = line.indexOf(',');
                    if (comma >= 0 && comma + 1 < line.length())
                        title = line.substring(comma + 1).trim();
                    if (!input.hasNextLine())
                        break;
                    String locationLine = input.nextLine().trim();
                    if (locationLine.length() == 0 || locationLine.startsWith("#"))
                        continue;
                    Uri location = Uri.parse(locationLine);
                    if (title == null || title.length() == 0)
                        title = generator.getTitle(location);
                    generator.generate(title, location);
                } else if (!line.startsWith("#")) {
                    Uri location = Uri.parse(line);
                    generator.generate(generator.getTitle(location), location);
                }
            }
        }
    }
}
