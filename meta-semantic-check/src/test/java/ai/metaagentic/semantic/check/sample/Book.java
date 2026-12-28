// SPDX-License-Identifier: Apache-2.0
package ai.metaagentic.semantic.check.sample;

import ai.metaagentic.semantic.annotation.OntologyMapping;
import ai.metaagentic.semantic.annotation.OntologyPropertyMapping;
import ai.metaagentic.semantic.annotation.SemanticId;

/** A book, in a condition. */
@OntologyMapping("Book")
public record Book(@SemanticId String id, @OntologyPropertyMapping("hasCondition") Condition condition)
        implements Item { }
