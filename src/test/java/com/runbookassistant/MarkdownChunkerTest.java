package com.runbookassistant;

import com.runbookassistant.ingest.MarkdownChunker;
import com.runbookassistant.ingest.ParsedDocument;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class MarkdownChunkerTest {

    @Test
    void splitsBySectionAndReadsMetadataFromFileName() {
        String md = """
                # RB-777 Example runbook

                Owner: Test team.

                ## Symptoms
                Queue is growing.

                ## Mitigation
                Scale out.
                """;
        ParsedDocument doc = new MarkdownChunker(1200).parse("sub/RB-777-example.md", md);

        assertThat(doc.docId()).isEqualTo("RB-777");
        assertThat(doc.docType()).isEqualTo("runbook");
        assertThat(doc.title()).isEqualTo("RB-777 Example runbook");
        assertThat(doc.sections()).extracting(ParsedDocument.Section::heading)
                .containsExactly("Overview", "Symptoms", "Mitigation");
        assertThat(doc.sections().get(1).indexedText(doc.title()))
                .isEqualTo("RB-777 Example runbook > Symptoms\nQueue is growing.");
    }

    @Test
    void splitsLongSectionsOnParagraphBoundaries() {
        String para = "x".repeat(400);
        String md = "# INC-1 Long\n\n## Timeline\n" + para + "\n\n" + para + "\n\n" + para + "\n";
        ParsedDocument doc = new MarkdownChunker(900).parse("INC-1-long.md", md);

        assertThat(doc.docType()).isEqualTo("incident");
        assertThat(doc.sections()).hasSize(2);
        assertThat(doc.sections()).allSatisfy(s -> {
            assertThat(s.heading()).isEqualTo("Timeline");
            assertThat(s.content().length()).isLessThanOrEqualTo(900);
        });
    }

    @Test
    void handlesWindowsLineEndings() {
        ParsedDocument doc = new MarkdownChunker(1200).parse("REF-9-x.md", "# REF-9 T\r\n\r\n## A\r\nbody\r\n");
        assertThat(doc.sections()).singleElement().satisfies(s -> assertThat(s.content()).isEqualTo("body"));
    }
}
