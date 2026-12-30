// SPDX-License-Identifier: Apache-2.0
package ai.metaagentic.semantic.assertj;

import org.apache.jena.rdf.model.Model;
import org.apache.jena.rdf.model.ModelFactory;
import org.apache.jena.rdf.model.Resource;
import org.apache.jena.rdf.model.ResourceFactory;
import org.apache.jena.vocabulary.OWL;
import org.apache.jena.vocabulary.RDF;
import org.apache.jena.vocabulary.RDFS;
import org.assertj.core.api.AbstractAssert;

/**
 * Assertions on a graph: the generated model, or facts. Every class, property and instance is named
 * by its full IRI.
 */
public final class GraphAssert extends AbstractAssert<GraphAssert, Model> {

    GraphAssert(Model actual) {
        super(actual, GraphAssert.class);
    }

    /**
     * Verifies that the model declares a class.
     *
     * @param iri the class
     * @return this assertion
     */
    public GraphAssert declaresClass(String iri) {
        isNotNull();
        if (!isClass(iri)) {
            failWithMessage("%nExpected the model to declare the class <%s>, but its classes are:%s", iri, classes());
        }
        return this;
    }

    /**
     * Verifies that the model declares no such class.
     *
     * @param iri the class
     * @return this assertion
     */
    public GraphAssert doesNotDeclareClass(String iri) {
        isNotNull();
        if (isClass(iri)) {
            failWithMessage("%nExpected the model not to declare the class <%s>, but it does", iri);
        }
        return this;
    }

    /**
     * Verifies that the model states that one class is directly below another. What a reasoner would
     * infer does not count.
     *
     * @param subclass   the narrower class
     * @param superclass the wider class
     * @return this assertion
     */
    public GraphAssert declaresSubclass(String subclass, String superclass) {
        isNotNull();
        Resource sub = ResourceFactory.createResource(subclass);
        if (!actual.contains(sub, RDFS.subClassOf, ResourceFactory.createResource(superclass))) {
            failWithMessage("%nExpected <%s> to be a subclass of <%s>, but its superclasses are:%s", subclass,
                    superclass, Texts.lines(actual.listObjectsOfProperty(sub, RDFS.subClassOf).toList().stream()
                            .map(Texts::node)));
        }
        return this;
    }

    /**
     * Verifies that the model declares an object property, and goes on with it.
     *
     * @param iri the property
     * @return an assertion on the property
     */
    public PropertyAssert objectProperty(String iri) {
        return property(iri, OWL.ObjectProperty, "object");
    }

    /**
     * Verifies that the model declares a datatype property, and goes on with it.
     *
     * @param iri the property
     * @return an assertion on the property
     */
    public PropertyAssert datatypeProperty(String iri) {
        return property(iri, OWL.DatatypeProperty, "datatype");
    }

    /**
     * Verifies that the graph says something about an instance, and goes on with it.
     *
     * @param iri the instance
     * @return an assertion on the instance
     */
    public InstanceAssert instance(String iri) {
        isNotNull();
        Resource instance = actual.getResource(iri);
        if (!instance.listProperties().hasNext()) {
            failWithMessage("%nExpected facts about <%s>, but the instances described are:%s", iri,
                    Texts.lines(actual.listSubjects().filterKeep(Resource::isURIResource).toList().stream()
                            .map(Texts::node)));
        }
        return new InstanceAssert(instance, info.descriptionText());
    }

    /**
     * Verifies that two graphs say the same, whatever the labels of the nodes without an address.
     *
     * @param expected the other graph
     * @return this assertion
     */
    public GraphAssert isIsomorphicTo(Model expected) {
        isNotNull();
        if (!actual.isIsomorphicWith(expected)) {
            failWithMessage("%nExpected the same graph.%nMissing:%s%nNot expected:%s%n"
                            + "(a node without an address is listed on both sides even when it matches)",
                    difference(expected, actual), difference(actual, expected));
        }
        return this;
    }

    private PropertyAssert property(String iri, Resource kind, String name) {
        isNotNull();
        Resource property = actual.getResource(iri);
        if (!actual.contains(property, RDF.type, kind)) {
            failWithMessage("%nExpected the model to declare the %s property <%s>, but its %s properties are:%s",
                    name, iri, name, Texts.lines(actual.listSubjectsWithProperty(RDF.type, kind).toList().stream()
                            .map(Texts::node)));
        }
        return new PropertyAssert(property, info.descriptionText());
    }

    private boolean isClass(String iri) {
        return actual.contains(ResourceFactory.createResource(iri), RDF.type, OWL.Class);
    }

    private String classes() {
        return Texts.lines(actual.listSubjectsWithProperty(RDF.type, OWL.Class)
                .filterKeep(Resource::isURIResource).toList().stream().map(Texts::node));
    }

    private static String difference(Model left, Model right) {
        Model only = ModelFactory.createDefaultModel().add(left).remove(right);
        return Texts.lines(only.listStatements().toList().stream().map(Texts::statement));
    }
}
