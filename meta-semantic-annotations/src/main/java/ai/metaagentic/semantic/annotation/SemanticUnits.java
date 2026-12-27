// SPDX-License-Identifier: Apache-2.0
package ai.metaagentic.semantic.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Container annotation for repeated {@link SemanticUnit} declarations on a single field.
 *
 * <p>Synthesised automatically by the compiler when multiple {@link SemanticUnit}
 * annotations are placed on the same field. Not intended for direct use.
 *
 * @see SemanticUnit
 */
@Documented
@Retention(RetentionPolicy.CLASS)
@Target(ElementType.FIELD)
public @interface SemanticUnits {

    /** The repeated {@link SemanticUnit} declarations. */
    SemanticUnit[] value();
}
