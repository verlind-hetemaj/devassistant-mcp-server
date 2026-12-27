package com.verlind.devassistant.scanner;

import com.verlind.devassistant.model.ScanResult;
import com.verlind.devassistant.scanner.ProjectStructure;

import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/** Walks a project directory and counts its contents. It never opens or changes files. */
public final class ProjectScanner {
    static final Set<String> EXCLUDED = Set.of(".git", "node_modules", "vendor", "target",
            "build", "dist", "out", "bin", "obj", ".idea", ".gradle", ".venv", "venv", "__pycache__");

    private static final Map<String, String> LANGUAGES = Map.ofEntries(
            Map.entry("java", "Java"),
            Map.entry("py", "Python"),
            Map.entry("js", "JavaScript"),
            Map.entry("jsx", "JavaScript"),
            Map.entry("mjs", "JavaScript"),
            Map.entry("cjs", "JavaScript"),
            Map.entry("ts", "TypeScript"),
            Map.entry("tsx", "TypeScript"),
            Map.entry("php", "PHP"),
            Map.entry("cs", "C#"),
            Map.entry("cpp", "C++"),
            Map.entry("cc", "C++"),
            Map.entry("cxx", "C++"),
            Map.entry("hpp", "C++"),
            Map.entry("html", "HTML"),
            Map.entry("htm", "HTML"),
            Map.entry("css", "CSS"),
            Map.entry("c", "C"),
            Map.entry("h", "C/C++ header"),
            Map.entry("sql", "SQL"),
            Map.entry("kt", "Kotlin"),
            Map.entry("go", "Go"),
            Map.entry("rb", "Ruby"),
            Map.entry("swift", "Swift"),
            Map.entry("json", "JSON"),
            Map.entry("xml", "XML"),
            Map.entry("md", "Markdown"),
            Map.entry("jpg", "JPEG image"),
            Map.entry("jpeg", "JPEG image"),
            Map.entry("png", "PNG image"),
            Map.entry("gif", "GIF image"),
            Map.entry("webp", "WebP image"),
            Map.entry("svg", "SVG image"),
            Map.entry("ico", "Icon"));

    private final int maxFiles;

    public ProjectScanner(int maxFiles) {
        this.maxFiles = maxFiles;
    }

    public ScanResult scan(Path root) throws IOException {
        Counter counter = new Counter(root);
        Files.walkFileTree(root, counter); // does not follow symbolic links by default
        return new ScanResult(root.toString(), counter.files, counter.directories, counter.bytes,
                counter.languages, counter.skipped, counter.unreadable, counter.truncated);
    }

    /** walkFileTree calls these methods for every directory and file it meets. */
    private final class Counter extends SimpleFileVisitor<Path> {
        private final Path root;
        private final Map<String, Integer> languages = new TreeMap<>();
        private int files, directories, skipped, unreadable;
        private long bytes;
        private boolean truncated;

        private Counter(Path root) {
            this.root = root;
        }

        @Override
        public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
            if (dir.equals(root)) return FileVisitResult.CONTINUE;
            String name = dir.getFileName().toString().toLowerCase(Locale.ROOT);
            if (EXCLUDED.contains(name) || attrs.isOther()) {
                skipped++;
                return FileVisitResult.SKIP_SUBTREE;
            }
            directories++;
            return FileVisitResult.CONTINUE;
        }

        @Override
        public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
            if (!attrs.isRegularFile()) return FileVisitResult.CONTINUE; // links and special files
            if (files >= maxFiles) {
                truncated = true;
                return FileVisitResult.TERMINATE;
            }
            files++;
            bytes += attrs.size();
            String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
            String language = LANGUAGES.get(name.substring(name.lastIndexOf('.') + 1));
            if (language != null && name.contains(".")) languages.merge(language, 1, Integer::sum);
            return FileVisitResult.CONTINUE;
        }

        @Override
        public FileVisitResult visitFileFailed(Path file, IOException e) {
            unreadable++;
            return FileVisitResult.CONTINUE;
        }
    }
}
