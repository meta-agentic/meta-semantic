// SPDX-License-Identifier: Apache-2.0
package ai.metaagentic.semantic.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Binds a class to a concept of your own ontology.
 *
 * <p>The annotated type is intercepted at compile time by the {@code TBoxProcessor}
 * (JSR 269), which emits a pure TBox ({@code META-INF/semantic/tbox.ttl}) and a
 * private Java&#8596;concept binding sidecar ({@code META-INF/semantic/binding.json})
 * into the consuming module's class output. {@link RetentionPolicy#CLASS} keeps the
 * marker visible to the compiler (and Jandex) while hiding it from runtime reflection
 * engines.
 *
 * <p>The {@link #value()} holds a <em>local concept name</em> (e.g.
 * {@code "NonConformance"}), never an absolute URI. The base IRI is declared once per
 * package via {@link SemanticModel} on the {@code package-info.java}. Cross-vocabulary
 * alignment (your {@code X ≡ sosa:Y}) belongs in a separate alignment file, not
 * here.
 *
 * @see OntologyPropertyMapping
 * @see SemanticModel
 */
@Documented
@Retention(RetentionPolicy.CLASS)
@Target(ElementType.TYPE)
public @interface OntologyMapping {

    /**
     * Local concept name resolved against the enclosing package's
     * {@link SemanticModel#baseIri()}.
     *
     * <p>Must be a simple local name such as {@code "NonConformance"}, never an
     * absolute URI. The processor rejects any value containing {@code "://"} or a
     * known external ontology host.
     *
     * @return the local concept name; must not be blank
     */
    String value();
}
