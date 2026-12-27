package com.verlind.devassistant.document;

import javax.swing.text.BadLocationException;
import javax.swing.text.DefaultStyledDocument;
import javax.swing.text.rtf.RTFEditorKit;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** TXT, CSV, MD and RTF. */
final class TextDocumentReader implements DocumentReader {
    @Override
    public List<Chunk> read(Path file) throws IOException {
        if (!file.toString().toLowerCase(Locale.ROOT).endsWith(".rtf")) {
            return split(new String(Files.readAllBytes(file), StandardCharsets.UTF_8));
        }
        try (InputStream in = Files.newInputStream(file)) {
            DefaultStyledDocument doc = new DefaultStyledDocument();
            new RTFEditorKit().read(in, doc, 0);
            return split(doc.getText(0, doc.getLength()));
        } catch (BadLocationException e) {
            throw new IOException("Invalid RTF file", e);
        }
    }

    static List<Chunk> split(String text) {
        List<String> lines = text.lines().toList();
        List<Chunk> chunks = new ArrayList<>();
        for (int i = 0; i < lines.size(); i += 100) {
            int end = Math.min(i + 100, lines.size());
            chunks.add(new Chunk("Lines " + (i + 1) + "-" + end, String.join("\n", lines.subList(i, end))));
        }
        return chunks;
    }
}
