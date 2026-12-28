// SPDX-License-Identifier: Apache-2.0
package ai.metaagentic.semantic.processor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.lang.reflect.Method;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.SimpleJavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.StandardLocation;
import javax.tools.ToolProvider;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * One processor test per {@link EmissionRule}, each with one input, and
 * the guard that fails while a rule has no test: a test for rule {@code X} is the method
 * {@code rule_X}.
 */
@DisplayName("TBox emission rules — one case per rule")
class EmissionRuleTest {

    private static final String CORE = "https://example.org/library#";
    private static final String XSD = "http://www.w3.org/2001/XMLSchema#";
    private static final String PKG_INFO = """
            @SemanticModel(baseIri = "https://example.org/library#")
            package sample;
            import ai.metaagentic.semantic.annotation.SemanticModel;
            """;

    @Test
    @DisplayName("guard: every emission rule has its test")
    void everyRuleHasATest() {
        Set<String> tested = Arrays.stream(EmissionRuleTest.class.getDeclaredMethods())
                .map(Method::getName).filter(n -> n.startsWith("rule_"))
                .map(n -> n.substring("rule_".length())).collect(Collectors.toSet());
        List<String> untested = Arrays.stream(EmissionRule.values()).map(Enum::name)
                .filter(r -> !tested.contains(r)).toList();
        assertTrue(untested.isEmpty(), "emission rules without a rule_<NAME> test: " + untested);
        Set<String> known = Arrays.stream(EmissionRule.values()).map(Enum::name).collect(Collectors.toSet());
        assertTrue(known.containsAll(tested), "rule_ tests naming no rule: " + tested);
    }

    @Test
    void rule_CLASS_DECLARATION(@TempDir Path out) throws IOException {
        Result r = compile(out, "sample.A", """
                package sample;
                @ai.metaagentic.semantic.annotation.OntologyMapping("Alpha")
                public record A(String x) { }
                """);
        assertTrue(r.tbox().contains("<" + CORE + "Alpha> a owl:Class ."), r.tbox());
    }

    @Test
    void rule_UNION_DOMAIN(@TempDir Path out) throws IOException {
        Result r = compile(out, "sample.Holder", """
                package sample;
                import ai.metaagentic.semantic.annotation.*;
                public final class Holder {
                    @OntologyMapping("A") public record A(@OntologyPropertyMapping("hasName") String name) { }
                    @OntologyMapping("B") public record B(@OntologyPropertyMapping("hasName") String name) { }
                    @OntologyMapping("C") public record C(@OntologyPropertyMapping("hasCode") String code) { }
                }
                """);
        assertTrue(r.tbox().contains("<" + CORE + "hasName> a owl:DatatypeProperty ;\n"
                + "    rdfs:domain [ a owl:Class ; owl:unionOf ( <" + CORE + "A> <" + CORE + "B> ) ] ;"), r.tbox());
        assertTrue(r.tbox().contains("<" + CORE + "hasCode> a owl:DatatypeProperty ;\n"
                + "    rdfs:domain <" + CORE + "C> ;"), r.tbox());
        assertEquals(2, count(r.tbox(), "rdfs:domain"), "one domain per property: " + r.tbox());
    }

    @Test
    void rule_SUBCLASS_OF_MAPPED_SUPERTYPE(@TempDir Path out) throws IOException {
        Result r = compile(out, "sample.Mode", """
                package sample;
                import ai.metaagentic.semantic.annotation.*;
                @OntologyMapping("Mode")
                public sealed interface Mode {
                    interface Unmapped extends Mode { }
                    @OntologyMapping("KnownMode") record Known(String m) implements Unmapped { }
                    @OntologyMapping("UnknownMode") record Unknown(String why) implements Mode { }
                }
                """);
        assertTrue(r.tbox().contains("<" + CORE + "KnownMode> rdfs:subClassOf <" + CORE + "Mode> ."),
                "through an unmapped intermediate: " + r.tbox());
        assertTrue(r.tbox().contains("<" + CORE + "UnknownMode> rdfs:subClassOf <" + CORE + "Mode> ."), r.tbox());
    }

