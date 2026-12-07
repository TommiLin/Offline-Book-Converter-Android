package io.github.tommilin.bookconverter;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

final class BookServer implements AutoCloseable {
    private final ServerSocket listener;
    private final File library;
    private static final String DOWNLOAD_PATH = "/b/";
    private static final int PORT = 8080;
    private Socket client;

    BookServer(InetAddress address, File library) throws IOException {
        this.library = library;
        listener = new ServerSocket(PORT, 4, address);
        Thread thread = new Thread(this::serve, "book-sharing");
        thread.setDaemon(true);
        thread.start();
    }

    String url() {
        return "http://" + listener.getInetAddress().getHostAddress() + ":" + listener.getLocalPort();
    }

    static File[] books(File library) {
        File[] files = library.listFiles(file -> file.isFile() && (file.getName().endsWith(".epub") || file.getName().endsWith(".mobi") || file.getName().endsWith(".azw3") || file.getName().endsWith(".fb2")));
        if (files == null) return new File[0];
        Arrays.sort(files, Comparator.comparing(File::getName, String.CASE_INSENSITIVE_ORDER));
        return files;
    }

    private void serve() {
        while (!listener.isClosed()) {
            try (Socket socket = listener.accept()) {
                synchronized (this) {
                    if (listener.isClosed()) return;
                    client = socket;
                }
                socket.setSoTimeout(2500);
                handle(socket);
            } catch (IOException ignored) {
                // A browser can cancel a request. Continue serving the next one.
            } finally {
                synchronized (this) { client = null; }
            }
        }
    }

    private static String requestLine(InputStream input) throws IOException {
        ByteArrayOutputStream line = new ByteArrayOutputStream();
        while (line.size() < 4096) {
            int c = input.read();
            if (c == -1 || c == '\n') return line.toString("US-ASCII").trim();
            line.write(c);
        }
        return "";
    }

    private void handle(Socket socket) throws IOException {
        InputStream input = new BufferedInputStream(socket.getInputStream());
        String[] request = requestLine(input).split(" ");
        OutputStream output = new BufferedOutputStream(socket.getOutputStream());
        if (request.length != 3 || !("GET".equals(request[0]) || "HEAD".equals(request[0]))) {
            page(output, "400 Bad Request", "Invalid request.", false);
            return;
        }
        // Drain headers with a fixed budget before sending a response.
        for (int i = 0; i < 32; i++) {
            if (requestLine(input).isEmpty()) break;
            if (i == 31) return;
        }
        boolean head = "HEAD".equals(request[0]);
        String target = request[1];
        if (target.equals("/")) {
            page(output, "200 OK", catalog(), head);
        } else if (target.startsWith(DOWNLOAD_PATH)) {
            String name = target.substring(DOWNLOAD_PATH.length());
            for (File file : books(library)) {
                if (!encode(file.getName()).equals(name)) continue;
                try (InputStream book = new FileInputStream(file)) {
                    headers(output, "200 OK", mime(file.getName()), file.length(),
                        "Content-Disposition: attachment; filename=\"" + file.getName().replaceAll("[^A-Za-z0-9._-]", "_")
                        + "\"; filename*=UTF-8''" + encode(file.getName()) + "\r\n");
                    if (!head) {
                        byte[] buffer = new byte[8192];
                        int size;
                        while ((size = book.read(buffer)) != -1) output.write(buffer, 0, size);
                    }
                    output.flush();
                }
                return;
            }
            page(output, "404 Not Found", "Book not found.", head);
        } else {
            page(output, "404 Not Found", "Open the link shown on the phone.", head);
        }
    }

