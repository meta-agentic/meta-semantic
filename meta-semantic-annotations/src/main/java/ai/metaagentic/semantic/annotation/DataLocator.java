// SPDX-License-Identifier: Apache-2.0
package ai.metaagentic.semantic.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a field whose value is a Data-Plane pointer, not an inline literal.
 *
 * <p>High-density or bulk values (time series, sensor streams, scanned pages) must not be
 * inlined as RDF literals — doing so would bloat the triplestore. A field marked
 * {@code @DataLocator} is emitted by the ABox mapper as a {@code hasDataLocator}
 * pointer triple, under the base IRI of the type that declares the field, instead of
 * the raw value, keeping the bulk data in the store that holds it.
 *
 * <p>The field value must be a {@code String} locator token (or expose a
 * {@code toString()} that yields the token). A companion {@link SemanticUnit} on the
 * same field still applies and is recorded as unit metadata alongside the locator.
 *
 * <p>Composable with {@link OntologyPropertyMapping} on the same field.
 */
@Documented
@Retention(RetentionPolicy.CLASS)
@Target(ElementType.FIELD)
public @interface DataLocator {
}
