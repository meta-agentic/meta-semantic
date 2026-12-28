// SPDX-License-Identifier: Apache-2.0
package ai.metaagentic.semantic.core.sample;

import ai.metaagentic.semantic.annotation.OntologyMapping;
import ai.metaagentic.semantic.annotation.SemanticId;

/**
 * Sample mapped concept used as the target of an object relationship.
 * Binds to the local {@code core:Book} concept.
 */
@OntologyMapping("Book")
public class Book {

    @SemanticId
    private final String id;

    public Book(String id) {
        this.id = id;
    }
}
