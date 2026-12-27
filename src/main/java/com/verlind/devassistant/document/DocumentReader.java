package com.verlind.devassistant.document;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

interface DocumentReader {
    List<Chunk> read(Path file) throws IOException;
}
