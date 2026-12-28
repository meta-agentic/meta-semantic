// SPDX-License-Identifier: Apache-2.0
package ai.metaagentic.semantic.core.binding;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Immutable binding from a Java field to an ontology property.
 *
 * <p>Deserialized from {@code META-INF/semantic/binding.json}; never derived from
 * annotations at runtime.
 *
 * <p>Uses {@link PropertyKind} (not the CLASS-retained annotation's inner enum) so
 * {@code space-semantic-core} does not import {@code OntologyPropertyMapping} at runtime
 *.
 *
 * @param field       the Java field name
 * @param property    the local property name (resolved to full IRI via the class binding's base IRI)
 * @param kind        {@link PropertyKind#DATATYPE} or {@link PropertyKind#OBJECT}
 * @param unit        optional QUDT unit symbol (from {@code @SemanticUnit}); may be null
 * @param dataLocator when {@code true} the mapper writes {@code hasDataLocator}, under the
 *                    class's base IRI, instead of an inline literal
 * @param datatype    for a datatype property, the XSD datatype IRI of the literal the mapper
 *                    writes (the property's range); null in a binding written without one
 * @param embedded    for an object property, {@code true} when the target is a part of its
 *                    owner: the mapper writes the part's triples with the owner's and names
 *                    it under the owner
 */
public record PropertyBinding(
        String field,
        String property,
        PropertyKind kind,
        String unit,
        boolean dataLocator,
        String datatype,
        boolean embedded) {

    @JsonCreator
    public PropertyBinding(
            @JsonProperty("field")       String field,
            @JsonProperty("property")    String property,
            @JsonProperty("kind")        PropertyKind kind,
            @JsonProperty("unit")        String unit,
            @JsonProperty("dataLocator") boolean dataLocator,
            @JsonProperty("datatype")    String datatype,
            @JsonProperty("embedded")    boolean embedded) {
        this.field = field;
        this.property = property;
        this.kind = kind != null ? kind : PropertyKind.DATATYPE;
        this.unit = unit;
        this.dataLocator = dataLocator;
        this.datatype = datatype;
        this.embedded = embedded;
    }
}
