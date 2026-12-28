package com.verlind.devassistant.document;

import com.verlind.devassistant.scanner.ImageService;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDResources;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;

import javax.imageio.ImageIO;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Reads the PDF text, and OCRs pages that hold a large picture or almost no text. */
final class PdfDocumentReader implements DocumentReader {
    private static final int MAX_OCR_PAGES = 10; // OCR is slow, so long scans are cut off
    private static final int DPI = 200;

    @Override
    public List<Chunk> read(Path file) throws IOException {
        try (PDDocument doc = Loader.loadPDF(file.toFile())) {
            PDFTextStripper stripper = new PDFTextStripper();
            PDFRenderer renderer = new PDFRenderer(doc);
            List<Chunk> chunks = new ArrayList<>();
            int ocrPages = 0;
            for (int p = 1; p <= doc.getNumberOfPages(); p++) {
                stripper.setStartPage(p);
                stripper.setEndPage(p);
                String text = stripper.getText(doc).strip();
                if (text.length() < 50 || hasLargeImage(doc.getPage(p - 1).getResources())) {
                    String extra = ocrPages++ < MAX_OCR_PAGES
                            ? ocr(renderer, p - 1)
                            : "(not scanned: OCR page limit reached)";
                    text = (text + "\n[OCR of the whole page]\n" + extra).strip();
                }
                chunks.add(new Chunk("Page " + p, text));
            }
            return chunks;
        }
    }

    private static boolean hasLargeImage(PDResources resources) throws IOException {
        if (resources == null) return false;
        for (COSName name : resources.getXObjectNames()) {
            if (resources.isImageXObject(name)) {
                PDImageXObject image = (PDImageXObject) resources.getXObject(name);
                if ((long) image.getWidth() * image.getHeight() > 100_000) return true;
            }
        }
        return false;
    }

    private static String ocr(PDFRenderer renderer, int page) throws IOException {
        Path picture = Files.createTempFile("page", ".png");
        try {
            ImageIO.write(renderer.renderImageWithDPI(page, DPI, ImageType.GRAY), "png", picture.toFile());
            String text = ImageService.ocr(picture).strip();
            return text.isEmpty() ? "(no text detected)" : text;
        } catch (IllegalArgumentException | IOException e) {
            return "(OCR failed: " + e.getMessage() + ")";
        } finally {
            Files.deleteIfExists(picture);
        }
    }
}
