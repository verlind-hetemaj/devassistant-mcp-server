package com.verlind.devassistant.document;

import com.verlind.devassistant.filesystem.PathGuard;
import java.lang.RuntimeException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Path checks, limits, caching, outline, search and section reading. */
public final class DocumentService {
    private static final int MAX_CHARS = setting("DEVASSISTANT_MAX_CHARS", 4000);
    private static final int MAX_MB = setting("DEVASSISTANT_MAX_FILE_MB", 25);

    private record Key(Path file, long size, long modified) { }

    /** Keeps the last 5 documents in memory; a changed file gets a new key. */
    private static final Map<Key, List<Chunk>> CACHE = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Key, List<Chunk>> eldest) {
            return size() > 5;
        }
    };

    private DocumentService() { }

    /** Sections, a page of 30 starting at section number 'start'. */
    public static String outline(String path, int start) throws IOException {
        Path file = resolve(path);
        List<Chunk> chunks = load(file);
        long words = chunks.stream().filter(c -> !c.text().isBlank())
                .mapToLong(c -> c.text().strip().split("\\s+").length).sum();
        StringBuilder out = new StringBuilder(file.getFileName() + " | " + Files.size(file) / 1024
                + " KB | " + chunks.size() + " sections | " + words + " words\n");
        int from = Math.max(start, 1);
        for (int i = from; i <= chunks.size() && i < from + 30; i++) {
            Chunk c = chunks.get(i - 1);
            out.append(i).append(". ").append(c.label()).append(" - ")
               .append(shorten(c.text().lines().findFirst().orElse("(no text)"), 60)).append('\n');
        }
        if (from + 30 <= chunks.size()) out.append("More: start=").append(from + 30);
        return cut(out.toString(), 0);
    }

    /** Keyword search (not semantic), 10 matches per page. */
    public static String search(String path, String query, int skip) throws IOException {
        List<Chunk> chunks = load(resolve(path));
        String needle = query.toLowerCase(Locale.ROOT);
        StringBuilder out = new StringBuilder();
        int seen = 0, shown = 0;
        for (int i = 0; i < chunks.size(); i++) {
            for (String line : chunks.get(i).text().split("\\R")) {
                int at = line.toLowerCase(Locale.ROOT).indexOf(needle);
                if (at < 0 || seen++ < skip) continue;
                if (shown == 10) return out + "More: skip=" + (skip + 10);
                int from = Math.max(0, Math.min(at, line.length()) - 80);
                out.append("section ").append(i + 1).append(" (").append(chunks.get(i).label()).append("): ")
                   .append(shorten(line.substring(from), 200)).append('\n');
                shown++;
            }
        }
        return out.isEmpty() ? "No matches." : out.toString();
    }

    public static String section(String path, int number, int offset) throws IOException {
        List<Chunk> chunks = load(resolve(path));
        if (number < 1 || number > chunks.size()) {
            throw new IllegalArgumentException("Section must be between 1 and " + chunks.size());
        }
        Chunk c = chunks.get(number - 1);
        return c.label() + "\n" + cut(c.text(), offset);
    }

    public static String excelRange(String path, String sheet, String range) throws IOException {
        Path file = resolve(path);
        if (!file.toString().toLowerCase(Locale.ROOT).matches(".*\\.xlsx?")) {
            throw new IllegalArgumentException("Not an Excel file.");
        }
        try {
            return cut(new ExcelDocumentReader().range(file, sheet, range), 0);
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new IOException("Unreadable workbook", e);
        }
    }

    private static synchronized List<Chunk> load(Path file) throws IOException {
        Key key = new Key(file, Files.size(file), Files.getLastModifiedTime(file).toMillis());
        List<Chunk> cached = CACHE.get(key);
        if (cached != null) return cached;
        try {
            List<Chunk> chunks = new java.util.ArrayList<>(readerFor(file).read(file));
            if (file.getFileName().toString().toLowerCase(Locale.ROOT).matches(".*\\.(docx|xlsx|pptx)")) {
                chunks.addAll(EmbeddedImages.read(file));
            }
            CACHE.put(key, chunks);
            return chunks;
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (RuntimeException e) { // POI reports broken files with runtime exceptions
            throw new IOException("Corrupted or protected document", e);
        }
    }

    private static DocumentReader readerFor(Path file) {
        String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
        return switch (name.substring(name.lastIndexOf('.') + 1)) {
            case "pdf" -> new PdfDocumentReader();
            case "docx", "doc" -> new WordDocumentReader();
            case "xlsx", "xls" -> new ExcelDocumentReader();
            case "pptx", "ppt" -> new PowerPointDocumentReader();
            case "txt", "csv", "md", "rtf" -> new TextDocumentReader();
            default -> throw new IllegalArgumentException("Unsupported format: " + name);
        };
    }

    private static Path resolve(String path) throws IOException {
        Path file = Path.of(path).toAbsolutePath().normalize();
        if (file.getParent() == null) throw new IllegalArgumentException("Give a full file path.");
        PathGuard guard = PathGuard.fromConfig(System.getenv("DEVASSISTANT_ALLOWED_ROOTS"));
        Path safe = guard.resolveDirectory(file.getParent().toString()).resolve(file.getFileName());
        if (!Files.isRegularFile(safe) || Files.isSymbolicLink(safe)) {
            throw new IllegalArgumentException("File not found.");
        }
        if (Files.size(safe) > MAX_MB * 1024L * 1024L) {
            throw new IllegalArgumentException("File is larger than " + MAX_MB + " MB.");
        }
        return safe;
    }

    private static String cut(String text, int offset) {
        int from = Math.max(0, Math.min(offset, text.length()));
        int to = Math.min(from + MAX_CHARS, text.length());
        return text.substring(from, to) + (to < text.length() ? "\nMore: offset=" + to : "");
    }

    private static String shorten(String s, int max) {
        return s.length() > max ? s.substring(0, max) + "..." : s;
    }

    private static int setting(String name, int fallback) {
        try {
            return Math.max(1, Integer.parseInt(System.getenv(name)));
        } catch (NumberFormatException e) {
            return fallback;
        }
    }
}
