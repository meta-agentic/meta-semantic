// SPDX-License-Identifier: Apache-2.0
package ai.metaagentic.semantic.processor;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.SimpleJavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.StandardLocation;
import javax.tools.ToolProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Drives the {@link TBoxProcessor} through the in-process Java compiler over sample
 * annotated sources:
 *
 * <ul>
 *   <li>(a) {@code tbox.ttl} is PURE — no Java type or field names,
 *       FQNs, or {@code owl:equivalentClass}.</li>
 *   <li>(b) {@code binding.json} is produced with correct FQCN/field/kind map.</li>
 *   <li>(c) An external URI in {@code @OntologyMapping.value()} fails compilation.</li>
 *   <li>(d) A blank {@code value()} fails compilation.</li>
 * </ul>
 */
class TBoxProcessorTest {

    private static final String PKG_INFO =
            """
            @SemanticModel(baseIri = "https://example.org/library#")
            package sample;
            import ai.metaagentic.semantic.annotation.SemanticModel;
            """;

    @Test
    void tboxIsPure_noFqnsOrEquivalentClass(@TempDir Path out) throws IOException {
        String loanSource = """
                package sample;
                import ai.metaagentic.semantic.annotation.*;

                @OntologyMapping("Loan")
                public class Loan {
                    @SemanticId
                    private String id;
                    @OntologyPropertyMapping("hasTitle")
                    private String title;
                    @OntologyPropertyMapping("lendsBook")
                    private Book book;
                }
                """;
        String bookSource = """
                package sample;
                import ai.metaagentic.semantic.annotation.*;

                @OntologyMapping("Book")
                public class Book {
                    @SemanticId
                    private String id;
                }
                """;

        DiagnosticCollector<JavaFileObject> diag = compile(out,
                src("sample.package-info", PKG_INFO),
                src("sample.Loan", loanSource),
                src("sample.Book", bookSource));

        assertTrue(noErrors(diag), "compilation should succeed: " + diag.getDiagnostics());

        String tbox = Files.readString(out.resolve("META-INF/semantic/tbox.ttl"));

        // S3 fix: assert the full angle-bracket IRIs the processor actually emits
        assertTrue(tbox.contains("@prefix owl:"), "Turtle prefixes present: " + tbox);
        assertTrue(tbox.contains("<https://example.org/library#Loan> a owl:Class ."),
                "Loan declared as owl:Class: " + tbox);
        assertTrue(tbox.contains("<https://example.org/library#Book> a owl:Class ."),
                "Book declared as owl:Class: " + tbox);
        assertTrue(tbox.contains("<https://example.org/library#hasTitle>"),
                "hasTitle property present: " + tbox);
        assertTrue(tbox.contains("<https://example.org/library#lendsBook>"),
                "lendsBook property present: " + tbox);
        assertTrue(tbox.contains("owl:ObjectProperty"),
                "lendsBook is an ObjectProperty (inferred): " + tbox);
        assertTrue(tbox.contains("owl:DatatypeProperty"),
                "hasTitle is a DatatypeProperty: " + tbox);

        // PURE: no Java FQNs, no Java type names, no owl:equivalentClass
        assertFalse(tbox.contains("javaType"), "tbox must not contain javaType: " + tbox);
        assertFalse(tbox.contains("javaField"), "tbox must not contain javaField: " + tbox);
        assertFalse(tbox.contains("sample.Loan"), "tbox must not contain FQCN: " + tbox);
        assertFalse(tbox.contains("equivalentClass"), "tbox must not contain owl:equivalentClass: " + tbox);
        assertFalse(tbox.contains("w3.org/ns/sosa"), "tbox must not reference external host: " + tbox);
    }

