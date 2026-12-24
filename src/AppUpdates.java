package io.github.tommilin.bookconverter;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import org.json.*;

final class AppUpdates {
    static final String PROJECT = "TommiLin/Offline-Book-Converter-Android";
    static final String REPO = "https://github.com/" + PROJECT;
    static final String RELEASES = REPO + "/releases";

    static final class Release {
        final String version, url, digest;
        final long size;
        Release(String version, JSONObject asset) {
            this.version = version;
            url = asset.optString("browser_download_url");
            digest = asset.optString("digest");
            size = asset.optLong("size", -1);
        }
        Release(String version, String url, String digest, long size) {
            this.version = version;
            this.url = url;
            this.digest = digest;
            this.size = size;
        }
    }

    static String latest(String installed) throws Exception {
        Release release = latestRelease(installed);
        return release == null ? null : release.version;
    }

    static Release latestRelease(String installed) throws Exception {
        try {
            return latestReleaseFromApi(installed);
        } catch (Exception apiError) {
            try {
                return latestFromReleasePage(installed);
            } catch (Exception fallbackError) {
                throw fallbackError;
            }
        }
    }

    private static Release latestReleaseFromApi(String installed) throws Exception {
        URL endpoint = new URL("https://api.github.com/repos/" + PROJECT + "/releases?per_page=30");
        HttpURLConnection connection = (HttpURLConnection)endpoint.openConnection();
        connection.setInstanceFollowRedirects(false);
        connection.setConnectTimeout(6000);
        connection.setReadTimeout(6000);
        connection.setRequestProperty("Accept", "application/vnd.github+json");
        connection.setRequestProperty("User-Agent", "OfflineBookConverter-Android");
        try {
            if (connection.getResponseCode() != 200) throw new IOException("GitHub releases are unavailable.");
            try (InputStream in = connection.getInputStream()) {
                return selectRelease(new JSONArray(new String(Books.read(in, 2 * 1024 * 1024), StandardCharsets.UTF_8)), installed);
            }
        } finally {
            connection.disconnect();
        }
    }

    private static Release latestFromReleasePage(String installed) throws Exception {
        String finalUrl = finalUrl(REPO + "/releases/latest?cb=" + System.currentTimeMillis(), "text/html", false);
        URI uri = new URI(finalUrl);
        String path = uri.getPath();
        String prefix = "/" + PROJECT + "/releases/tag/";
        if (!"github.com".equals(uri.getHost()) || path == null || !path.startsWith(prefix))
            throw new IOException("GitHub release page did not identify a stable release.");
        String tag = path.substring(prefix.length());
        if (tag.endsWith("/")) tag = tag.substring(0, tag.length() - 1);
        if (!tag.matches("v[0-9]{1,6}\\.[0-9]{1,6}\\.[0-9]{1,6}"))
            throw new IOException("GitHub release page returned an invalid version tag.");
        String version = tag.substring(1);
        if (compare(version, installed) <= 0) return null;
        String assetName = "OfflineBookConverter-Android-" + version + ".apk";
        String base = REPO + "/releases/download/" + tag + "/";
        String assetUrl = base + assetName;
        String sums = readText(base + "SHA256SUMS.txt", 1024 * 1024);
        String digest = checksumFor(sums, assetName);
        if (digest == null)
            throw new IOException("The latest release is incomplete: SHA256SUMS.txt is missing the APK.");
        long size = fetchSize(assetUrl);
        return new Release(version, assetUrl, "sha256:" + digest, size);
    }

    private static String checksumFor(String sums, String name) throws IOException {
        String found = null;
        for (String line : sums.split("\\R")) {
            String trimmed = line.trim();
            if (trimmed.isEmpty()) continue;
            String[] parts = trimmed.split("\\s+");
            if (parts.length < 2 || !parts[0].matches("[0-9a-fA-F]{64}")) continue;
            String listed = parts[1].startsWith("*") ? parts[1].substring(1) : parts[1];
            if (!name.equals(listed)) continue;
            if (found != null) throw new IOException("Installer checksum is duplicated.");
            found = parts[0].toLowerCase(Locale.ROOT);
        }
        return found;
    }

    private static String finalUrl(String urlString, String accept, boolean assetHosts) throws IOException {
        URL current = new URL(urlString);
        for (int redirects = 0; redirects <= 5; redirects++) {
            validateUrl(current, assetHosts);
            HttpURLConnection connection = (HttpURLConnection)current.openConnection();
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(6000);
            connection.setReadTimeout(6000);
            connection.setRequestProperty("Accept", accept);
            connection.setRequestProperty("User-Agent", "OfflineBookConverter-Android");
            connection.setRequestProperty("Cache-Control", "no-cache");
            try {
                int status = connection.getResponseCode();
                if (status == 301 || status == 302 || status == 303 || status == 307 || status == 308) {
                    String location = connection.getHeaderField("Location");
                    if (location == null) throw new IOException("Missing update redirect.");
                    URL next = new URL(current, location);
                    validateUrl(next, assetHosts);
                    current = next;
                    continue;
                }
                if (status != 200) throw new IOException("GitHub releases are unavailable.");
                return current.toString();
            } finally {
                connection.disconnect();
            }
        }
        throw new IOException("Too many update redirects.");
    }

