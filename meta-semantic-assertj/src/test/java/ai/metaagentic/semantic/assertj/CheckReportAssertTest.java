// SPDX-License-Identifier: Apache-2.0
package ai.metaagentic.semantic.assertj;

import static ai.metaagentic.semantic.assertj.CheckAssertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ai.metaagentic.semantic.check.CheckReport;
import ai.metaagentic.semantic.check.ConsistencyCheck;
import ai.metaagentic.semantic.check.TBox;
import ai.metaagentic.semantic.check.Violation.Kind;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Assertions on the report of the consistency check")
class CheckReportAssertTest {

    private static final String LIB = "https://example.org/library#";
    private static final String PREFIXES = """
            @prefix : <https://example.org/library#> .
            @prefix owl: <http://www.w3.org/2002/07/owl#> .
            @prefix rdfs: <http://www.w3.org/2000/01/rdf-schema#> .
            """;

    private final CheckReport sound = check(":Book a owl:Class .");
    private final CheckReport noRange = check(":Loan a owl:Class . :lends a owl:ObjectProperty ; rdfs:domain :Loan .");

    @Test
    void aSoundModelPasses() {
        assertThat(sound).passed();
    }

    @Test
    void aViolationFailsWithTheFinding() {
        assertThatThrownBy(() -> assertThat(noRange).passed()).isInstanceOf(AssertionError.class)
                .hasMessageContainingAll("to pass the check", "NO_RANGE", LIB + "lends");
    }

    @Test
    void anExpectedViolationPasses() {
        assertThat(noRange).hasViolation(Kind.NO_RANGE).hasViolation(Kind.NO_RANGE, LIB + "lends");
    }

    @Test
    void aViolationOfAnotherKindOrEntityFailsWithTheFinding() {
        assertThatThrownBy(() -> assertThat(noRange).hasViolation(Kind.INCONSISTENT)).isInstanceOf(AssertionError.class)
                .hasMessageContainingAll("a violation INCONSISTENT", "NO_RANGE");
        assertThatThrownBy(() -> assertThat(noRange).hasViolation(Kind.NO_RANGE, LIB + "other"))
                .isInstanceOf(AssertionError.class)
                .hasMessageContainingAll("NO_RANGE of <" + LIB + "other>", LIB + "lends");
    }

    @Test
    void aViolationExpectedOfASoundModelFails() {
        assertThatThrownBy(() -> assertThat(sound).hasViolation(Kind.NO_RANGE)).isInstanceOf(AssertionError.class)
                .hasMessageContaining("nothing");
    }

    private static CheckReport check(String statements) {
        return ConsistencyCheck.check(TBox.of("library", PREFIXES + statements));
    }
}