    @Test
    void bindingJsonContainsFqcnFieldKind(@TempDir Path out) throws IOException {
        String source = """
                package sample;
                import ai.metaagentic.semantic.annotation.*;

                @OntologyMapping("Loan")
                public class Loan {
                    @SemanticId
                    private String id;
                    @OntologyPropertyMapping("hasTitle")
                    private String title;
                }
                """;

        DiagnosticCollector<JavaFileObject> diag = compile(out,
                src("sample.package-info", PKG_INFO),
                src("sample.Loan", source));

        assertTrue(noErrors(diag), "compilation should succeed: " + diag.getDiagnostics());

        // AC (b): binding.json produced with FQCN + field + kind
        Path binding = out.resolve("META-INF/semantic/binding.json");
        assertTrue(Files.exists(binding), "binding.json must be written");
        String json = Files.readString(binding);
        assertTrue(json.contains("sample.Loan"), "binding must contain FQCN: " + json);
        assertTrue(json.contains("\"hasTitle\""), "binding must contain property name: " + json);
        assertTrue(json.contains("\"DATATYPE\""), "binding must contain kind: " + json);
        assertTrue(json.contains("\"idField\""), "binding must record id field: " + json);
    }

    @Test
    void externalUriInValueFailsCompilation(@TempDir Path out) {
        // AC (c): external URI must fail compilation
        String source = """
                package sample;
                import ai.metaagentic.semantic.annotation.*;

                @OntologyMapping("http://www.w3.org/ns/sosa/Observation")
                public class BadMapping {
                }
                """;

        DiagnosticCollector<JavaFileObject> diag = compile(out,
                src("sample.package-info", PKG_INFO),
                src("sample.BadMapping", source));

        assertFalse(noErrors(diag), "external URI in value() must fail compilation");
        assertTrue(
                diag.getDiagnostics().stream()
                        .filter(d -> d.getKind() == Diagnostic.Kind.ERROR)
                        .anyMatch(d -> d.getMessage(null).contains("local concept name")),
                "error message should explain the reason: "
                        + diag.getDiagnostics().stream()
                              .filter(d -> d.getKind() == Diagnostic.Kind.ERROR)
                              .map(d -> d.getMessage(null)).toList());
    }

    @Test
    void blankValueFailsCompilation(@TempDir Path out) {
        // AC (d): blank value must fail compilation
        String source = """
                package sample;
                import ai.metaagentic.semantic.annotation.*;

                @OntologyMapping("")
                public class Incomplete {
                }
                """;

        DiagnosticCollector<JavaFileObject> diag = compile(out,
                src("sample.package-info", PKG_INFO),
                src("sample.Incomplete", source));

        assertFalse(noErrors(diag), "blank value() must fail compilation");
        assertFalse(Files.exists(out.resolve("META-INF/semantic/tbox.ttl")),
                "no tbox.ttl should be emitted for an invalid mapping");
    }

    @Test
    void semanticUnitRecordedInBinding(@TempDir Path out) throws IOException {
        String source = """
                package sample;
                import ai.metaagentic.semantic.annotation.*;

                @OntologyMapping("Loan")
                public class Loan {
                    @SemanticId
                    private String id;
                    @OntologyPropertyMapping("hasWeight")
                    @SemanticUnit("KiloGM")
                    private double weight;
                }
                """;

        DiagnosticCollector<JavaFileObject> diag = compile(out,
                src("sample.package-info", PKG_INFO),
                src("sample.Loan", source));

        assertTrue(noErrors(diag), "compilation should succeed: " + diag.getDiagnostics());
        String json = Files.readString(out.resolve("META-INF/semantic/binding.json"));
        assertTrue(json.contains("\"KiloGM\""), "binding must record SemanticUnit value: " + json);
    }

    // ── @SemanticModel.baseIri validation ───────────────────────────────────

    @Test
    void anyHttpHostIsTheUsersAndANonHttpBaseIriFails(@TempDir Path out) throws IOException {
        // The address is the user's: any absolute http or https IRI is accepted.
        String own = """
                @SemanticModel(baseIri = "https://data.example.com/terms/")
                package sample;
                import ai.metaagentic.semantic.annotation.SemanticModel;
                """;
        String mapped = """
                package sample;
                import ai.metaagentic.semantic.annotation.*;

                @OntologyMapping("Loan")
                public class Loan {
                }
                """;
        Files.createDirectories(out.resolve("own"));
        DiagnosticCollector<JavaFileObject> ok = compile(out.resolve("own"),
                src("sample.package-info", own), src("sample.Loan", mapped));
        assertTrue(noErrors(ok), "a base IRI on the user's own host compiles: " + ok.getDiagnostics());

        String pkgInfo = """
                @SemanticModel(baseIri = "urn:example:library#")
                package sample;
                import ai.metaagentic.semantic.annotation.SemanticModel;
                """;
        String source = """
                package sample;
                import ai.metaagentic.semantic.annotation.*;

                @OntologyMapping("Loan")
                public class Loan {
                }
                """;

        DiagnosticCollector<JavaFileObject> diag = compile(out,
                src("sample.package-info", pkgInfo),
                src("sample.Loan", source));

        assertFalse(noErrors(diag), "a base IRI that is not absolute http or https must fail compilation");
        assertTrue(
                diag.getDiagnostics().stream()
                        .filter(d -> d.getKind() == Diagnostic.Kind.ERROR)
                        .anyMatch(d -> d.getMessage(null).contains("absolute http or https")),
                "error should say what an accepted base IRI is: "
                        + diag.getDiagnostics().stream()
                              .filter(d -> d.getKind() == Diagnostic.Kind.ERROR)
                              .map(d -> d.getMessage(null)).toList());
    }

