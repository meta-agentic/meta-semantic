// SPDX-License-Identifier: Apache-2.0
package ai.metaagentic.semantic.core.sample;

import ai.metaagentic.semantic.annotation.OntologyMapping;
import ai.metaagentic.semantic.annotation.OntologyPropertyMapping;
import ai.metaagentic.semantic.annotation.SemanticId;

/** Sample mapped part: a step has no life outside the {@link Procedure} that owns it. */
@OntologyMapping("Step")
public record Step(
        @SemanticId @OntologyPropertyMapping("hasStepName") String name,
        @OntologyPropertyMapping("hasDurationSeconds") int seconds,
        @OntologyPropertyMapping("hasSerial") SerialNumber serial) {

    /** A step with no serial number. */
    public Step(String name, int seconds) {
        this(name, seconds, null);
    }
}
