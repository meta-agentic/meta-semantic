// SPDX-License-Identifier: Apache-2.0
package ai.metaagentic.semantic.core.sample;

import ai.metaagentic.semantic.annotation.OntologyMapping;
import ai.metaagentic.semantic.annotation.OntologyPropertyMapping;
import ai.metaagentic.semantic.annotation.SemanticId;

/**
 * Sample mapped record whose id sits in a wrapper and which points at a {@link Procedure},
 * a type with a composite id.
 */
@OntologyMapping("Exhibition")
public record Exhibition(
        @SemanticId ExhibitionId id,
        @OntologyPropertyMapping(value = "usesProcedure", kind = OntologyPropertyMapping.Kind.OBJECT)
                Procedure procedure,
        @OntologyPropertyMapping(value = "followsExhibition", kind = OntologyPropertyMapping.Kind.OBJECT)
                Exhibition previous) {
}
