// SPDX-License-Identifier: Apache-2.0
package ai.metaagentic.semantic.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Repeatable;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Declares the QUDT unit for a quantity field.
 *
 * <p>Applied to a field that carries a physical quantity (typically a
 * {@code javax.measure.Quantity}), this annotation records the QUDT unit local-name
 * that the ABox mapper should emit as {@code qudt:hasUnit} when projecting the field
 * to RDF. The local-name is resolved against the QUDT unit vocabulary at runtime.
 *
 * <p>Examples: {@code "VOLT"}, {@code "KM"}, {@code "DEG"}.
 *
 * <p>This annotation carries a {@code String} unit name, not a {@code Unit<?>}:
 * the {@code meta-semantic-annotations} module is zero-dependency and must not
 * pull in {@code javax.measure}. The JSR-385 typing lives on the domain field.
 *
 * <p>Repeatable: a field with multiple unit facets may carry more than one
 * {@code @SemanticUnit}.
 *
 * @see SemanticUnits
 */
@Documented
@Repeatable(SemanticUnits.class)
@Retention(RetentionPolicy.CLASS)
@Target(ElementType.FIELD)
public @interface SemanticUnit {

    /**
     * QUDT unit local-name, e.g. {@code "VOLT"}, {@code "KM"}, {@code "DEG"}.
     *
     * <p>Resolved against the QUDT unit vocabulary when the ABox is written.
     * Must not be blank and must not be an absolute URI.
     *
     * @return the QUDT unit local-name
     */
    String value();
}