    private static String readText(String urlString, int limit) throws IOException {
        URL current = new URL(urlString);
        for (int redirects = 0; redirects <= 5; redirects++) {
            validateUrl(current, true);
            HttpURLConnection connection = (HttpURLConnection)current.openConnection();
            connection.setInstanceFollowRedirects(false);
            connection.setConnectTimeout(6000);
            connection.setReadTimeout(6000);
            connection.setRequestProperty("Accept", "application/octet-stream");
            connection.setRequestProperty("User-Agent", "OfflineBookConverter-Android");
            connection.setRequestProperty("Cache-Control", "no-cache");
            try {
                int status = connection.getResponseCode();
                if (status == 301 || status == 302 || status == 303 || status == 307 || status == 308) {
                    String location = connection.getHeaderField("Location");
                    if (location == null) throw new IOException("Missing update redirect.");
                    URL next = new URL(current, location);
                    validateUrl(next, true);
                    current = next;
                    continue;
                }
                if (status != 200) throw new IOException("GitHub release checksum is unavailable.");
                try (InputStream in = connection.getInputStream()) {
                    return new String(Books.read(in, limit), StandardCharsets.UTF_8);
                }
            } finally {
                connection.disconnect();
            }
        }
        throw new IOException("Too many update redirects.");
    }

    private static long fetchSize(String urlString) throws IOException {
        URL current = new URL(urlString);
        for (int redirects = 0; redirects <= 5; redirects++) {
            validateUrl(current, true);
            HttpURLConnection connection = (HttpURLConnection)current.openConnection();
            connection.setInstanceFollowRedirects(false);
            connection.setRequestMethod("HEAD");
            connection.setConnectTimeout(6000);
            connection.setReadTimeout(6000);
            connection.setRequestProperty("Accept", "application/octet-stream");
            connection.setRequestProperty("User-Agent", "OfflineBookConverter-Android");
            connection.setRequestProperty("Cache-Control", "no-cache");
            try {
                int status = connection.getResponseCode();
                if (status == 301 || status == 302 || status == 303 || status == 307 || status == 308) {
                    String location = connection.getHeaderField("Location");
                    if (location == null) throw new IOException("Missing update redirect.");
                    URL next = new URL(current, location);
                    validateUrl(next, true);
                    current = next;
                    continue;
                }
                if (status != 200) throw new IOException("GitHub release asset is unavailable.");
                long length = connection.getContentLengthLong();
                if (length <= 0) throw new IOException("Could not read update size.");
                return length;
            } finally {
                connection.disconnect();
            }
        }
        throw new IOException("Too many update redirects.");
    }

    private static void validateUrl(URL url, boolean assetHosts) throws IOException {
        if (!"https".equals(url.getProtocol()) || url.getUserInfo() != null)
            throw new IOException("Unexpected update URL.");
        String host = url.getHost();
        boolean allowed = "github.com".equals(host);
        if (assetHosts) {
            allowed = allowed || "release-assets.githubusercontent.com".equals(host)
                || "objects.githubusercontent.com".equals(host)
                || "github-releases.githubusercontent.com".equals(host);
        }
        if (!allowed) throw new IOException("Unexpected update host.");
    }

    static String select(JSONArray releases, String installed) throws JSONException {
        Release release = selectRelease(releases, installed);
        return release == null ? null : release.version;
    }

    static Release selectRelease(JSONArray releases, String installed) throws JSONException {
        String best = installed;
        Release result = null;
        for (int i = 0; i < releases.length(); i++) {
            JSONObject release = releases.getJSONObject(i);
            if (release.optBoolean("draft") || release.optBoolean("prerelease")) continue;
            String tag = release.optString("tag_name");
            if (!tag.matches("v[0-9]{1,6}\\.[0-9]{1,6}\\.[0-9]{1,6}")) continue;
            String version = tag.substring(1);
            if (compare(version, best) <= 0) continue;
            JSONArray assets = release.optJSONArray("assets");
            if (assets == null) continue;
            for (int a = 0; a < assets.length(); a++) {
                JSONObject asset = assets.optJSONObject(a);
                if (asset != null && ("OfflineBookConverter-Android-" + version + ".apk").equals(asset.optString("name"))
                        && "uploaded".equals(asset.optString("state"))) {
                    best = version;
                    result = new Release(version, asset);
                    break;
                }
            }
        }
        return result;
    }

    private static int compare(String a, String b) {
        String[] left = a.split("\\."), right = b.split("\\.");
        for (int i = 0; i < 3; i++) {
            int difference = Integer.compare(Integer.parseInt(left[i]), Integer.parseInt(right[i]));
            if (difference != 0) return difference;
        }
        return 0;
    }
}
