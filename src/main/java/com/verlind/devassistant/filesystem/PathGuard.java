package com.verlind.devassistant.filesystem;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/** Allows access only to directories inside the roots configured by the user. */
public final class PathGuard {
    private final List<Path> roots;

    public PathGuard(List<Path> roots) {
        this.roots = List.copyOf(roots);
    }

    /** Reads roots separated by ';' on Windows and ':' on macOS/Linux. */
    public static PathGuard fromConfig(String config) {
        List<Path> roots = new ArrayList<>();
        if (config != null) {
            for (String part : config.split(Pattern.quote(File.pathSeparator))) {
                if (!part.isBlank()) roots.add(Path.of(part.trim()));
            }
        }
        return new PathGuard(roots);
    }

    public Path resolveDirectory(String requested) throws IOException {
        if (roots.isEmpty()) {
            throw new IllegalArgumentException(
                    "No allowed directories. Set DEVASSISTANT_ALLOWED_ROOTS in the Claude Desktop config.");
        }
        // toRealPath removes ".." and follows symbolic links, so we check the true location.
        Path real = Path.of(requested).toRealPath();
        for (Path root : roots) {
            if (!Files.isDirectory(root)) continue;
            Path realRoot = root.toRealPath();
            if (real.startsWith(realRoot)) {
                rejectJunctions(realRoot, real);
                if (!Files.isDirectory(real)) {
                    throw new IllegalArgumentException("The path is not a directory.");
                }
                return real;
            }
        }
        throw new IllegalArgumentException("The path is outside the allowed directories.");
    }

    /** Windows junctions are not reported as symbolic links, so they are checked separately. */
    private static void rejectJunctions(Path root, Path target) throws IOException {
        for (Path p = target; p != null && !p.equals(root); p = p.getParent()) {
            if (Files.readAttributes(p, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS).isOther()) {
                throw new IllegalArgumentException("Links inside the path are not allowed.");
            }
        }
    }
}
