// SPDX-License-Identifier: Apache-2.0
package org.example.library;

import static ai.metaagentic.semantic.assertj.CheckAssertions.assertThat;

import ai.metaagentic.semantic.check.ConsistencyCheck;
import ai.metaagentic.semantic.check.TBox;
import org.junit.jupiter.api.Test;

/** The project's own model passes the reasoner, as the README shows. */
class ConsistencyTest {

    @Test
    void theModelIsConsistent() {
        assertThat(ConsistencyCheck.check(TBox.fromClasspath(getClass().getClassLoader()))).passed();
    }
}