    @Test
    void baseIriWithoutTrailingSeparatorFailsCompilation(@TempDir Path out) {
        // baseIri must end with '#' or '/'
        String pkgInfo = """
                @SemanticModel(baseIri = "https://example.org/library")
                package sample;
                import ai.metaagentic.semantic.annotation.SemanticModel;
                """;
        String source = """
                package sample;
                import ai.metaagentic.semantic.annotation.*;

                @OntologyMapping("Loan")
                public class Loan {
                }
                """;

        DiagnosticCollector<JavaFileObject> diag = compile(out,
                src("sample.package-info", pkgInfo),
                src("sample.Loan", source));

        assertFalse(noErrors(diag), "baseIri without '#' or '/' must fail compilation");
        assertTrue(
                diag.getDiagnostics().stream()
                        .filter(d -> d.getKind() == Diagnostic.Kind.ERROR)
                        .anyMatch(d -> d.getMessage(null).contains("#") || d.getMessage(null).contains("/")),
                "error should mention the separator requirement: "
                        + diag.getDiagnostics().stream()
                              .filter(d -> d.getKind() == Diagnostic.Kind.ERROR)
                              .map(d -> d.getMessage(null)).toList());
    }

    @Test
    void multipleSemanticModelPackagesProduceSeparateBaseIris(@TempDir Path out) throws IOException {
        // Two sub-packages, each with its own @SemanticModel: both resolve independently
        String pkgA = """
                @SemanticModel(baseIri = "https://example.org/library#")
                package sampleA;
                import ai.metaagentic.semantic.annotation.SemanticModel;
                """;
        String pkgB = """
                @SemanticModel(baseIri = "https://example.org/catalogue/")
                package sampleB;
                import ai.metaagentic.semantic.annotation.SemanticModel;
                """;
        String classA = """
                package sampleA;
                import ai.metaagentic.semantic.annotation.*;

                @OntologyMapping("ConceptA")
                public class ConceptA {
                    @SemanticId
                    private String id;
                }
                """;
        String classB = """
                package sampleB;
                import ai.metaagentic.semantic.annotation.*;

                @OntologyMapping("ConceptB")
                public class ConceptB {
                    @SemanticId
                    private String id;
                }
                """;

        DiagnosticCollector<JavaFileObject> diag = compile(out,
                src("sampleA.package-info", pkgA),
                src("sampleB.package-info", pkgB),
                src("sampleA.ConceptA", classA),
                src("sampleB.ConceptB", classB));

        assertTrue(noErrors(diag), "multi-package compilation should succeed: " + diag.getDiagnostics());

        String json = Files.readString(out.resolve("META-INF/semantic/binding.json"));
        // Both classes must appear with their distinct per-class baseIris
        assertTrue(json.contains("sampleA.ConceptA"), "ConceptA FQCN in binding: " + json);
        assertTrue(json.contains("sampleB.ConceptB"), "ConceptB FQCN in binding: " + json);
        assertTrue(json.contains("https://example.org/library#"),
                "core# baseIri in binding: " + json);
        assertTrue(json.contains("https://example.org/catalogue/"),
                "ext/ baseIri in binding: " + json);

        String tbox = Files.readString(out.resolve("META-INF/semantic/tbox.ttl"));
        assertTrue(tbox.contains("<https://example.org/library#ConceptA>"),
                "ConceptA IRI in tbox: " + tbox);
        assertTrue(tbox.contains("<https://example.org/catalogue/ConceptB>"),
                "ConceptB IRI in tbox: " + tbox);
    }

