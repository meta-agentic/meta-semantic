// SPDX-License-Identifier: Apache-2.0
package org.example.library;

import static ai.metaagentic.semantic.assertj.SemanticAssertions.assertThat;

import ai.metaagentic.semantic.core.binding.ClasspathBindingSource;
import ai.metaagentic.semantic.core.mapper.ABoxMapper;
import ai.metaagentic.semantic.core.mapper.InstanceContext;
import ai.metaagentic.semantic.core.mapper.InstanceIri;
import ai.metaagentic.semantic.core.mapper.Scope;
import ai.metaagentic.semantic.core.registry.TBoxRegistry;
import ai.metaagentic.semantic.units.UnitVocabulary;
import org.apache.jena.rdf.model.Model;
import org.junit.jupiter.api.Test;

/** What the README promises at run time: an object in, its facts out, with no container. */
class FactsTest {

    private static final String LIBRARY = "https://example.org/library#";
    private static final String BRANCH = "https://example.org/library/items/branch-north/";

    @Test
    void aLoanBecomesFactsUnderTheProjectsOwnAddressesAndScope() {
        ABoxMapper mapper = new ABoxMapper(
                new TBoxRegistry(new ClasspathBindingSource()),
                new UnitVocabulary(),
                InstanceIri.withBase("https://example.org/library/items/"));

        Loan loan = new Loan("L-7", new Book("978-0", "Dune"), LoanState.OPEN);
        String id = mapper.instanceId(loan).orElseThrow();
        Model facts = mapper.mapToGraph(loan, new InstanceContext(Scope.of("branch-north"), id));

        assertThat(facts).instance(BRANCH + "L-7")
                .isA(LIBRARY + "Loan")
                .pointsTo(LIBRARY + "lendsBook", BRANCH + "978-0")
                .pointsTo(LIBRARY + "hasState", LIBRARY + "LoanState_OPEN");
    }
}
