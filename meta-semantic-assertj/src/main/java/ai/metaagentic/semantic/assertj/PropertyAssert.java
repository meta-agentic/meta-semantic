// SPDX-License-Identifier: Apache-2.0
package ai.metaagentic.semantic.assertj;

import java.util.Arrays;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import org.apache.jena.rdf.model.Property;
import org.apache.jena.rdf.model.RDFList;
import org.apache.jena.rdf.model.RDFNode;
import org.apache.jena.rdf.model.Resource;
import org.apache.jena.rdf.model.Statement;
import org.apache.jena.vocabulary.OWL;
import org.apache.jena.vocabulary.RDFS;
import org.assertj.core.api.AbstractAssert;

/** Assertions on a property the model declares. */
public final class PropertyAssert extends AbstractAssert<PropertyAssert, Resource> {

    PropertyAssert(Resource actual, String description) {
        super(actual, PropertyAssert.class);
        as(description);
    }

    /**
     * Verifies the domain: exactly this class, or exactly the union of these classes.
     *
     * @param classes the IRIs of the classes, in any order
     * @return this assertion
     */
    public PropertyAssert hasDomain(String... classes) {
        return has(RDFS.domain, "domain", classes);
    }

    /**
     * Verifies the range: exactly this class or datatype, or exactly the union of these.
     *
     * @param types the IRIs of the classes or datatypes, in any order
     * @return this assertion
     */
    public PropertyAssert hasRange(String... types) {
        return has(RDFS.range, "range", types);
    }

    private PropertyAssert has(Property axiom, String name, String... expected) {
        // Several axioms mean their intersection, which is never the union asked for, so each is
        // shown on its own and only a single one can match.
        Set<Set<String>> found = actual.listProperties(axiom).toList().stream()
                .map(Statement::getObject).map(PropertyAssert::members).collect(Collectors.toSet());
        Set<String> wanted = Arrays.stream(expected).map(iri -> "<" + iri + ">")
                .collect(Collectors.toCollection(TreeSet::new));
        if (!found.equals(Set.of(wanted))) {
            failWithMessage("%nExpected the %s of <%s> to be:%n  %s%nbut it is:%s", name, actual.getURI(),
                    String.join(" or ", wanted), Texts.lines(found.stream().map(m -> String.join(" or ", m))));
        }
        return this;
    }

    private static Set<String> members(RDFNode node) {
        if (node.isAnon() && node.asResource().hasProperty(OWL.unionOf)) {
            return node.asResource().getProperty(OWL.unionOf).getObject().as(RDFList.class).asJavaList().stream()
                    .map(Texts::node).collect(Collectors.toCollection(TreeSet::new));
        }
        return new TreeSet<>(Set.of(Texts.node(node)));
    }
}
