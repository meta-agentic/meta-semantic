// SPDX-License-Identifier: Apache-2.0
package ai.metaagentic.semantic.core.binding;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.util.List;
import java.util.Map;

/**
 * Immutable binding from a Java class to an ontology concept, with its property bindings.
 *
 * <p>Each class carries its own {@code baseIri} so a module with multiple
 * {@code @SemanticModel} packages (different base IRIs per package) is supported.
 *
 * <p>Deserialized from {@code META-INF/semantic/binding.json}; never derived from
 * annotations at runtime.
 *
 * @param java       the fully-qualified Java class name (FQCN)
 * @param concept    the local concept name (combined with {@link #baseIri} to form the IRI)
 * @param baseIri    the ontology base IRI for this class's package
 * @param idField    the field that holds the stable instance id; null defaults to {@code "id"}
 * @param idFields   the fields that together hold the instance id, in declaration order, when
 *                   the type has several {@code @SemanticId} fields; empty otherwise
 *
 * @param properties the ordered list of property bindings
 * @param individuals for a mapped enum, each constant's individual local name (combined
 *                    with {@link #baseIri}); empty otherwise
 */
public record ClassBinding(
        String java,
        String concept,
        String baseIri,
        String idField,
        List<String> idFields,
        List<PropertyBinding> properties,
        Map<String, String> individuals) {

    @JsonCreator
    public ClassBinding(
            @JsonProperty("java")       String java,
            @JsonProperty("concept")    String concept,
            @JsonProperty("baseIri")    String baseIri,
            @JsonProperty("idField")    String idField,
            @JsonProperty("idFields")   List<String> idFields,
            @JsonProperty("properties") List<PropertyBinding> properties,
            @JsonProperty("individuals") Map<String, String> individuals) {
        this.java = java;
        this.concept = concept;
        this.baseIri = baseIri;
        this.idField = idField;
        this.idFields = idFields != null ? List.copyOf(idFields) : List.of();
        this.properties = properties != null ? List.copyOf(properties) : List.of();
        this.individuals = individuals != null ? Map.copyOf(individuals) : Map.of();
    }

    /** Returns the effective id field name: the declared {@code idField}, or {@code "id"}. */
    public String effectiveIdField() {
        return idField != null && !idField.isBlank() ? idField : "id";
    }

    /**
     * Returns the fields whose values, joined in this order, are the instance id: the
     * declared {@code idFields}, or the one {@link #effectiveIdField()}.
     */
    public List<String> effectiveIdFields() {
        return idFields.isEmpty() ? List.of(effectiveIdField()) : idFields;
    }

    /** Returns the full concept IRI: {@code baseIri + concept}. */
    public String conceptIri() {
        return baseIri + concept;
    }
}