    @Test
    void rule_DISJOINT_SEALED_SUBTYPES(@TempDir Path out) throws IOException {
        Result r = compile(out, "sample.Condition", """
                package sample;
                import ai.metaagentic.semantic.annotation.*;
                @OntologyMapping("Condition")
                public sealed interface Condition {
                    @OntologyMapping("Good") record Good() implements Condition { }
                    @OntologyMapping("Damaged") record Damaged(String why) implements Condition { }
                }
                """);
        assertTrue(r.tbox().contains("[] a owl:AllDisjointClasses ; owl:members ( <" + CORE
                + "Damaged> <" + CORE + "Good> ) ."), r.tbox());

        Result clash = compile(out.resolve("clash"), "sample.Condition", """
                package sample;
                import ai.metaagentic.semantic.annotation.*;
                @OntologyMapping("Condition")
                public sealed interface Condition {
                    @OntologyMapping("Same") record One() implements Condition { }
                    @OntologyMapping("Same") record Two() implements Condition { }
                }
                """);
        assertTrue(clash.hasError("both map to"), "two permitted subtypes, one concept: " + clash.errors());

        Result related = compile(out.resolve("related"), "sample.S", """
                package sample;
                import ai.metaagentic.semantic.annotation.*;
                @OntologyMapping("S")
                public sealed interface S permits S.A, S.B {
                    @OntologyMapping("SA") non-sealed class A implements S { }
                    @OntologyMapping("SB") final class B extends A implements S { }
                }
                """);
        assertFalse(related.tbox().contains("AllDisjointClasses"),
                "B extends A: they share instances, no disjointness: " + related.tbox());
        assertTrue(related.tbox().contains("<" + CORE + "SB> rdfs:subClassOf <" + CORE + "SA> ."), related.tbox());
    }

    @Test
    void rule_OBJECT_RANGE(@TempDir Path out) throws IOException {
        Result r = compile(out, "sample.Holder", """
                package sample;
                import ai.metaagentic.semantic.annotation.*;
                import java.util.*;
                public final class Holder {
                    @OntologyMapping("Node") public record Node(
                            @OntologyPropertyMapping("hasChild") List<Node> children,
                            @OntologyPropertyMapping(value = "hasTag", kind = OntologyPropertyMapping.Kind.OBJECT)
                                    Optional<Tag> tag) { }
                    @OntologyMapping("Tag") public record Tag(String t) { }
                }
                """);
        assertTrue(r.tbox().contains("rdfs:domain <" + CORE + "Node> ;\n    rdfs:range <" + CORE + "Node> ."), r.tbox());
        assertTrue(r.tbox().contains("<" + CORE + "hasTag> a owl:ObjectProperty ;\n    rdfs:domain <" + CORE
                + "Node> ;\n    rdfs:range <" + CORE + "Tag> ."), "Optional unwrapped: " + r.tbox());

        Result generic = compile(out.resolve("generic"), "sample.Holder", """
                package sample;
                import ai.metaagentic.semantic.annotation.*;
                import java.util.List;
                public final class Holder {
                    @OntologyMapping("Shape") public interface Shape { }
                    @OntologyMapping("Drawing") public record Drawing<T extends Comparable<T> & Shape>(
                            @OntologyPropertyMapping("hasMain") T main,
                            @OntologyPropertyMapping("hasPart") List<? extends Shape> parts) { }
                }
                """);
        assertTrue(generic.errors().isEmpty(), "bounds resolve: " + generic.errors());
        assertEquals(2, count(generic.tbox(), "rdfs:range <" + CORE + "Shape> ."), generic.tbox());

        Result unmapped = compile(out.resolve("unmapped"), "sample.Holder", """
                package sample;
                import ai.metaagentic.semantic.annotation.*;
                @OntologyMapping("Holder")
                public record Holder(
                        @OntologyPropertyMapping(value = "pins", kind = OntologyPropertyMapping.Kind.OBJECT)
                        java.util.UUID baseline) { }
                """);
        assertTrue(unmapped.hasError("must hold an @OntologyMapping type"), unmapped.errors().toString());
    }

