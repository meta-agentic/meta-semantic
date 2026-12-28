// SPDX-License-Identifier: Apache-2.0
package ai.metaagentic.semantic.core.sample;

import ai.metaagentic.semantic.annotation.OntologyMapping;
import ai.metaagentic.semantic.annotation.OntologyPropertyMapping;
import ai.metaagentic.semantic.annotation.SemanticId;
import java.util.List;

/**
 * Sample mapped record with a composite instance id: {@code code@revision}, from its two {@code @SemanticId} components in
 * declaration order. Its steps are embedded parts, written with it and named under it.
 */
@OntologyMapping("Procedure")
public record Procedure(
        @SemanticId @OntologyPropertyMapping("hasCode") String code,
        @OntologyPropertyMapping("hasSummary") String summary,
        @SemanticId String revision,
        @OntologyPropertyMapping(value = "hasStep", kind = OntologyPropertyMapping.Kind.OBJECT, embedded = true)
                List<Step> steps) {
}
