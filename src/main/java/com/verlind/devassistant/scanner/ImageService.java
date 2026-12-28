package com.verlind.devassistant.scanner;

import com.verlind.devassistant.filesystem.PathGuard;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.*;
import java.util.concurrent.TimeUnit;

/** Reads the text inside images with a local Tesseract install. No image bytes are returned. */
public final class ImageService {
    private static final Set<String> TYPES = Set.of("png", "jpg", "jpeg", "gif", "bmp", "tif", "tiff", "webp");
    private static final long MAX_BYTES = 25L * 1024 * 1024;
    private static final int PAGE = 10;
    private static final int MAX_CHARS_ONE = 4000;
    private static final int MAX_CHARS_MANY = 400;

    private ImageService() { }

    public static String read(String path, PathGuard guard) throws IOException {
        Path file = Path.of(path).toAbsolutePath().normalize();
        if (file.getParent() == null || !isImage(file)) {
            throw new IllegalArgumentException("Give the full path of a png, jpg, gif, bmp, tiff or webp file.");
        }
        Path safe = guard.resolveDirectory(file.getParent().toString()).resolve(file.getFileName());
        if (!Files.isRegularFile(safe, LinkOption.NOFOLLOW_LINKS)) {
            throw new IllegalArgumentException("File not found.");
        }
        String report = describe(safe, safe.getFileName().toString(), MAX_CHARS_ONE);
        return report + "Looks like: " + VisionService.describe(safe) + "\n";
    }

    /** OCR for the images of a project, PAGE at a time, starting after 'skip' images. */
    public static String scan(Path root, int skip) throws IOException {
        List<Path> images = find(root);
        int from = Math.max(0, Math.min(skip, images.size()));
        int to = Math.min(from + PAGE, images.size());
        StringBuilder out = new StringBuilder("Images found: " + images.size() + "\n");
        for (Path image : images.subList(from, to)) {
            String name = root.relativize(image).toString();
            try {
                out.append(describe(image, name, MAX_CHARS_MANY));
            } catch (IOException | IllegalArgumentException e) {
                out.append("## ").append(name).append("\n(").append(e.getMessage()).append(")\n");
            }
        }
        if (to < images.size()) out.append("More: image_skip=").append(to);
        return out.toString();
    }

    private static List<Path> find(Path root) throws IOException {
        List<Path> images = new ArrayList<>();
        Files.walkFileTree(root, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs) {
                if (!dir.equals(root) && (attrs.isOther() || ProjectScanner.EXCLUDED.contains(
                        dir.getFileName().toString().toLowerCase(Locale.ROOT)))) {
                    return FileVisitResult.SKIP_SUBTREE;
                }
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) {
                if (attrs.isRegularFile() && isImage(file)) images.add(file);
                return images.size() < 500 ? FileVisitResult.CONTINUE : FileVisitResult.TERMINATE;
            }

            @Override
            public FileVisitResult visitFileFailed(Path file, IOException e) {
                return FileVisitResult.CONTINUE;
            }
        });
        Collections.sort(images);
        return images;
    }

    private static boolean isImage(Path file) {
        String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
        return TYPES.contains(name.substring(name.lastIndexOf('.') + 1));
    }

    private static String describe(Path file, String name, int maxChars) throws IOException {
        long size = Files.size(file);
        if (size > MAX_BYTES) throw new IllegalArgumentException("Image is larger than 25 MB.");
        String text = ocr(file).replaceAll("[ \\t]+", " ").replaceAll("\\s*\\n\\s*", "\n").strip();
        if (text.length() > maxChars) text = text.substring(0, maxChars) + "... (cut, use read_image)";
        return "## " + name + " | " + dimensions(file) + " | " + size / 1024 + " KB\n"
                + (text.isEmpty() ? "(no text detected)" : text) + "\n";
    }

    private static String dimensions(Path file) {
        try (ImageInputStream in = ImageIO.createImageInputStream(file.toFile())) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(in);
            if (!readers.hasNext()) return "size unknown";
            ImageReader reader = readers.next();
            try {
                reader.setInput(in);
                return reader.getWidth(0) + "x" + reader.getHeight(0);
            } finally {
                reader.dispose();
            }
        } catch (IOException | RuntimeException e) {
            return "size unknown";
        }
    }

    private static String ocr(Path file) throws IOException {
        String command = System.getenv().getOrDefault("DEVASSISTANT_TESSERACT", "tesseract");
        String language = System.getenv().getOrDefault("DEVASSISTANT_OCR_LANG", "eng");
        // Output goes to a temp file: the server's own stdout is reserved for MCP messages.
        Path result = Files.createTempFile("ocr", ".txt");
        try {
            ProcessBuilder builder = new ProcessBuilder(command, file.toString(), "stdout", "-l", language)
                    .redirectOutput(result.toFile())
                    .redirectError(ProcessBuilder.Redirect.DISCARD);
            builder.environment().put("OMP_THREAD_LIMIT", "1");
            Process process;
            try {
                process = builder.start();
            } catch (IOException e) {
                throw new IllegalArgumentException("Tesseract not found. Install it or set DEVASSISTANT_TESSERACT.");
            }
            try {
                if (!process.waitFor(30, TimeUnit.SECONDS)) {
                    process.destroyForcibly();
                    throw new IOException("OCR timed out");
                }
            } catch (InterruptedException e) {
                process.destroyForcibly();
                Thread.currentThread().interrupt();
                throw new IOException("OCR interrupted");
            }
            if (process.exitValue() != 0) throw new IOException("OCR failed, check the image and language");
            return new String(Files.readAllBytes(result), StandardCharsets.UTF_8);
        } finally {
            Files.deleteIfExists(result);
        }
    }
}
