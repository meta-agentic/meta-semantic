// SPDX-License-Identifier: Apache-2.0
package ai.metaagentic.semantic.core.registry;

import ai.metaagentic.semantic.core.binding.ClassBinding;
import ai.metaagentic.semantic.core.binding.SemanticBinding;
import ai.metaagentic.semantic.core.binding.SemanticBindingSource;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Loads the compile-time binding sidecar ({@code META-INF/semantic/binding.json}) via
 * the {@link SemanticBindingSource} SPI and exposes an O(1) FQCN→{@link ClassBinding}
 * map.
 *
 * <p>This is the <em>single load point</em> for the Java&#8596;ontology binding. Lookups are O(1); each {@link ClassBinding} carries its
 * own {@code baseIri} to support modules with multiple {@code @SemanticModel} packages.
 *
 * <p>A service with no binding sidecar starts in the idle state ({@link SemanticBinding#EMPTY}),
 * which is valid and produces empty graphs in the mapper.
 */
public class TBoxRegistry {

    private final SemanticBinding binding;

    /**
     * Loads the binding once, from the source you give.
     *
     * @param bindingSource where the binding comes from, for example a {@link
     *                      ai.metaagentic.semantic.core.binding.ClasspathBindingSource}
     */
    public TBoxRegistry(SemanticBindingSource bindingSource) {
        SemanticBinding loaded = Objects.requireNonNull(bindingSource, "bindingSource").load();
        this.binding = loaded == null ? SemanticBinding.EMPTY : loaded;
    }

    /**
     * Returns the immutable FQCN→{@link ClassBinding} map.
     *
     * @return the full binding map; never null
     */
    public Map<String, ClassBinding> bindings() {
        return binding.byFqcn();
    }

    /**
     * Returns the binding for a Java class by FQCN, or empty if it is not mapped.
     *
     * @param fqcn the fully-qualified Java class name
     * @return the {@link ClassBinding} or empty
     */
    public Optional<ClassBinding> bindingFor(String fqcn) {
        return Optional.ofNullable(binding.byFqcn().get(fqcn));
    }

    /**
     * Returns the full concept IRI for a Java class, built from the class binding's own
     * {@code baseIri + concept}, or empty if unmapped.
     *
     * @param fqcn the fully-qualified Java class name
     * @return the concept IRI or empty
     */
    public Optional<String> conceptIriForJavaType(String fqcn) {
        return bindingFor(fqcn).map(ClassBinding::conceptIri);
    }
}
