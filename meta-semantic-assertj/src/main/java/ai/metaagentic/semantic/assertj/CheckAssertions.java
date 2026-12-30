// SPDX-License-Identifier: Apache-2.0
package ai.metaagentic.semantic.assertj;

import ai.metaagentic.semantic.check.CheckReport;

/**
 * The entry point of the assertions on the report of the consistency check. It needs
 * {@code meta-semantic-check}, which a project adds itself.
 */
public final class CheckAssertions {

    private CheckAssertions() { }

    /**
     * Starts an assertion on a check report.
     *
     * @param actual the report
     * @return the assertion
     */
    public static CheckReportAssert assertThat(CheckReport actual) {
        return new CheckReportAssert(actual);
    }
}
