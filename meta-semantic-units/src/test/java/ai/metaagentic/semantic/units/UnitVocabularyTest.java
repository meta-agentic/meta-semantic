// SPDX-License-Identifier: Apache-2.0
package ai.metaagentic.semantic.units;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** The unit table: every symbol resolves to a unit of the public QUDT vocabulary. */
class UnitVocabularyTest {

    private final UnitVocabulary vocab = new UnitVocabulary();

    @Test
    void commonSymbolsResolveToQudtIris() {
        assertThat(vocab.iriForSymbol("V")).hasValue("http://qudt.org/vocab/unit/V");
        assertThat(vocab.iriForSymbol("km")).hasValue("http://qudt.org/vocab/unit/KiloM");
        assertThat(vocab.iriForSymbol("deg")).hasValue("http://qudt.org/vocab/unit/DEG");
        assertThat(vocab.iriForSymbol("°C")).hasValue("http://qudt.org/vocab/unit/DEG_C");
    }

    @Test
    void everyIriIsQudts() {
        assertThat(vocab.all()).isNotEmpty();
        vocab.all().forEach((symbol, iri) ->
                assertThat(iri).as("IRI for '%s'", symbol).startsWith("http://qudt.org/vocab/unit/"));
    }

    @Test
    void anUnknownOrBlankSymbolHasNoIri() {
        assertThat(vocab.iriForSymbol("BOGUS")).isEmpty();
        assertThat(vocab.iriForSymbol(null)).isEmpty();
        assertThat(vocab.iriForSymbol(" ")).isEmpty();
    }
}
