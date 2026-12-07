package io.github.tommilin.bookconverter;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import org.json.JSONObject;

public final class HistoryDetailsTest {
    public static void main(String[] args) throws Exception {
        File record = File.createTempFile("output-history-", ".json");
        try {
            HistoryDetails original = new HistoryDetails("Converted title", "Converted author", null, 55, 1234);
            Files.write(record.toPath(), original.encode().getBytes(StandardCharsets.UTF_8));
            HistoryDetails restored = HistoryDetails.decode(
                new String(Files.readAllBytes(record.toPath()), StandardCharsets.UTF_8), 1234);
            if (restored == null || !restored.title.equals("Converted title")
                    || !restored.author.equals("Converted author") || restored.chapters != 55
                    || !restored.language.equals(""))
                throw new AssertionError("Output metadata did not survive reload.");
            JSONObject legacy = new JSONObject(original.encode()).put("schema", 2).put("modified", 0);
            if (HistoryDetails.decode(legacy.toString(), 1234) == null)
                throw new AssertionError("Timestamp rejected valid output metadata.");
            legacy.put("modified", Long.MAX_VALUE);
            if (HistoryDetails.decode(legacy.toString(), 1234) == null)
                throw new AssertionError("A changed timestamp must not trigger a reread.");
            if (HistoryDetails.decode(legacy.toString(), 4321) != null)
                throw new AssertionError("Changed file size must invalidate metadata.");
            System.out.println("Output details survive reload; old schemas and timestamps work; changed size is detected.");
        } finally {
            record.delete();
        }
    }
}
