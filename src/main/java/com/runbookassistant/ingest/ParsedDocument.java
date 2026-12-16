package com.runbookassistant.ingest;

import java.util.List;

/** A Markdown file split into sections ready for embedding. */
public record ParsedDocument(String sourcePath, String docId, String title, String docType, List<Section> sections) {

    public record Section(int ordinal, String heading, String content) {
        /** Text that is embedded and keyword-indexed: title and heading give each chunk its context. */
        public String indexedText(String title) {
            return title + " > " + heading + "\n" + content;
        }
    }
}
