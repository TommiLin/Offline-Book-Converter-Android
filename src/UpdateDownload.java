package io.github.tommilin.bookconverter;

import java.io.*;
import java.net.*;
import java.security.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Downloads only the official APK and verifies its exact size and GitHub SHA-256. */
final class UpdateDownload {
    interface Progress { void changed(long bytes, long total); }
    static final long MAX_SIZE = 256L * 1024 * 1024;
    final AtomicBoolean cancelled = new AtomicBoolean();
    private volatile HttpURLConnection connection;

    void cancel() {
        cancelled.set(true);
        HttpURLConnection current = connection;
        if (current != null) current.disconnect();
    }

    File download(AppUpdates.Release release, File folder, Progress progress) throws Exception {
        String expectedUrl = AppUpdates.REPO + "/releases/download/v" + release.version
            + "/OfflineBookConverter-Android-" + release.version + ".apk";
        if (!expectedUrl.equals(release.url)) throw new IOException("Unexpected update download address.");
        if (release.size <= 0 || release.size > MAX_SIZE) throw new IOException("Invalid update size.");
        if (!release.digest.matches("sha256:[0-9a-fA-F]{64}"))
            throw new IOException("No SHA-256 checksum is available for this update.");
        if (!folder.isDirectory() && !folder.mkdirs()) throw new IOException("Could not create update storage.");
        if (folder.getUsableSpace() < release.size + 8L * 1024 * 1024)
            throw new IOException("Not enough free space to download the update.");
        File part = new File(folder, "update.part"), result = new File(folder, "update.apk");
        boolean complete = false;
        try {
            URL url = new URL(release.url);
            for (int redirects = 0; ; redirects++) {
                checkCancelled();
                if (!allowedUrl(url) || redirects > 5) throw new IOException("Unexpected update redirect.");
                connection = (HttpURLConnection) url.openConnection();
                connection.setInstanceFollowRedirects(false);
                connection.setConnectTimeout(10000);
                connection.setReadTimeout(15000);
                connection.setRequestProperty("Accept-Encoding", "identity");
                connection.setRequestProperty("User-Agent", "OfflineBookConverter-Android");
                int status = connection.getResponseCode();
                if (status == 301 || status == 302 || status == 303 || status == 307 || status == 308) {
                    String next = connection.getHeaderField("Location");
                    connection.disconnect();
                    if (next == null) throw new IOException("Missing update redirect.");
                    url = new URL(url, next);
                    continue;
                }
                if (status != 200) throw new IOException("Download failed (HTTP " + status + ").");
                long length = connection.getContentLengthLong();
                if (length >= 0 && length != release.size) throw new IOException("Update size does not match the release.");
                try (InputStream input = connection.getInputStream(); OutputStream output = new FileOutputStream(part)) {
                    copyAndVerify(input, output, release.size, release.digest.substring(7), progress, cancelled);
                }
                checkCancelled();
                if (result.exists() && !result.delete()) throw new IOException("Could not replace the previous update.");
                if (!part.renameTo(result)) throw new IOException("Could not save the update.");
                complete = true;
                return result;
            }
        } finally {
            if (connection != null) connection.disconnect();
            connection = null;
            if (!complete) part.delete();
        }
    }

    static boolean allowedUrl(URL url) {
        String host = url.getHost();
        return "https".equals(url.getProtocol()) && url.getUserInfo() == null
            && (url.getPort() == -1 || url.getPort() == 443)
            && ("github.com".equals(host) || "release-assets.githubusercontent.com".equals(host)
                || "objects.githubusercontent.com".equals(host) || "github-releases.githubusercontent.com".equals(host));
    }

    static void copyAndVerify(InputStream input, OutputStream output, long size, String expected,
            Progress progress, AtomicBoolean cancelled) throws Exception {
        if (size <= 0 || size > MAX_SIZE) throw new IOException("Invalid update size.");
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        byte[] buffer = new byte[64 * 1024];
        long count = 0;
        int read;
        while ((read = input.read(buffer)) != -1) {
            if (cancelled.get()) throw new InterruptedIOException("Download cancelled.");
            count += read;
            if (count > size) throw new IOException("Downloaded update is larger than expected.");
            digest.update(buffer, 0, read);
            output.write(buffer, 0, read);
            progress.changed(count, size);
        }
        if (cancelled.get()) throw new InterruptedIOException("Download cancelled.");
        if (count != size) throw new IOException("The update download is incomplete.");
        StringBuilder actual = new StringBuilder();
        for (byte value : digest.digest()) actual.append(String.format(java.util.Locale.ROOT, "%02x", value & 255));
        if (!actual.toString().equalsIgnoreCase(expected)) throw new IOException("Update checksum verification failed.");
    }

    private void checkCancelled() throws InterruptedIOException {
        if (cancelled.get()) throw new InterruptedIOException("Download cancelled.");
    }
}
