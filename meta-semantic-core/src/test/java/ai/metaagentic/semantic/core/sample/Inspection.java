// SPDX-License-Identifier: Apache-2.0
package ai.metaagentic.semantic.core.sample;

import ai.metaagentic.semantic.annotation.OntologyMapping;
import ai.metaagentic.semantic.annotation.OntologyPropertyMapping;
import ai.metaagentic.semantic.annotation.SemanticId;
import java.time.Instant;
import java.util.Optional;

/**
 * Sample mapped record exercising the emission rules on the ABox side: a typed
 * literal per the property's XSD range, an enum constant as its named individual, and an
 * {@code Optional} object property.
 */
@OntologyMapping("Inspection")
public record Inspection(
        @SemanticId String id,
        @OntologyPropertyMapping("inspectedAt") Instant at,
        @OntologyPropertyMapping("hasCondition") BookCondition phase,
        @OntologyPropertyMapping(value = "aboutBook", kind = OntologyPropertyMapping.Kind.OBJECT)
                Optional<Book> item,
        @OntologyPropertyMapping("confidence") double confidence) {
}
