package com.runbookassistant;

import com.runbookassistant.answer.CitationParser;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class CitationParserTest {

    @Test
    void separatesValidAndInvalidCitations() {
        var result = CitationParser.parse("Scale out [S1]. Check the pool [S2][S3]. Unknown [S9].", 3);
        assertThat(result.valid()).containsExactly(1, 2, 3);
        assertThat(result.invalid()).containsExactly(9);
        assertThat(result.hasValid()).isTrue();
    }

    @Test
    void noCitationsMeansNotValid() {
        assertThat(CitationParser.parse("Just scale out.", 4).hasValid()).isFalse();
        assertThat(CitationParser.parse("Source [S0].", 4).invalid()).containsExactly(0);
    }
}
