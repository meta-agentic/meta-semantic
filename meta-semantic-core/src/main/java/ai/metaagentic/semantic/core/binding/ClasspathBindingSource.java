// SPDX-License-Identifier: Apache-2.0
package ai.metaagentic.semantic.core.binding;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;

/**
 * Default {@link SemanticBindingSource} that reads
 * {@code META-INF/semantic/binding.json} from the classpath once using Jackson.
 *
 * <p>This is the <em>single canonical holder</em> of the binding resource path constant
 * and the <em>one and only</em> place that performs binding IO. Another source, for example one
 * that merges the bindings of several modules, implements {@link SemanticBindingSource}.
 */
public class ClasspathBindingSource implements SemanticBindingSource {

    /** Canonical classpath path for the private binding sidecar (single source of truth). */
    public static final String BINDING_RESOURCE = "META-INF/semantic/binding.json";

    private static final System.Logger LOG = System.getLogger(ClasspathBindingSource.class.getName());
    private static final ObjectMapper JSON = new ObjectMapper();

    @Override
    public SemanticBinding load() {
        return load(Thread.currentThread().getContextClassLoader());
    }

    /**
     * Overload for testing with a specific class loader.
     *
     * @param classLoader the loader to search for {@value #BINDING_RESOURCE}
     * @return the parsed binding, or {@link SemanticBinding#EMPTY} if absent
     */
    public SemanticBinding load(ClassLoader classLoader) {
        try (InputStream in = classLoader.getResourceAsStream(BINDING_RESOURCE)) {
            if (in == null) {
                LOG.log(System.Logger.Level.INFO, "No {0} on the class path; every graph will be empty", BINDING_RESOURCE);
                return SemanticBinding.EMPTY;
            }
            SemanticBinding binding = JSON.readValue(in, SemanticBinding.class);
            LOG.log(System.Logger.Level.DEBUG, "Loaded the semantic binding: {0} class(es)", binding.byFqcn().size());
            return binding;
        } catch (IOException e) {
            throw new IllegalStateException("Failed to read " + BINDING_RESOURCE, e);
        }
    }
}
