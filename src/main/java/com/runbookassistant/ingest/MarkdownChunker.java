package com.runbookassistant.ingest;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Structure-aware chunking for runbooks: one chunk per "## " section, because a runbook section
 * (Symptoms, Diagnosis, Mitigation...) is the unit an engineer needs. Sections longer than
 * maxChars are split on paragraph boundaries so no chunk cuts a sentence in half.
 */
public class MarkdownChunker {

    private static final Pattern DOC_ID = Pattern.compile("^(RB|INC|REF)-\\d{3,4}", Pattern.CASE_INSENSITIVE);

    private final int maxChars;

    public MarkdownChunker(int maxChars) {
        this.maxChars = maxChars;
    }

    public ParsedDocument parse(String sourcePath, String markdown) {
        String fileName = sourcePath.replace('\\', '/');
        fileName = fileName.substring(fileName.lastIndexOf('/') + 1).replaceFirst("\\.md$", "");
        Matcher m = DOC_ID.matcher(fileName);
        String docId = m.find() ? m.group().toUpperCase() : fileName;
        String docType = switch (docId.split("-")[0]) {
            case "RB" -> "runbook";
            case "INC" -> "incident";
            case "REF" -> "reference";
            default -> "document";
        };

        String title = fileName;
        List<ParsedDocument.Section> sections = new ArrayList<>();
        String heading = "Overview";
        StringBuilder body = new StringBuilder();

        for (String line : markdown.replace("\r\n", "\n").split("\n")) {
            if (line.startsWith("# ")) {
                title = line.substring(2).strip();
            } else if (line.startsWith("## ")) {
                addSection(sections, heading, body.toString());
                heading = line.substring(3).strip();
                body.setLength(0);
            } else {
                body.append(line).append('\n');
            }
        }
        addSection(sections, heading, body.toString());
        return new ParsedDocument(sourcePath, docId, title, docType, sections);
    }

    private void addSection(List<ParsedDocument.Section> sections, String heading, String text) {
        String content = text.strip();
        if (content.isEmpty()) return;
        for (String piece : splitByParagraphs(content)) {
            sections.add(new ParsedDocument.Section(sections.size() + 1, heading, piece));
        }
    }

    private List<String> splitByParagraphs(String content) {
        if (content.length() <= maxChars) return List.of(content);
        List<String> pieces = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (String para : content.split("\n\\s*\n")) {
            if (current.length() > 0 && current.length() + para.length() + 2 > maxChars) {
                pieces.add(current.toString().strip());
                current.setLength(0);
            }
            current.append(para).append("\n\n");
        }
        if (current.length() > 0) pieces.add(current.toString().strip());
        return pieces;
    }
}
