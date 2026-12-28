// SPDX-License-Identifier: Apache-2.0
package ai.metaagentic.semantic.core.sample;

import ai.metaagentic.semantic.annotation.DataLocator;
import ai.metaagentic.semantic.annotation.OntologyMapping;
import ai.metaagentic.semantic.annotation.OntologyPropertyMapping;
import ai.metaagentic.semantic.annotation.SemanticId;
import ai.metaagentic.semantic.annotation.SemanticUnit;

/**
 * Sample mapped entity with one id field, one datatype field, one object relationship,
 * and one data-locator field (anti-bloat).
 * Binds to the local {@code core:Loan} concept.
 */
@OntologyMapping("Loan")
public class Loan {

    @SemanticId
    private final String id;

    @OntologyPropertyMapping("hasTitle")
    private final String title;

    @OntologyPropertyMapping(value = "lendsBook", kind = OntologyPropertyMapping.Kind.OBJECT)
    private final Book book;

    @OntologyPropertyMapping("hasScanRef")
    @DataLocator
    @SemanticUnit("mm")
    private final String scanLocator;

    public Loan(String id, String title, Book book,
            String scanLocator) {
        this.id = id;
        this.title = title;
        this.book = book;
        this.scanLocator = scanLocator;
    }

    public Loan(String id, String title, Book book) {
        this(id, title, book, null);
    }
}
