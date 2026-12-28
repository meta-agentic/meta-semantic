// SPDX-License-Identifier: Apache-2.0
package ai.metaagentic.semantic.core.mapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ai.metaagentic.semantic.core.binding.ClasspathBindingSource;
import ai.metaagentic.semantic.core.registry.TBoxRegistry;
import ai.metaagentic.semantic.core.sample.Book;
import ai.metaagentic.semantic.units.UnitVocabulary;
import java.util.List;
import org.apache.jena.rdf.model.Model;
import org.apache.jena.rdf.model.ResourceFactory;
import org.junit.jupiter.api.Test;

/** Instance addresses are the user's, and every fact belongs to a scope. */
class InstanceAddressTest {

    private static final String ITEMS = "https://example.org/library/items/";
    private static final InstanceIri INSTANCES = InstanceIri.withBase(ITEMS);

    private static ABoxMapper mapper() {
        ClassLoader loader = InstanceAddressTest.class.getClassLoader();
        TBoxRegistry registry = new TBoxRegistry(() -> new ClasspathBindingSource().load(loader));
        return new ABoxMapper(registry, new UnitVocabulary(loader), INSTANCES);
    }

    @Test
    void theInstanceBaseIsARequiredSettingAndTheErrorNamesIt() {
        assertThatThrownBy(() -> InstanceIri.withBase(null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("instanceBase");
        assertThatThrownBy(() -> InstanceIri.withBase(" "))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("instanceBase");
        assertThatThrownBy(() -> InstanceIri.withBase("urn:example:items/"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("absolute http or https");
        assertThatThrownBy(() -> InstanceIri.withBase("https://example.org/items"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("'/' or '#'");
        assertThat(InstanceIri.withBase("https://data.example.net/x#").base()).isEqualTo("https://data.example.net/x#");
    }

    @Test
    void theSameIdInTwoScopesIsTwoInstances() {
        ABoxMapper mapper = mapper();
        Model north = mapper.mapToGraph(new Book("B-1"), new InstanceContext(Scope.of("north"), "B-1"));
        Model south = mapper.mapToGraph(new Book("B-1"), new InstanceContext(Scope.of("south"), "B-1"));

        assertThat(north.containsResource(ResourceFactory.createResource(ITEMS + "north/B-1"))).isTrue();
        assertThat(south.containsResource(ResourceFactory.createResource(ITEMS + "south/B-1"))).isTrue();
        assertThat(north.containsResource(ResourceFactory.createResource(ITEMS + "south/B-1"))).isFalse();
    }

    @Test
    void aScopeHasOneOrMoreSegmentsEncodedLikeAnId() {
        assertThat(INSTANCES.of(Scope.of("north", "2026"), "B-1")).isEqualTo(ITEMS + "north/2026/B-1");
        assertThat(INSTANCES.of(Scope.of("a/b c"), "B-1")).isEqualTo(ITEMS + "a%2Fb%20c/B-1");
        assertThat(INSTANCES.scopePrefix(Scope.of("north"))).isEqualTo(ITEMS + "north/");
        assertThatThrownBy(() -> new Scope(List.of())).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new InstanceContext(null, "B-1")).isInstanceOf(NullPointerException.class);
    }

    @Test
    void aSegmentIsCheckedByHand() {
        String unpairedSurrogate = "B-\uD800";
        for (String bad : new String[] {"", "  ", ".", "..", "x".repeat(InstanceIri.MAX_SEGMENT_LENGTH + 1),
                unpairedSurrogate}) {
            assertThatThrownBy(() -> INSTANCES.of(Scope.of("north"), bad)).as("id %s", bad)
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> Scope.of(bad)).as("scope %s", bad)
                    .isInstanceOf(IllegalArgumentException.class);
        }
        assertThat(INSTANCES.of(Scope.of("north"), "x".repeat(InstanceIri.MAX_SEGMENT_LENGTH)))
                .endsWith("/" + "x".repeat(InstanceIri.MAX_SEGMENT_LENGTH));
    }
}
