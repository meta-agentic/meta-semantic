// SPDX-License-Identifier: Apache-2.0
package ai.metaagentic.semantic.assertj;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URL;
import java.util.Collections;
import java.util.List;
import org.apache.jena.rdf.model.Model;
import org.apache.jena.rdf.model.ModelFactory;
import org.apache.jena.riot.Lang;
import org.apache.jena.riot.RDFDataMgr;

/**
 * The entry point of the assertions on the generated model and on facts. Both are Jena models, and
 * they are compared as graphs: order, prefixes and formatting do not matter.
 *
 * <p>The assertions on a check report are in {@link CheckAssertions}, a class of their own, so that
 * a project without {@code meta-semantic-check} compiles against this one.
 */
public final class SemanticAssertions {

    private static final String MODEL_RESOURCE = "META-INF/semantic/tbox.ttl";

    private SemanticAssertions() { }

    /**
     * Starts an assertion on a model or on facts.
     *
     * @param actual the graph to assert on
     * @return the assertion
     */
    public static GraphAssert assertThat(Model actual) {
        return new GraphAssert(actual);
    }

    /**
     * Reads every model the processor wrote that the class loader can see, the project's own and
     * those of its dependencies, into one graph.
     *
     * @param loader the class loader of the test
     * @return the models together
     * @throws IllegalStateException when there is none, which mostly means the processor did not run
     */
    public static Model generatedModel(ClassLoader loader) {
        try {
            List<URL> found = Collections.list(loader.getResources(MODEL_RESOURCE));
            if (found.isEmpty()) {
                throw new IllegalStateException("no " + MODEL_RESOURCE + " on the class path:"
                        + " did the annotation processor run on the annotated types?");
            }
            Model all = ModelFactory.createDefaultModel();
            for (URL url : found) {
                Model one = ModelFactory.createDefaultModel();
                try (InputStream in = url.openStream()) {
                    RDFDataMgr.read(one, in, Lang.TURTLE);
                }
                all.add(one);
            }
            return all;
        } catch (IOException e) {
            throw new UncheckedIOException("cannot read " + MODEL_RESOURCE, e);
        }
    }
}
