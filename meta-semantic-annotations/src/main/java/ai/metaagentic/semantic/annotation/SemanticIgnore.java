// SPDX-License-Identifier: Apache-2.0
package ai.metaagentic.semantic.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Explicit opt-out from semantic coverage for a type that is deliberately not an
 * ontology concept.
 *
 * <p>In a module that checks its semantic coverage, every domain record is
 * expected to carry either {@link OntologyMapping} or this annotation — enforced
 * by a build guard so coverage
 * cannot silently regress as the domain grows. Use this for types that are
 * intentionally out of scope for the TBox — identifier/value wrappers, transport
 * events, and similar — never as a shortcut to defer real annotation work.
 *
 * <p>{@link RetentionPolicy#CLASS} matches {@link OntologyMapping}: visible to
 * bytecode-reading tools (the build guard, Jandex) while absent from runtime
 * reflection.
 *
 * @see OntologyMapping
 */
@Documented
@Retention(RetentionPolicy.CLASS)
@Target(ElementType.TYPE)
public @interface SemanticIgnore {

    /**
     * Why this type is deliberately excluded from semantic coverage.
     *
     * @return a non-blank justification; the build guard rejects a blank reason
     */
    String reason();
}
