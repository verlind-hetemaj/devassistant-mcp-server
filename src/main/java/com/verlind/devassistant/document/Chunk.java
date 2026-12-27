package com.verlind.devassistant.document;

/** One addressable part of a document: a page, slide, sheet or section. */
record Chunk(String label, String text) { }
