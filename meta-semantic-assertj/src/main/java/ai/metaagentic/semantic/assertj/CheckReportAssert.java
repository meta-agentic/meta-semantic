// SPDX-License-Identifier: Apache-2.0
package ai.metaagentic.semantic.assertj;

import ai.metaagentic.semantic.check.CheckReport;
import ai.metaagentic.semantic.check.Violation;
import java.util.Objects;
import org.assertj.core.api.AbstractAssert;

/** Assertions on the report of the consistency check. */
public final class CheckReportAssert extends AbstractAssert<CheckReportAssert, CheckReport> {

    CheckReportAssert(CheckReport actual) {
        super(actual, CheckReportAssert.class);
    }

    /**
     * Verifies that nothing fails the check.
     *
     * @return this assertion
     */
    public CheckReportAssert passed() {
        isNotNull();
        if (!actual.passed()) {
            failWithMessage("%nExpected the models to pass the check, but it found:%s", violations());
        }
        return this;
    }

    /**
     * Verifies that the check found at least one violation of a kind.
     *
     * @param kind what is wrong
     * @return this assertion
     */
    public CheckReportAssert hasViolation(Violation.Kind kind) {
        isNotNull();
        if (actual.violations().stream().noneMatch(v -> v.kind() == kind)) {
            failWithMessage("%nExpected a violation %s, but the check found:%s", kind, violations());
        }
        return this;
    }

    /**
     * Verifies that the check found a violation of a kind about one class or property.
     *
     * @param kind   what is wrong
     * @param entity the IRI of the class or property
     * @return this assertion
     */
    public CheckReportAssert hasViolation(Violation.Kind kind, String entity) {
        isNotNull();
        if (actual.violations().stream()
                .noneMatch(v -> v.kind() == kind && Objects.equals(v.entity(), entity))) {
            failWithMessage("%nExpected a violation %s of <%s>, but the check found:%s", kind, entity, violations());
        }
        return this;
    }

    private String violations() {
        return Texts.lines(actual.violations().stream().map(v -> v.kind() + ": " + v.message()));
    }
}