    @Test
    void rule_DATATYPE_RANGE(@TempDir Path out) throws IOException {
        Result r = compile(out, "sample.Holder", """
                package sample;
                import ai.metaagentic.semantic.annotation.*;
                public final class Holder {
                    @OntologyMapping("A") public record A(
                            @OntologyPropertyMapping("at") java.time.Instant at,
                            @OntologyPropertyMapping("flag") boolean flag,
                            @OntologyPropertyMapping("ref") java.util.UUID ref,
                            @OntologyPropertyMapping("mixed") long mixed) { }
                    @OntologyMapping("B") public record B(@OntologyPropertyMapping("mixed") String mixed,
                            @OntologyPropertyMapping("shelfNumber") ShelfNumber shelfNumber,
                            @OntologyPropertyMapping("tags") Tags tags,
                            @OntologyPropertyMapping("node") Mapped node) { }
                    public record ShelfNumber(int value) { }
                    public record Tags(java.util.List<Integer> values) { }
                    @OntologyMapping("Mapped") public record Mapped(@SemanticId int id) { }
                }
                """);
        assertTrue(r.tbox().contains("rdfs:range <" + XSD + "dateTime> ."), r.tbox());
        assertTrue(r.tbox().contains("rdfs:range <" + XSD + "boolean> ."), r.tbox());
        assertTrue(r.tbox().contains("<" + CORE + "ref> a owl:DatatypeProperty ;\n    rdfs:domain <" + CORE
                + "A> ;\n    rdfs:range <" + XSD + "string> ."), "what the ABox writes for a UUID: " + r.tbox());
        assertTrue(r.tbox().contains("rdfs:range [ a rdfs:Datatype ; owl:unionOf ( <" + XSD + "long> <" + XSD
                + "string> ) ] ."), r.tbox());
        assertTrue(r.binding().contains("\"datatype\": \"" + XSD + "dateTime\""), r.binding());
        assertTrue(r.tbox().contains("<" + CORE + "shelfNumber> a owl:DatatypeProperty ;\n    rdfs:domain <" + CORE
                + "B> ;\n    rdfs:range <" + XSD + "int> ."), "a one-component value record is its component: " + r.tbox());
        assertTrue(r.tbox().contains("<" + CORE + "tags> a owl:DatatypeProperty ;\n    rdfs:domain <" + CORE
                + "B> ;\n    rdfs:range <" + XSD + "string> ."), "a wrapper of a container stays a value: " + r.tbox());
        assertTrue(r.tbox().contains("<" + CORE + "node> a owl:ObjectProperty ;\n    rdfs:domain <" + CORE
                + "B> ;\n    rdfs:range <" + CORE + "Mapped> ."), "a mapped one-component record stays a concept: " + r.tbox());
    }

    @Test
    void rule_ENUM_INDIVIDUALS(@TempDir Path out) throws IOException {
        Result r = compile(out, "sample.LoanState", """
                package sample;
                @ai.metaagentic.semantic.annotation.OntologyMapping("LoanState")
                public enum LoanState { OPEN, RETURNED }
                """);
        String open = "<" + CORE + "LoanState_OPEN>";
        String returned = "<" + CORE + "LoanState_RETURNED>";
        assertTrue(r.tbox().contains("<" + CORE + "LoanState> rdfs:subClassOf [ a owl:Class ; owl:oneOf ( "
                + open + " " + returned + " ) ] ."), r.tbox());
        assertTrue(r.tbox().contains(open + " a owl:NamedIndividual , <" + CORE + "LoanState> ."), r.tbox());
        assertTrue(r.tbox().contains("[] a owl:AllDifferent ; owl:distinctMembers ( " + open + " " + returned
                + " ) ."), r.tbox());
        assertTrue(r.binding().contains("\"OPEN\": \"LoanState_OPEN\""), r.binding());
    }

