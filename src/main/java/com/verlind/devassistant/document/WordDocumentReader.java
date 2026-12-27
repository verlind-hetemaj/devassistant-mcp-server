package com.verlind.devassistant.document;

import org.apache.poi.hwpf.HWPFDocument;
import org.apache.poi.hwpf.extractor.WordExtractor;
import org.apache.poi.xwpf.usermodel.IBodyElement;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.apache.poi.xwpf.usermodel.XWPFTableRow;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/** DOCX is split at headings; legacy DOC is split by size. */
final class WordDocumentReader implements DocumentReader {
    @Override
    public List<Chunk> read(Path file) throws IOException {
        try (InputStream in = Files.newInputStream(file)) {
            if (file.toString().toLowerCase(Locale.ROOT).endsWith(".doc")) {
                try (HWPFDocument doc = new HWPFDocument(in);
                     WordExtractor extractor = new WordExtractor(doc)) {
                    return TextDocumentReader.split(extractor.getText());
                }
            }
            try (XWPFDocument doc = new XWPFDocument(in)) {
                List<Chunk> chunks = new ArrayList<>();
                StringBuilder body = new StringBuilder();
                String title = "Start";
                for (IBodyElement element : doc.getBodyElements()) {
                    if (element instanceof XWPFParagraph p) {
                        String style = p.getStyle();
                        boolean heading = style != null && style.startsWith("Heading");
                        if ((heading || body.length() > 3000) && !body.isEmpty()) {
                            chunks.add(new Chunk(title, body.toString().strip()));
                            body.setLength(0);
                        }
                        if (heading) title = p.getText();
                        body.append(p.getText()).append('\n');
                    } else if (element instanceof XWPFTable table) {
                        for (XWPFTableRow row : table.getRows()) {
                            body.append(row.getTableCells().stream().map(c -> c.getText())
                                    .collect(Collectors.joining(" | "))).append('\n');
                        }
                    }
                }
                if (!body.isEmpty()) chunks.add(new Chunk(title, body.toString().strip()));
                return chunks;
            }
        }
    }
}
