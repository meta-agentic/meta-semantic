// SPDX-License-Identifier: Apache-2.0
package ai.metaagentic.semantic.core.sample;

import ai.metaagentic.semantic.annotation.OntologyMapping;
import ai.metaagentic.semantic.annotation.OntologyPropertyMapping;
import ai.metaagentic.semantic.annotation.SemanticId;
import java.util.List;

/**
 * Sample mapped entity exercising generic aggregate/container support:
 * a collection of mapped objects ({@code parts} → object properties) and a
 * collection of literals ({@code tags} → datatype properties).
 */
@OntologyMapping("Series")
public class Series {

    @SemanticId private final String id;

    @OntologyPropertyMapping(value = "hasPart", kind = OntologyPropertyMapping.Kind.OBJECT)
    private final List<Book> parts;

    @OntologyPropertyMapping("hasTag")
    private final List<String> tags;

    public Series(String id, List<Book> parts, List<String> tags) {
        this.id = id;
        this.parts = parts;
        this.tags = tags;
    }
}
