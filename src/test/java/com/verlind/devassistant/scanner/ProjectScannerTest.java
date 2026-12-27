package com.verlind.devassistant.scanner;

import com.verlind.devassistant.filesystem.PathGuard;
import com.verlind.devassistant.model.ScanResult;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ProjectScannerTest {
    @TempDir
    Path temp;

    private Path file(String relative) throws IOException {
        Path path = temp.resolve(relative);
        Files.createDirectories(path.getParent());
        return Files.writeString(path, "x");
    }

    @Test
    void countsFilesAndSkipsExcludedDirectories() throws IOException {
        file("src/Main.java");
        file("web/app.ts");
        file("README.md");
        file("node_modules/lib/index.js");

        ScanResult result = new ProjectScanner(100).scan(temp);

        assertEquals(3, result.files());
        assertEquals(2, result.directories());
        assertEquals(1, result.skippedDirectories());
        assertEquals(1, result.filesByLanguage().get("Java"));
        assertNull(result.filesByLanguage().get("JavaScript"));
    }

    @Test
    void stopsAtTheFileLimit() throws IOException {
        file("a.py");
        file("b.py");

        ScanResult result = new ProjectScanner(1).scan(temp);

        assertEquals(1, result.files());
        assertTrue(result.truncated());
    }

    @Test
    void allowsOnlyDirectoriesInsideTheRoot() throws IOException {
        Path root = Files.createDirectory(temp.resolve("allowed"));
        Files.createDirectory(temp.resolve("secret"));
        PathGuard guard = new PathGuard(List.of(root));

        assertEquals(root.toRealPath(), guard.resolveDirectory(root.toString()));
        assertThrows(IllegalArgumentException.class,
                () -> guard.resolveDirectory(root.resolve("../secret").toString()));
        assertThrows(IllegalArgumentException.class,
                () -> new PathGuard(List.of()).resolveDirectory(root.toString()));
    }
}
