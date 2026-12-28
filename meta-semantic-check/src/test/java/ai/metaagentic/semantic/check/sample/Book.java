// SPDX-License-Identifier: Apache-2.0
package ai.metaagentic.semantic.check.sample;

import ai.metaagentic.semantic.annotation.OntologyMapping;
import ai.metaagentic.semantic.annotation.OntologyPropertyMapping;
import ai.metaagentic.semantic.annotation.SemanticId;
import java.time.LocalDate;

/** A book, in a condition, published on a day (xsd:date, outside the OWL 2 datatype map). */
@OntologyMapping("Book")
public record Book(@SemanticId String id, @OntologyPropertyMapping("hasCondition") Condition condition,
        @OntologyPropertyMapping("publishedOn") LocalDate publishedOn) implements Item { }
