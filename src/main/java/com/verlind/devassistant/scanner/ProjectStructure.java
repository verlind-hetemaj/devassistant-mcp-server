package com.verlind.devassistant.scanner;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** Builds a folder tree. It lists names only and never opens files. */
public final class ProjectStructure {
    private final int maxDepth;
    private final int maxEntries;

    public ProjectStructure(int maxDepth, int maxEntries) {
        this.maxDepth = maxDepth;
        this.maxEntries = maxEntries;
    }

    public String build(Path root) throws IOException {
        if (!Files.isDirectory(root)) throw new IOException("Not a folder: " + root);
        StringBuilder out = new StringBuilder(root.toString()).append('\n');
        int[] count = {0};
        walk(root, 1, out, count);
        if (count[0] >= maxEntries) out.append("(entry limit reached, list may be cut short)\n");
        return out.toString();
    }

    private void walk(Path dir, int depth, StringBuilder out, int[] count) {
        List<Path> children;
        try (Stream<Path> stream = Files.list(dir)) {
            children = stream
                    .sorted(Comparator
                            .comparing((Path p) -> !Files.isDirectory(p, LinkOption.NOFOLLOW_LINKS))
                            .thenComparing(p -> p.getFileName().toString().toLowerCase(Locale.ROOT)))
                    .collect(Collectors.toList());
        } catch (IOException | UncheckedIOException e) {
            out.append("  ".repeat(depth)).append("(unreadable)\n");
            return;
        }

        for (Path child : children) {
            if (count[0] >= maxEntries) return;
            BasicFileAttributes attrs;
            try {
                attrs = Files.readAttributes(child, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
            } catch (IOException e) {
                continue;
            }
            if (attrs.isSymbolicLink() || attrs.isOther()) continue; // could lead outside the folder

            String name = child.getFileName().toString();
            out.append("  ".repeat(depth)).append(name);
            count[0]++;

            if (!attrs.isDirectory()) {
                out.append('\n');
            } else if (ProjectScanner.EXCLUDED.contains(name.toLowerCase(Locale.ROOT))) {
                out.append("/ (skipped)\n");
            } else {
                out.append("/\n");
                if (depth < maxDepth) walk(child, depth + 1, out, count);
            }
        }
    }
}