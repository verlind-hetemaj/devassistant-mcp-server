package com.verlind.devassistant.document;

import org.apache.poi.sl.usermodel.Shape;
import org.apache.poi.sl.usermodel.Slide;
import org.apache.poi.sl.usermodel.SlideShow;
import org.apache.poi.sl.usermodel.SlideShowFactory;
import org.apache.poi.sl.usermodel.TextShape;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

final class PowerPointDocumentReader implements DocumentReader {
    @Override
    public List<Chunk> read(Path file) throws IOException {
        try (SlideShow<?, ?> show = SlideShowFactory.create(file.toFile(), null, true)) {
            List<Chunk> chunks = new ArrayList<>();
            for (Slide<?, ?> slide : show.getSlides()) {
                StringBuilder out = new StringBuilder();
                for (Shape<?, ?> shape : slide.getShapes()) {
                    if (shape instanceof TextShape<?, ?> t) out.append(t.getText()).append('\n');
                }
                String title = slide.getTitle() == null ? "" : ": " + slide.getTitle();
                chunks.add(new Chunk("Slide " + slide.getSlideNumber() + title, out.toString().strip()));
            }
            return chunks;
        }
    }
}
