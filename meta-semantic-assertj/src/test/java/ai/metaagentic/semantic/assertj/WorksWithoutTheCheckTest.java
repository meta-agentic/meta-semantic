// SPDX-License-Identifier: Apache-2.0
package ai.metaagentic.semantic.assertj;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;
import java.io.IOException;
import java.io.StringWriter;
import java.net.URI;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.SimpleJavaFileObject;
import javax.tools.ToolProvider;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The check brings a reasoner under LGPL-3.0, so it is optional here. A project that asserts on
 * models and facts only must compile and run without it.
 */
@DisplayName("Assertions on models and facts work without the check and its reasoner")
class WorksWithoutTheCheckTest {

    private static final Pattern CHECK = Pattern.compile("meta-semantic-check|owlapi|hermit", Pattern.CASE_INSENSITIVE);
    private static final String USER = """
            import static ai.metaagentic.semantic.assertj.SemanticAssertions.assertThat;
            public class User implements Runnable {
                public void run() {
                    var facts = org.apache.jena.rdf.model.ModelFactory.createDefaultModel();
                    facts.createResource("https://example.org/a").addProperty(
                            org.apache.jena.vocabulary.RDF.type, facts.createResource("https://example.org/A"));
                    assertThat(facts).instance("https://example.org/a").isA("https://example.org/A");
                }
            }
            """;

    @Test
    void aProjectWithoutTheCheckCompilesAndRuns(@TempDir Path out) throws Exception {
        List<String> all = Arrays.asList(System.getProperty("java.class.path").split(File.pathSeparator));
        List<String> without = all.stream().filter(entry -> !CHECK.matcher(entry).find()).toList();
        assertThat(without).as("the check was on the class path, and is left out").hasSizeLessThan(all.size());

        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        StringWriter errors = new StringWriter();
        boolean compiled = compiler.getTask(errors, null, null,
                List.of("-proc:none", "-classpath", String.join(File.pathSeparator, without), "-d", out.toString()),
                null, List.of(source())).call();
        assertThat(compiled).as("compiled: %s", errors).isTrue();

        try (URLClassLoader loader = new URLClassLoader(urls(without, out), ClassLoader.getPlatformClassLoader())) {
            ((Runnable) loader.loadClass("User").getDeclaredConstructor().newInstance()).run();
        }
    }

    private static URL[] urls(List<String> entries, Path out) throws IOException {
        URL[] urls = new URL[entries.size() + 1];
        for (int i = 0; i < entries.size(); i++) {
            urls[i] = Path.of(entries.get(i)).toUri().toURL();
        }
        urls[entries.size()] = out.toUri().toURL();
        return urls;
    }

    private static JavaFileObject source() {
        return new SimpleJavaFileObject(URI.create("string:///User.java"), JavaFileObject.Kind.SOURCE) {
            @Override
            public CharSequence getCharContent(boolean ignoreEncodingErrors) {
                return USER;
            }
        };
    }
}
