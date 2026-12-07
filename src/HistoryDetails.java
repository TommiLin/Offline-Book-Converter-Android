package io.github.tommilin.bookconverter;

import org.json.JSONException;
import org.json.JSONObject;

/** Persistent information about a completed output file. */
final class HistoryDetails {
    final String title;
    final String author;
    final String language;
    final int chapters;
    final long size;

    HistoryDetails(String title, String author, String language, int chapters, long size) {
        this.title = title == null ? "" : title;
        this.author = author == null ? "" : author;
        this.language = language == null ? "" : language;
        this.chapters = Math.max(0, chapters);
        this.size = size;
    }

    String encode() throws JSONException {
        return new JSONObject().put("schema", 3).put("title", title).put("author", author)
            .put("language", language).put("chapters", chapters).put("size", size).toString();
    }

    static HistoryDetails decode(String json, long actualSize) throws JSONException {
        JSONObject data = new JSONObject(json);
        // Existing schemas refer to the same private, immutable output file.
        // Timestamps can change without changing the book or its metadata.
        if (data.optLong("size", -1) != actualSize) return null;
        return new HistoryDetails(data.optString("title", ""), data.optString("author", ""),
            data.optString("language", ""), data.optInt("chapters", 0), actualSize);
    }
}
