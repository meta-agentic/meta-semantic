// SPDX-License-Identifier: Apache-2.0
package org.example.library;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import ai.metaagentic.semantic.core.binding.ClasspathBindingSource;
import ai.metaagentic.semantic.core.mapper.ABoxMapper;
import ai.metaagentic.semantic.core.mapper.InstanceContext;
import ai.metaagentic.semantic.core.mapper.InstanceIri;
import ai.metaagentic.semantic.core.mapper.Scope;
import ai.metaagentic.semantic.core.registry.TBoxRegistry;
import ai.metaagentic.semantic.units.UnitVocabulary;
import java.io.StringWriter;
import org.apache.jena.rdf.model.Model;
import org.junit.jupiter.api.Test;

/** What the README promises at run time: an object in, its facts out, with no container. */
class FactsTest {

    @Test
    void aLoanBecomesFactsUnderTheProjectsOwnAddressesAndScope() {
        ABoxMapper mapper = new ABoxMapper(
                new TBoxRegistry(new ClasspathBindingSource()),
                new UnitVocabulary(),
                InstanceIri.withBase("https://example.org/library/items/"));

        Loan loan = new Loan("L-7", new Book("978-0", "Dune"), LoanState.OPEN);
        String id = mapper.instanceId(loan).orElseThrow();
        Model facts = mapper.mapToGraph(loan, new InstanceContext(Scope.of("branch-north"), id));

        StringWriter nt = new StringWriter();
        facts.write(nt, "N-TRIPLES");
        String text = nt.toString();
        assertEquals("L-7", id);
        assertTrue(text.contains("<https://example.org/library/items/branch-north/L-7> "
                + "<http://www.w3.org/1999/02/22-rdf-syntax-ns#type> <https://example.org/library#Loan>"), text);
        assertTrue(text.contains("<https://example.org/library#lendsBook> "
                + "<https://example.org/library/items/branch-north/978-0>"), text);
        assertTrue(text.contains("<https://example.org/library#hasState> <https://example.org/library#LoanState_OPEN>"),
                text);
    }
}
