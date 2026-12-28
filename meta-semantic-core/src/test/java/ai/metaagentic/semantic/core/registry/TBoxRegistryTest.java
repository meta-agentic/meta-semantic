// SPDX-License-Identifier: Apache-2.0
package ai.metaagentic.semantic.core.registry;

import static org.assertj.core.api.Assertions.assertThat;

import ai.metaagentic.semantic.core.binding.ClasspathBindingSource;
import ai.metaagentic.semantic.core.binding.SemanticBinding;
import ai.metaagentic.semantic.core.sample.Loan;
import org.junit.jupiter.api.Test;

/**
 * Verifies the rebooted {@link TBoxRegistry} loads {@code META-INF/semantic/binding.json}
 * from the classpath and exposes O(1) bindings keyed by FQCN.
 *
 * <p>The binding.json on the test classpath is emitted by the TBoxProcessor over the
 * sample entities via the compiler plugin configured in the module's pom.xml.
 */
class TBoxRegistryTest {

    private static TBoxRegistry loadedRegistry() {
        ClasspathBindingSource source = new ClasspathBindingSource();
        SemanticBinding binding = source.load(TBoxRegistryTest.class.getClassLoader());
        TBoxRegistry registry = new TBoxRegistry(new FixedBindingSource(binding));
        return registry;
    }

    @Test
    void loadsBindingFromClasspath() {
        TBoxRegistry registry = loadedRegistry();
        assertThat(registry.bindings()).isNotEmpty();
    }

    @Test
    void conceptIriResolvesForMappedType() {
        TBoxRegistry registry = loadedRegistry();
        String fqcn = Loan.class.getName();

        assertThat(registry.conceptIriForJavaType(fqcn))
                .isPresent()
                .hasValueSatisfying(iri -> {
                    assertThat(iri).startsWith("https://example.org/library#");
                    assertThat(iri).endsWith("Loan");
                });
    }

    @Test
    void bindingForKnownTypeContainsFields() {
        TBoxRegistry registry = loadedRegistry();
        String fqcn = Loan.class.getName();

        assertThat(registry.bindingFor(fqcn))
                .isPresent()
                .hasValueSatisfying(cb -> {
                    assertThat(cb.properties()).isNotEmpty();
                    assertThat(cb.properties()).anyMatch(pb -> pb.field().equals("title"));
                });
    }

    @Test
    void unmappedTypeReturnsEmpty() {
        TBoxRegistry registry = loadedRegistry();
        assertThat(registry.conceptIriForJavaType("org.example.does.not.Exist")).isEmpty();
    }

    @Test
    void idleRegistryOnEmptyBinding() {
        TBoxRegistry idle = new TBoxRegistry(new FixedBindingSource(SemanticBinding.EMPTY));
        assertThat(idle.bindings()).isEmpty();
    }

    /** Test-only binding source backed by a pre-loaded SemanticBinding. */
    private record FixedBindingSource(SemanticBinding binding)
            implements ai.metaagentic.semantic.core.binding.SemanticBindingSource {
        @Override
        public SemanticBinding load() {
            return binding;
        }
    }
}
