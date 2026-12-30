// SPDX-License-Identifier: Apache-2.0
package ai.metaagentic.semantic.assertj;

import java.util.function.Predicate;
import org.apache.jena.datatypes.TypeMapper;
import org.apache.jena.rdf.model.Literal;
import org.apache.jena.rdf.model.Property;
import org.apache.jena.rdf.model.RDFNode;
import org.apache.jena.rdf.model.Resource;
import org.apache.jena.rdf.model.ResourceFactory;
import org.apache.jena.vocabulary.RDF;
import org.assertj.core.api.AbstractAssert;

/** Assertions on what a graph says about one instance. */
public final class InstanceAssert extends AbstractAssert<InstanceAssert, Resource> {

    InstanceAssert(Resource actual, String description) {
        super(actual, InstanceAssert.class);
        as(description);
    }

    /**
     * Verifies that the instance is stated to be of a class. What a reasoner would infer does not count.
     *
     * @param iri the class
     * @return this assertion
     */
    public InstanceAssert isA(String iri) {
        return holds(RDF.type, ResourceFactory.createResource(iri));
    }

    /**
     * Verifies that a property links the instance to another.
     *
     * @param property the IRI of the property
     * @param instance the IRI of the other instance
     * @return this assertion
     */
    public InstanceAssert pointsTo(String property, String instance) {
        return holds(ResourceFactory.createProperty(property), ResourceFactory.createResource(instance));
    }

    /**
     * Verifies that a property has a text.
     *
     * @param property the IRI of the property
     * @param value    the text
     * @return this assertion
     */
    public InstanceAssert hasValue(String property, String value) {
        return holds(ResourceFactory.createProperty(property), ResourceFactory.createStringLiteral(value));
    }

    /**
     * Verifies that a property has a number, compared by value: {@code 3} as an {@code int} equals
     * {@code 3} as a {@code long}. A decimal number and a floating-point number are never equal, as in XSD.
     *
     * @param property the IRI of the property
     * @param value    the number
     * @return this assertion
     */
    public InstanceAssert hasValue(String property, Number value) {
        return holds(ResourceFactory.createProperty(property), ResourceFactory.createTypedLiteral(value));
    }

    /**
     * Verifies that a property is true or false.
     *
     * @param property the IRI of the property
     * @param value    the truth value
     * @return this assertion
     */
    public InstanceAssert hasValue(String property, boolean value) {
        return holds(ResourceFactory.createProperty(property), ResourceFactory.createTypedLiteral(value));
    }

    /**
     * Verifies that a property has a value of any datatype, such as a date.
     *
     * @param property the IRI of the property
     * @param value    the value as it is written, e.g. {@code 2026-01-31}
     * @param datatype the IRI of the datatype
     * @return this assertion
     */
    public InstanceAssert hasValue(String property, String value, String datatype) {
        return holds(ResourceFactory.createProperty(property), ResourceFactory.createTypedLiteral(value,
                TypeMapper.getInstance().getSafeTypeByName(datatype)));
    }

    /**
     * Verifies that nothing is said with a property.
     *
     * @param property the IRI of the property
     * @return this assertion
     */
    public InstanceAssert doesNotHave(String property) {
        Property p = ResourceFactory.createProperty(property);
        if (actual.hasProperty(p)) {
            failWithMessage("%nExpected <%s> to have no <%s>, but it has:%s", actual.getURI(), property, values(p));
        }
        return this;
    }

    private InstanceAssert holds(Property property, RDFNode expected) {
        Predicate<RDFNode> same = expected.isLiteral()
                ? node -> node.isLiteral() && sameValue(expected.asLiteral(), node.asLiteral())
                : expected::equals;
        if (actual.listProperties(property).toList().stream().noneMatch(s -> same.test(s.getObject()))) {
            failWithMessage("%nExpected <%s> to have <%s>:%n  %s%nbut it has:%s", actual.getURI(),
                    property.getURI(), Texts.node(expected), values(property));
        }
        return this;
    }

    private static boolean sameValue(Literal expected, Literal found) {
        return expected.sameValueAs(found);
    }

    private String values(Property property) {
        return Texts.lines(actual.listProperties(property).toList().stream().map(s -> Texts.node(s.getObject())));
    }
}
