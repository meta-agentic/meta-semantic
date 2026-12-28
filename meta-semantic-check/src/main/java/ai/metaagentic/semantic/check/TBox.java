// SPDX-License-Identifier: Apache-2.0
package ai.metaagentic.semantic.check;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * One model to check: the TBox the processor wrote, in Turtle, and optionally its binding
 * and the classes it maps, under a name that findings use to say where they come from.
 *
 * <p>Without a binding the reasoner still checks the model; the checks that compare it with
 * the Java types (a subtype the model does not entail, an enum with too few individuals, a
 * binding name the runtime cannot find) need the binding and a class loader that sees the
 * mapped types.
 *
 * @param name    how findings name this model, e.g. a module or a jar
 * @param turtle  the TBox text
 * @param binding the binding text, or {@code null}
 * @param classes a loader that sees the mapped types, or {@code null}
 */
public record TBox(String name, String turtle, String binding, ClassLoader classes) {

    /** Where the processor writes the TBox. */
    public static final String TBOX_RESOURCE = "META-INF/semantic/tbox.ttl";

    /** Where the processor writes the binding. */
    public static final String BINDING_RESOURCE = "META-INF/semantic/binding.json";

    public TBox {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(turtle, "turtle");
        if (name.isBlank()) {
            throw new IllegalArgumentException("a model needs a name, for its findings");
        }
    }

    /** A model from its Turtle alone. */
    public static TBox of(String name, String turtle) {
        return new TBox(name, turtle, null, null);
    }

    /** This model with its binding and a loader for the types it maps. */
    public TBox withBinding(String binding, ClassLoader classes) {
        return new TBox(name, turtle, Objects.requireNonNull(binding, "binding"),
                Objects.requireNonNull(classes, "classes"));
    }

    /**
     * The model in a class-output directory, e.g. {@code target/classes}, with its binding if
     * there is one. The mapped types are loaded from that directory.
     */
    public static TBox fromDirectory(String name, Path classesDir) {
        Path tbox = classesDir.resolve(TBOX_RESOURCE);
        Path binding = classesDir.resolve(BINDING_RESOURCE);
        try {
            String turtle = Files.readString(tbox, StandardCharsets.UTF_8);
            if (!Files.exists(binding)) {
                return of(name, turtle);
            }
            ClassLoader loader = new java.net.URLClassLoader(new URL[] {classesDir.toUri().toURL()},
                    Thread.currentThread().getContextClassLoader());
            return new TBox(name, turtle, Files.readString(binding, StandardCharsets.UTF_8), loader);
        } catch (IOException e) {
            throw new UncheckedIOException("cannot read the model in " + classesDir, e);
        }
    }

    /**
     * Every model {@code loader} sees, one per {@value #TBOX_RESOURCE}, each with the binding
     * next to it. A model is named after the jar or directory it was found in.
     */
    public static List<TBox> fromClasspath(ClassLoader loader) {
        List<TBox> out = new ArrayList<>();
        try {
            for (URL url : Collections.list(loader.getResources(TBOX_RESOURCE))) {
                String external = url.toExternalForm();
                String root = external.substring(0, external.length() - TBOX_RESOURCE.length());
                Optional<String> binding = readOptional(root + BINDING_RESOURCE);
                out.add(new TBox(nameOf(root), read(url), binding.orElse(null),
                        binding.isPresent() ? loader : null));
            }
        } catch (IOException e) {
            throw new UncheckedIOException("cannot list " + TBOX_RESOURCE, e);
        }
        return List.copyOf(out);
    }

    /** {@code jar:file:/x/lib-1.0.jar!/} gives {@code lib-1.0.jar}; a directory, its path. */
    static String nameOf(String root) {
        String r = root.endsWith("!/") ? root.substring(0, root.length() - 2) : root;
        if (r.startsWith("jar:")) {
            return r.substring(r.lastIndexOf('/') + 1);
        }
        r = r.endsWith("/") ? r.substring(0, r.length() - 1) : r;
        return r.startsWith("file:") ? r.substring("file:".length()) : r;
    }

    private static String read(URL url) throws IOException {
        try (InputStream in = url.openStream()) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static Optional<String> readOptional(String url) {
        try {
            return Optional.of(read(new URL(url)));
        } catch (IOException e) {
            return Optional.empty();
        }
    }
}
