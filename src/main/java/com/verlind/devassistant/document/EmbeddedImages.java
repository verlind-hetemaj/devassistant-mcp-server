package com.verlind.devassistant.document;

import com.verlind.devassistant.scanner.ImageService;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** OCRs the pictures stored inside DOCX, XLSX and PPTX files (they are ZIP archives). */
final class EmbeddedImages {
    private static final int MAX_IMAGES = 10;
    private static final long MAX_BYTES = 25L * 1024 * 1024;

    private EmbeddedImages() { }

    static List<Chunk> read(Path file) throws IOException {
        List<Chunk> chunks = new ArrayList<>();
        try (ZipFile zip = new ZipFile(file.toFile())) {
            List<? extends ZipEntry> pictures = zip.stream()
                    .filter(e -> e.getName().matches("(?i)(word|xl|ppt)/media/.+\\.(png|jpe?g|gif|bmp|tiff?)"))
                    .toList();
            for (ZipEntry entry : pictures) {
                String name = entry.getName().substring(entry.getName().lastIndexOf('/') + 1);
                if (chunks.size() == MAX_IMAGES) {
                    chunks.add(new Chunk("More images", (pictures.size() - MAX_IMAGES) + " images not scanned"));
                    break;
                }
                chunks.add(new Chunk("Image " + name, ocr(zip, entry, name)));
            }
        }
        return chunks;
    }

    private static String ocr(ZipFile zip, ZipEntry entry, String name) throws IOException {
        if (entry.getSize() > MAX_BYTES) return "(skipped: larger than 25 MB)";
        Path copy = Files.createTempFile("embedded", name.substring(name.lastIndexOf('.')));
        try (InputStream in = zip.getInputStream(entry)) {
            Files.copy(in, copy, StandardCopyOption.REPLACE_EXISTING);
            String text = ImageService.ocr(copy).strip();
            return text.isEmpty() ? "(no text detected)" : text;
        } catch (IllegalArgumentException | IOException e) {
            return "(OCR failed: " + e.getMessage() + ")";
        } finally {
            Files.deleteIfExists(copy);
        }
    }
}