    @Test
    void rule_KIND_CONFLICT_ERROR(@TempDir Path out) throws IOException {
        Result r = compile(out, "sample.Holder", """
                package sample;
                import ai.metaagentic.semantic.annotation.*;
                public final class Holder {
                    @OntologyMapping("A") public record A(@OntologyPropertyMapping("rel") B b) { }
                    @OntologyMapping("B") public record B(@OntologyPropertyMapping("rel") String s) { }
                }
                """);
        assertTrue(r.hasError("one property IRI has one kind"), r.errors().toString());
        assertFalse(Files.exists(out.resolve("META-INF/semantic/tbox.ttl")), "no TBox after an error");
    }

    @Test
    void rule_LOCAL_NAME_ONLY(@TempDir Path out) throws IOException {
        Result r = compile(out, "sample.A", """
                package sample;
                import ai.metaagentic.semantic.annotation.*;
                @OntologyMapping("A")
                public record A(@OntologyPropertyMapping("x> <http://evil.example/p") String x,
                                @OntologyPropertyMapping("http://qudt.org/schema/qudt/value") String y) { }
                """);
        assertEquals(2, r.errors().stream().filter(e -> e.contains("not a plain local name")).count(),
                r.errors().toString());

        Result clean = compile(out.resolve("clean"), "sample.A", """
                package sample;
                import ai.metaagentic.semantic.annotation.*;
                @OntologyMapping("A")
                public record A(@OntologyPropertyMapping("hasX") String x) { }
                """);
        assertFalse(clean.tbox().contains("sample."), "no Java name in the TBox: " + clean.tbox());

        Result unicode = compile(out.resolve("unicode"), "sample.Farbe", """
                package sample;
                @ai.metaagentic.semantic.annotation.OntologyMapping("Farbe")
                public enum Farbe { GRÜN, ROT }
                """);
        assertTrue(unicode.errors().isEmpty(), unicode.errors().toString());
        assertTrue(unicode.tbox().contains("<" + CORE + "Farbe_GRÜN>"), unicode.tbox());

        Result badBase = compile(out.resolve("badbase"), """
                @SemanticModel(baseIri = "https://example.org/lib rary#")
                package sample;
                import ai.metaagentic.semantic.annotation.SemanticModel;
                """, "sample.A", """
                package sample;
                @ai.metaagentic.semantic.annotation.OntologyMapping("A")
                public record A(String x) { }
                """);
        assertTrue(badBase.hasError("character an IRI cannot"), badBase.errors().toString());
        List<String> iris = new ArrayList<>();
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("<([^>]+)>").matcher(clean.tbox());
        while (m.find()) {
            iris.add(m.group(1));
        }
        assertTrue(iris.stream().allMatch(i -> i.startsWith("https://example.org/")
                || i.startsWith("http://www.w3.org/")), "only the model's own and W3C IRIs: " + iris);
    }

    @Test
    void rule_BINARY_NAME_BINDING(@TempDir Path out) throws IOException {
        Result r = compile(out, "sample.Outer", """
                package sample;
                public final class Outer {
                    @ai.metaagentic.semantic.annotation.OntologyMapping("Inner") public record Inner(String x) { }
                }
                """);
        assertTrue(r.binding().contains("\"java\": \"sample.Outer$Inner\""), r.binding());
    }

    @Test
    void rule_COMPOSITE_ID_BINDING(@TempDir Path out) throws IOException {
        Result r = compile(out, "sample.Definition", """
                package sample;
                import ai.metaagentic.semantic.annotation.*;
                @OntologyMapping("Definition")
                public record Definition(@SemanticId String type, String name, @SemanticId String version) { }
                """);
        assertTrue(r.binding().contains("\"idFields\": [\"type\", \"version\"]"), r.binding());
        assertFalse(r.binding().contains("\"idField\":"), r.binding());

        Result single = compile(out.resolve("single"), "sample.Node", """
                package sample;
                import ai.metaagentic.semantic.annotation.*;
                @OntologyMapping("Node")
                public record Node(@SemanticId String code, String name) { }
                """);
        assertTrue(single.binding().contains("\"idField\": \"code\""), single.binding());
        assertFalse(single.binding().contains("\"idFields\""), single.binding());
    }

