// SPDX-License-Identifier: Apache-2.0
package ai.metaagentic.semantic.core.binding;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * The full parsed content of {@code META-INF/semantic/binding.json}.
 *
 * <p>Holds the version and an indexed map of class bindings keyed by FQCN for O(1) lookup.
 * Each {@link ClassBinding} carries its own {@code baseIri} so modules with multiple
 * {@code @SemanticModel} packages (different IRIs per sub-package) are handled correctly
 *.
 *
 * @param version  the binding format version (currently {@code 1})
 * @param byFqcn   immutable FQCN→{@link ClassBinding} map
 */
public record SemanticBinding(int version, Map<String, ClassBinding> byFqcn) {

    /** An empty binding representing the idle state (no binding.json on the classpath). */
    public static final SemanticBinding EMPTY = new SemanticBinding(1, Map.of());

    @JsonCreator
    public static SemanticBinding fromJson(
            @JsonProperty("version") int version,
            @JsonProperty("classes") List<ClassBinding> classes) {
        List<ClassBinding> safe = classes != null ? classes : List.of();
        Map<String, ClassBinding> map = safe.stream()
                .collect(Collectors.toUnmodifiableMap(ClassBinding::java, Function.identity()));
        return new SemanticBinding(version, map);
    }

    public SemanticBinding {
        byFqcn = Map.copyOf(byFqcn);
    }
}
