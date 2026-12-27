// SPDX-License-Identifier: Apache-2.0
package ai.metaagentic.semantic.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Binds a field to a property (TBox property) of your own ontology.
 *
 * <p>Applied to a field of a type annotated with {@link OntologyMapping}, this
 * records the local property name and optionally the property kind. The
 * {@code TBoxProcessor} resolves the full IRI at compile time by combining
 * {@link #value()} with the enclosing package's {@link SemanticModel#baseIri()}
 *.
 *
 * @see OntologyMapping
 */
@Documented
@Retention(RetentionPolicy.CLASS)
@Target(ElementType.FIELD)
public @interface OntologyPropertyMapping {

    /**
     * Local property name resolved against the enclosing package's
     * {@link SemanticModel#baseIri()}.
     *
     * <p>Must be a simple local name such as {@code "hasTitle"}, never an absolute URI.
     *
     * @return the local property name; must not be blank
     */
    String value();

    /**
     * Declares whether this property is a datatype or object property.
     *
     * <p>{@link Kind#INFER} (the default) lets the processor decide from whether the
     * field's declared type is itself {@code @OntologyMapping}-annotated: mapped type →
     * {@code OBJECT}; anything else → {@code DATATYPE}.
     *
     * @return the property kind; defaults to {@link Kind#INFER}
     */
    Kind kind() default Kind.INFER;

    /**
     * Declares the target of an object property a part of this instance: a value with no
     * life of its own, such as the parameters of a definition. The ABox then writes the
     * part's own triples together with its owner's, and names the part under its owner
     * ({@code {owner IRI}/{part id}}), so two owners' parts with the same id stay two
     * instances. Without it the property only
     * links to the target, which is described when it is published itself.
     *
     * <p>Only an object property can be embedded; anything else is a compile error.
     *
     * @return {@code true} when the target is written with, and named under, this instance
     */
    boolean embedded() default false;

    /**
     * Property-kind discriminator used by the TBox processor and the runtime ABox mapper.
     */
    enum Kind {
        /** The processor infers kind from whether the field type is itself an ontology concept. */
        INFER,
        /** Explicit datatype property — value is emitted as an RDF literal. */
        DATATYPE,
        /** Explicit object property — value is emitted as a link to another instance IRI. */
        OBJECT
    }
}
