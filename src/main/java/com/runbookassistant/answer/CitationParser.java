package com.runbookassistant.answer;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Extracts [S#] citations from model output and checks them against the sources actually provided.
 * "Valid" only means the cited source exists in this answer's context; whether it SUPPORTS the
 * sentence is a separate question, assessed by manual review in the evaluation.
 */
public final class CitationParser {

    private static final Pattern CITATION = Pattern.compile("\\[S(\\d+)]");

    private CitationParser() {}

    public static Result parse(String answer, int sourceCount) {
        Set<Integer> valid = new LinkedHashSet<>();
        Set<Integer> invalid = new LinkedHashSet<>();
        Matcher m = CITATION.matcher(answer);
        while (m.find()) {
            int n = Integer.parseInt(m.group(1));
            if (n >= 1 && n <= sourceCount) valid.add(n); else invalid.add(n);
        }
        return new Result(valid, invalid);
    }

    public record Result(Set<Integer> valid, Set<Integer> invalid) {
        public boolean hasValid() {
            return !valid.isEmpty();
        }
    }
}