    @Test
    void missingSemanticModelFailsCompilation(@TempDir Path out) {
        // No package-info.java → no @SemanticModel → compile error
        String source = """
                package sample;
                import ai.metaagentic.semantic.annotation.*;

                @OntologyMapping("Loan")
                public class Loan {
                }
                """;

        DiagnosticCollector<JavaFileObject> diag = compile(out,
                src("sample.Loan", source));

        assertFalse(noErrors(diag), "missing @SemanticModel must fail compilation");
        assertTrue(
                diag.getDiagnostics().stream()
                        .filter(d -> d.getKind() == Diagnostic.Kind.ERROR)
                        .anyMatch(d -> d.getMessage(null).contains("SemanticModel")),
                "error should mention SemanticModel: "
                        + diag.getDiagnostics().stream()
                              .filter(d -> d.getKind() == Diagnostic.Kind.ERROR)
                              .map(d -> d.getMessage(null)).toList());
    }

    // ── Compiler harness ────────────────────────────────────────────────────

    @Test
    void theDataLocatorPropertyIsDeclaredUnderEachTypesOwnBaseIri(@TempDir Path out) throws IOException {
        DiagnosticCollector<JavaFileObject> diag = compile(out,
                src("lib.package-info", """
                        @SemanticModel(baseIri = "https://example.org/library#")
                        package lib;
                        import ai.metaagentic.semantic.annotation.SemanticModel;
                        """),
                src("lib.Scan", """
                        package lib;
                        import ai.metaagentic.semantic.annotation.*;
                        @OntologyMapping("Scan")
                        public record Scan(@DataLocator @OntologyPropertyMapping("hasPages") String location) { }
                        """),
                src("archive.package-info", """
                        @SemanticModel(baseIri = "https://archive.example.net/terms/")
                        package archive;
                        import ai.metaagentic.semantic.annotation.SemanticModel;
                        """),
                src("archive.Recording", """
                        package archive;
                        import ai.metaagentic.semantic.annotation.*;
                        @OntologyMapping("Recording")
                        public record Recording(@DataLocator @OntologyPropertyMapping("hasAudio") String location) { }
                        """));

        assertTrue(noErrors(diag), "compilation should succeed: " + diag.getDiagnostics());
        String tbox = Files.readString(out.resolve("META-INF/semantic/tbox.ttl"));
        assertTrue(tbox.contains("<https://example.org/library#hasDataLocator> a owl:DatatypeProperty"), tbox);
        assertTrue(tbox.contains("<https://archive.example.net/terms/hasDataLocator> a owl:DatatypeProperty"), tbox);
        assertFalse(tbox.contains("@prefix core:"), "no prefix of anybody else's: " + tbox);
    }

    @SafeVarargs
    private static DiagnosticCollector<JavaFileObject> compile(
            Path out, SimpleJavaFileObject... sources) {
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        DiagnosticCollector<JavaFileObject> diagnostics = new DiagnosticCollector<>();
        try (StandardJavaFileManager fm = compiler.getStandardFileManager(diagnostics, null, null)) {
            fm.setLocationFromPaths(StandardLocation.CLASS_OUTPUT, List.of(out));
            JavaCompiler.CompilationTask task = compiler.getTask(
                    null, fm, diagnostics,
                    List.of("-classpath", System.getProperty("java.class.path")),
                    null,
                    List.of(sources));
            task.setProcessors(List.of(new TBoxProcessor()));
            task.call();
            return diagnostics;
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static boolean noErrors(DiagnosticCollector<JavaFileObject> diagnostics) {
        return diagnostics.getDiagnostics().stream()
                .noneMatch(d -> d.getKind() == Diagnostic.Kind.ERROR);
    }

    private static SimpleJavaFileObject src(String className, String code) {
        return new StringSource(className, code);
    }

    private static final class StringSource extends SimpleJavaFileObject {
        private final String code;

        StringSource(String className, String code) {
            super(URI.create("string:///" + className.replace('.', '/') + Kind.SOURCE.extension),
                    Kind.SOURCE);
            this.code = code;
        }

        @Override
        public CharSequence getCharContent(boolean ignoreEncodingErrors) {
            return code;
        }
    }
}
