// SPDX-License-Identifier: Apache-2.0
package ai.metaagentic.semantic.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Declares the local ontology base IRI for a package.
 *
 * <p>Placed in a {@code package-info.java}, this annotation supplies the absolute
 * base IRI that the {@code TBoxProcessor} prepends to every local concept and
 * property name found in {@link OntologyMapping} and {@link OntologyPropertyMapping}
 * annotations within that package. Domain code never repeats the namespace — the IRI
 * is resolved once per package at compile time.
 *
 * <p>{@link RetentionPolicy#CLASS} keeps the marker visible to bytecode-reading
 * tooling — the {@code TBoxProcessor} (which reads it at compile time regardless of
 * retention, before it would be stripped) and downstream consumers such as a
 * coverage check that scopes itself to packages carrying this annotation — while
 * still hiding it from runtime reflection, same
 * as {@link OntologyMapping}. {@link ElementType#PACKAGE}: declared once in
 * {@code package-info.java} per semantic domain package.
 *
 * <p>Example:
 * <pre>{@code
 * @SemanticModel(baseIri = "https://example.org/library#")
 * package org.example.library;
 * import ai.metaagentic.semantic.annotation.SemanticModel;
 * }</pre>
 *
 * @see OntologyMapping
 */
@Documented
@Retention(RetentionPolicy.CLASS)
@Target(ElementType.PACKAGE)
public @interface SemanticModel {

    /**
     * The absolute local base IRI for this package's ontology concepts.
     *
     * <p>The address is yours: any absolute {@code http} or {@code https} IRI that ends
     * with {@code '#'} or {@code '/'}, e.g. {@code "https://example.org/library#"}. The
     * processor rejects any other value with a compile error that says why.
     *
     * @return the base IRI; must not be blank
     */
    String baseIri();
}
