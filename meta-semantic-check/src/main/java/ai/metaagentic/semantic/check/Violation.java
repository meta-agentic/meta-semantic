// SPDX-License-Identifier: Apache-2.0
package ai.metaagentic.semantic.check;

import java.util.Objects;
import java.util.Set;

/**
 * One reason the models fail the check.
 *
 * @param kind    what is wrong
 * @param entity  the IRI of the class or property concerned, or {@code null} when the finding
 *                is about the models as a whole
 * @param models  the names of the models that emit it; empty when no model wrote it alone
 * @param message the finding in words, naming the entity and the models
 */
public record Violation(Kind kind, String entity, Set<String> models, String message) {

    public Violation {
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(message, "message");
        models = Set.copyOf(models);
    }

    /** What a violation is about. */
    public enum Kind {
        /** A model the OWL API cannot read as OWL without repairing it. */
        NOT_OWL,
        /** The models together have no model at all. */
        INCONSISTENT,
        /** A class that can have no instance. */
        UNSATISFIABLE_CLASS,
        /** A property that can never have a value. */
        UNSATISFIABLE_PROPERTY,
        /** An axiom outside the OWL 2 DL profile. */
        OUTSIDE_OWL2_DL,
        /** One IRI declared both an object property and a datatype property. */
        PUNNED_PROPERTY,
        /** Several domains read as their intersection instead of their union. */
        DOMAIN_INTERSECTION,
        /** A Java subtype between two mapped types that the model does not entail. */
        SUBTYPE_NOT_ENTAILED,
        /** A property without a range. */
        NO_RANGE,
        /** A property declared by more than one model. */
        SHARED_PROPERTY,
        /** A mapped enum whose class has a different number of individuals than constants. */
        OPEN_ENUM,
        /** A type the binding names in a way the runtime cannot look up. */
        BINDING_NAME
    }

    @Override
    public String toString() {
        return message;
    }
}