    private String catalog() throws IOException {
        File[] books = books(library);
        StringBuilder html = new StringBuilder("<div class=\"header\"><p>Offline Book Converter</p><h1>Book downloads</h1></div>");
        if (books.length == 0) {
            html.append("<p class=\"note\">Convert a book on the phone to add it here.</p>");
        } else {
            html.append("<p class=\"count\">").append(books.length).append(books.length == 1 ? " book" : " books")
                .append("</p><p class=\"note\">Select a title to download. For Kindle 4, choose MOBI.</p><ul>");
            for (File file : books) {
                String name = file.getName();
                int dot = name.lastIndexOf('.');
                String format = name.substring(dot + 1).toUpperCase(Locale.ROOT);
                html.append("<li><a class=\"book\" href=\"").append(DOWNLOAD_PATH).append(encode(name)).append("\">")
                    .append("<strong>").append(Books.esc(name.substring(0, dot))).append("</strong>")
                    .append("<span class=\"meta\">").append(format).append(" &middot; ").append(sizeLabel(file.length()))
                    .append("</span></a></li>");
            }
            html.append("</ul>");
        }
        return html.append("<div class=\"footer\"><p>Project links &middot; internet required</p>")
            .append("<a href=\"").append(AppUpdates.REPO).append("\">GitHub</a> &middot; ")
            .append("<a href=\"").append(AppUpdates.REPO).append("#readme\">README</a> &middot; ")
            .append("<a href=\"https://github.com/TommiLin\">Author</a></div>").toString();
    }

    private static String sizeLabel(long bytes) {
        if (bytes < 1024) return bytes + " B";
        if (bytes < 1024 * 1024) return Math.round(bytes / 1024.0) + " KB";
        return String.format(Locale.ROOT, "%.1f MB", bytes / (1024.0 * 1024));
    }

    static String mime(String name) {
        if (name.endsWith(".mobi")) return "application/x-mobipocket-ebook";
        if (name.endsWith(".azw3")) return "application/vnd.amazon.ebook";
        if (name.endsWith(".fb2")) return "application/x-fictionbook+xml";
        return "application/epub+zip";
    }

    private static String encode(String name) throws UnsupportedEncodingException {
        return URLEncoder.encode(name, "UTF-8").replace("+", "%20").replace("*", "%2A");
    }

    private static void page(OutputStream output, String status, String contents, boolean head) throws IOException {
        byte[] bytes = ("<!DOCTYPE html><html><head><meta charset=\"utf-8\"><title>Converted books</title>"
            + "<meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">"
            + "<style>body{font:24px/1.5 Arial,sans-serif;color:#000;background:#fff;margin:0;padding:14px}"
            + ".wrap{max-width:590px;margin:0 auto}.header{border-bottom:2px solid #263750;padding:0 0 10px}"
            + ".header p,.footer p{margin:0;color:#394858}.header h1{font-size:32px;margin:0}"
            + ".count{font-weight:bold;margin:12px 0 2px}.note{margin:4px 0 10px}"
            + "ul{list-style:none;margin:0;padding:0}li{margin:0 0 14px}"
            + "a{color:#000;word-wrap:break-word}.book{display:block;font-size:26px;line-height:1.45;padding:16px 12px;background:#fff;"
            + "border:1px solid #9ca8b4;border-radius:8px}.meta{display:block;font-size:22px;color:#222}"
            + ".footer{margin:18px 0 0;padding:10px 0 0;border-top:1px solid #9ca8b4}"
            + "</style></head><body><div class=\"wrap\">" + contents + "</div></body></html>").getBytes(StandardCharsets.UTF_8);
        headers(output, status, "text/html; charset=utf-8", bytes.length, "");
        if (!head) output.write(bytes);
        output.flush();
    }

    private static void headers(OutputStream output, String status, String mime, long size, String extra) throws IOException {
        output.write(("HTTP/1.0 " + status + "\r\nContent-Type: " + mime + "\r\nContent-Length: " + size
            + "\r\nCache-Control: no-store\r\nConnection: close\r\n" + extra + "\r\n")
            .getBytes(StandardCharsets.US_ASCII));
    }

    @Override public synchronized void close() {
        try { listener.close(); } catch (IOException ignored) { }
        if (client != null) try { client.close(); } catch (IOException ignored) { }
    }
}