    @Test
    void rule_EMBEDDED_PART_BINDING(@TempDir Path out) throws IOException {
        Result r = compile(out, "sample.Owner", """
                package sample;
                import ai.metaagentic.semantic.annotation.*;
                @OntologyMapping("Owner")
                public record Owner(@SemanticId String id,
                        @OntologyPropertyMapping(value = "hasPart", kind = OntologyPropertyMapping.Kind.OBJECT,
                                embedded = true) Part part,
                        @OntologyPropertyMapping(value = "seeAlso", kind = OntologyPropertyMapping.Kind.OBJECT)
                                Part other) {
                    @OntologyMapping("Part") public record Part(@SemanticId String id) { }
                }
                """);
        assertEquals(1, r.binding().split("\"embedded\": true", -1).length - 1, r.binding());
        assertTrue(r.binding().contains("\"property\": \"hasPart\",\n          \"kind\": \"OBJECT\",\n"
                + "          \"embedded\": true"), r.binding());

        Result literal = compile(out.resolve("literal"), "sample.Bad", """
                package sample;
                import ai.metaagentic.semantic.annotation.*;
                @OntologyMapping("Bad")
                public record Bad(@OntologyPropertyMapping(value = "hasLabel", embedded = true) String label) { }
                """);
        assertTrue(literal.errors().stream().anyMatch(e -> e.contains("is embedded but is not an object property")),
                literal.errors().toString());
    }

    @Test
    void rule_DATA_LOCATOR_DECLARATION(@TempDir Path out) throws IOException {
        Result r = compile(out, "sample.Scan", """
                package sample;
                import ai.metaagentic.semantic.annotation.*;
                @OntologyMapping("Scan")
                public record Scan(@DataLocator @OntologyPropertyMapping("hasPages") String location) { }
                """);
        assertTrue(r.tbox().contains("<" + CORE + "hasDataLocator> a owl:DatatypeProperty ;\n    rdfs:range <"
                + XSD + "string> ."), r.tbox());
    }

    // ── Harness ─────────────────────────────────────────────────────────────

    private record Result(Path out, List<String> errors) {
        String tbox() throws IOException {
            return Files.readString(out.resolve("META-INF/semantic/tbox.ttl"));
        }

        String binding() throws IOException {
            return Files.readString(out.resolve("META-INF/semantic/binding.json"));
        }

        boolean hasError(String fragment) {
            return errors.stream().anyMatch(e -> e.contains(fragment));
        }
    }

    private static long count(String text, String needle) {
        return text.split(java.util.regex.Pattern.quote(needle), -1).length - 1L;
    }

    private static Result compile(Path out, String className, String code) throws IOException {
        return compile(out, PKG_INFO, className, code);
    }

    private static Result compile(Path out, String packageInfo, String className, String code) throws IOException {
        Files.createDirectories(out);
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        DiagnosticCollector<JavaFileObject> diagnostics = new DiagnosticCollector<>();
        try (StandardJavaFileManager fm = compiler.getStandardFileManager(diagnostics, null, null)) {
            fm.setLocationFromPaths(StandardLocation.CLASS_OUTPUT, List.of(out));
            JavaCompiler.CompilationTask task = compiler.getTask(null, fm, diagnostics,
                    List.of("-classpath", System.getProperty("java.class.path")), null,
                    List.of(new StringSource("sample.package-info", packageInfo), new StringSource(className, code)));
            task.setProcessors(List.of(new TBoxProcessor()));
            task.call();
        }
        List<String> errors = diagnostics.getDiagnostics().stream()
                .filter(d -> d.getKind() == Diagnostic.Kind.ERROR)
                .map(d -> d.getMessage(null)).toList();
        return new Result(out, errors);
    }

    private static final class StringSource extends SimpleJavaFileObject {
        private final String code;

        StringSource(String className, String code) {
            super(URI.create("string:///" + className.replace('.', '/') + Kind.SOURCE.extension), Kind.SOURCE);
            this.code = code;
        }

        @Override
        public CharSequence getCharContent(boolean ignoreEncodingErrors) {
            return code;
        }
    }
}
