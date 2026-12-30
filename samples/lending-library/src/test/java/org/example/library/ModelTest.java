// SPDX-License-Identifier: Apache-2.0
package org.example.library;

import static ai.metaagentic.semantic.assertj.SemanticAssertions.assertThat;
import static ai.metaagentic.semantic.assertj.SemanticAssertions.generatedModel;

import org.apache.jena.rdf.model.Model;
import org.junit.jupiter.api.Test;

/** What the README promises, read from the compiled classes. */
class ModelTest {

    private static final String LIBRARY = "https://example.org/library#";
    private static final String XSD_STRING = "http://www.w3.org/2001/XMLSchema#string";

    private final Model model = generatedModel(getClass().getClassLoader());

    @Test
    void theModelIsWrittenAtCompileTimeUnderTheProjectsOwnAddress() {
        assertThat(model).declaresClass(LIBRARY + "Book");
        assertThat(model).objectProperty(LIBRARY + "lendsBook")
                .hasDomain(LIBRARY + "Loan").hasRange(LIBRARY + "Book");
        assertThat(model).datatypeProperty(LIBRARY + "hasTitle")
                .hasDomain(LIBRARY + "Book").hasRange(XSD_STRING);
        assertThat(model).instance(LIBRARY + "LoanState_OPEN").isA(LIBRARY + "LoanState");
    }
}
