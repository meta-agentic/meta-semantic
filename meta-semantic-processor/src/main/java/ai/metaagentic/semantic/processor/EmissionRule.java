// SPDX-License-Identifier: Apache-2.0
package ai.metaagentic.semantic.processor;

/**
 * The TBox emission rules the {@link TBoxProcessor} applies. Each rule has a processor test with one input
 * ({@code EmissionRuleTest#rule_<NAME>}), and a guard test fails while a rule here has
 * none, so a new rule cannot ship without its case.
 */
public enum EmissionRule {

    /** Each {@code @OntologyMapping} type is declared {@code owl:Class}. */
    CLASS_DECLARATION,

    /**
     * A property's domain is its class when one class of the module uses it, and the
     * {@code owl:unionOf} of its classes when several do — never one {@code rdfs:domain}
     * per class, which OWL and RDFS both read as the intersection.
     */
    UNION_DOMAIN,

    /**
     * A mapped type is {@code rdfs:subClassOf} each nearest mapped supertype (superclass
     * or interface, through unmapped intermediates): the permitted subtypes of a mapped
     * sealed interface sit below it.
     */
    SUBCLASS_OF_MAPPED_SUPERTYPE,

    /**
     * The mapped permitted subtypes of a mapped sealed type are pairwise disjoint
     * ({@code owl:AllDisjointClasses}) when Java makes them so: all are classes and none
     * extends another (an interface, or a subtype extending a sibling, voids the axiom for
     * the group). Two of them mapped to the same concept is a compile error.
     */
    DISJOINT_SEALED_SUBTYPES,

    /**
     * An object property's range is the mapped class of the field's type (the element
     * type of a collection, the value type of a map, the content of an {@code Optional}, the
     * bound of a type variable or wildcard), the union when several; an object property
     * whose target is not mapped is a compile error.
     */
    OBJECT_RANGE,

    /**
     * A datatype property's range is the XSD datatype of the literal the ABox writes for
     * the field's Java type ({@link XsdDatatypes}), the datatype union when several; the
     * same datatype is recorded in the binding so the ABox writes that typed literal. A value object
     * that is a record of one component, and not itself mapped, is that component, unless
     * the component is a container; the record's own {@code toString()} is not consulted, so a
     * wrapper that renders its value differently is written as the raw component.
     */
    DATATYPE_RANGE,

    /**
     * A mapped enum is a closed class: one named individual per constant, the class
     * below their {@code owl:oneOf}, the individuals pairwise different; the binding
     * records each constant's individual so the ABox can point at it.
     */
    ENUM_INDIVIDUALS,

    /** One property IRI declared with two kinds (object and datatype) in a module is a compile error. */
    KIND_CONFLICT_ERROR,

    /**
     * A concept or property name must be a plain local name (letters and digits of any
     * script, '_', '-', '.'): no external URI, no character that could leave the IRI; a
     * base IRI must hold no character an IRI cannot. The TBox carries no Java name and no
     * external IRI.
     */
    LOCAL_NAME_ONLY,

    /** The binding names each Java type by its binary name, the name the runtime looks it up by. */
    BINARY_NAME_BINDING,

    /**
     * The binding names the {@code @SemanticId} fields of a type in declaration order; their
     * values joined by {@code '@'} are the instance id ({@code type@version}), so two types
     * mapped to one concept that declare the same id fields name the same instance
     *.
     */
    COMPOSITE_ID_BINDING,

    /**
     * The binding marks an object property whose target is a part of its owner
     * ({@code embedded}), so the ABox writes the part with the owner and names it under the
     * owner; an embedded property that is not an object property is a compile error.
     */
    EMBEDDED_PART_BINDING,

    /**
     * A module with a {@code @DataLocator} field declares the platform property
     * {@code core:hasDataLocator} the ABox writes, identically in every module.
     */
    DATA_LOCATOR_DECLARATION
}
