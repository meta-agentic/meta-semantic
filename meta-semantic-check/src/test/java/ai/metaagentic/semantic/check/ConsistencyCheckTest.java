// SPDX-License-Identifier: Apache-2.0
package ai.metaagentic.semantic.check;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ai.metaagentic.semantic.check.Violation.Kind;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

@DisplayName("Consistency check")
class ConsistencyCheckTest {

    private static final String PREFIXES = """
            @prefix owl:  <http://www.w3.org/2002/07/owl#> .
            @prefix rdfs: <http://www.w3.org/2000/01/rdf-schema#> .
            @prefix xsd:  <http://www.w3.org/2001/XMLSchema#> .
            @prefix lib:  <https://example.org/library#> .
            @prefix mus:  <https://example.com/museum/> .
            """;

    private static final String LIB = "https://example.org/library#";

    /** A sound model under another base IRI, ending in a slash, checked beside every fixture. */
    private static final TBox MUSEUM = TBox.of("museum", PREFIXES + """
            mus:Exhibit a owl:Class .
            mus:Painting a owl:Class ; rdfs:subClassOf mus:Exhibit .
            mus:paintedBy a owl:DatatypeProperty ; rdfs:domain mus:Painting ; rdfs:range xsd:string .
            """);

    private static TBox model(String name, String body) {
        return TBox.of(name, PREFIXES + body);
    }

    private static String fixture(String file) throws IOException {
        try (InputStream in = ConsistencyCheckTest.class.getResourceAsStream("/fixtures/" + file)) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static String binding(String... javaAndConcept) {
        StringBuilder classes = new StringBuilder();
        for (int i = 0; i < javaAndConcept.length; i += 2) {
            classes.append(i == 0 ? "" : ",").append("{\"java\":\"").append(javaAndConcept[i])
                    .append("\",\"concept\":\"").append(javaAndConcept[i + 1])
                    .append("\",\"baseIri\":\"").append(LIB).append("\",\"properties\":[]}");
        }
        return "{\"version\":1,\"classes\":[" + classes + "]}";
    }

    // ── What it finds ─────────────────────────────────────────────────────────

    @ParameterizedTest(name = "{0} fails with {1}")
    @CsvSource(delimiter = '|', value = {
        "inconsistent.ttl           | INCONSISTENT           | the models are inconsistent together: museum, defect",
        "unsatisfiable.ttl          | UNSATISFIABLE_CLASS    | unsatisfiable class lib:OnBoth (from defect)",
        "outside-dl.ttl             | PUNNED_PROPERTY        | property lib:relatedTo is both an object and a datatype property (from defect)",
        "unsatisfiable-property.ttl | UNSATISFIABLE_PROPERTY | property lib:hasNarrator can never have a value (from defect)",
    })
    @DisplayName("each deliberate defect fails the check with its own message, beside a sound model")
    void eachDefectFails(String file, Kind kind, String message) throws IOException {
        CheckReport report = ConsistencyCheck.check(MUSEUM, TBox.of("defect", fixture(file)));

        assertThat(report.passed()).isFalse();
        assertThat(report.violations()).anySatisfy(v -> {
            assertThat(v.kind()).isEqualTo(kind);
            assertThat(v.message()).isEqualTo(message);
            assertThat(v.models()).containsAnyOf("defect", "museum");
        });
    }

    @Test
    @DisplayName("an OWL 2 DL violation names the model that emits it")
    void profileViolationNamesItsModel() throws IOException {
        CheckReport report = ConsistencyCheck.check(MUSEUM, TBox.of("defect", fixture("outside-dl.ttl")));

        assertThat(report.violations()).anySatisfy(v -> {
            assertThat(v.kind()).isEqualTo(Kind.OUTSIDE_OWL2_DL);
            assertThat(v.models()).containsExactly("defect");
            assertThat(v.message()).startsWith("outside OWL 2 DL").endsWith("(from defect)");
        });
    }

    @Test
    @DisplayName("sound models under different base IRIs pass, and the report says what was inferred")
    void soundModelsPass() {
        TBox library = model("library", """
                lib:Item a owl:Class . lib:Book a owl:Class ; rdfs:subClassOf lib:Item .
                lib:lends a owl:ObjectProperty ; rdfs:domain lib:Item ; rdfs:range lib:Book .
                """);

        CheckReport report = ConsistencyCheck.check(List.of(library, MUSEUM));

        assertThat(report.violations()).isEmpty();
        assertThat(report.passed()).isTrue();
        assertThat(report.consistent()).isTrue();
        assertThat(report.models()).containsExactly("library", "museum");
        assertThat(report.subsumptions()).containsExactlyInAnyOrder("lib:Book ⊑ lib:Item", "mus:Painting ⊑ mus:Exhibit");
        assertThat(report.text()).contains("result: passed", "lib:Book ⊑ lib:Item");
        report.assertPassed();
    }

    @Test
    @DisplayName("a union domain is not read as an intersection; plain domains are")
    void severalDomains() {
        TBox union = model("union", """
                lib:Book a owl:Class . lib:Map a owl:Class .
                lib:title a owl:DatatypeProperty ; rdfs:range xsd:string ;
                    rdfs:domain [ a owl:Class ; owl:unionOf ( lib:Book lib:Map ) ] .
                """);
        TBox plain = model("plain", """
                lib:Book a owl:Class . lib:Map a owl:Class .
                lib:title a owl:DatatypeProperty ; rdfs:range xsd:string ; rdfs:domain lib:Book , lib:Map .
                """);

        TBox unionAndNamed = model("both", """
                lib:Book a owl:Class . lib:Map a owl:Class . lib:Atlas a owl:Class .
                lib:title a owl:DatatypeProperty ; rdfs:range xsd:string ;
                    rdfs:domain [ a owl:Class ; owl:unionOf ( lib:Book lib:Map ) ] , lib:Atlas .
                """);

        assertThat(ConsistencyCheck.check(union).violations()).isEmpty();
        assertThat(ConsistencyCheck.check(unionAndNamed).violations()).singleElement().satisfies(v -> {
            assertThat(v.kind()).isEqualTo(Kind.DOMAIN_INTERSECTION);
            assertThat(v.message()).contains("lib:Atlas", "ObjectUnionOf(lib:Book lib:Map)");
        });
        assertThat(ConsistencyCheck.check(plain).violations()).singleElement().satisfies(v -> {
            assertThat(v.kind()).isEqualTo(Kind.DOMAIN_INTERSECTION);
            assertThat(v.entity()).isEqualTo(LIB + "title");
            assertThat(v.message()).isEqualTo("domain of lib:title is read as the intersection of [lib:Book, lib:Map]"
                    + " (from plain)");
        });
    }

    @Test
    @DisplayName("a property without a range fails")
    void noRange() {
        CheckReport report = ConsistencyCheck.check(model("library", """
                lib:Book a owl:Class . lib:title a owl:DatatypeProperty ; rdfs:domain lib:Book .
                """));

        assertThat(report.violations()).extracting(Violation::message)
                .containsExactly("property lib:title has no range (from library)");
    }

    @Test
    @DisplayName("a property two models declare fails, unless it is a data locator or allowed")
    void sharedProperty() {
        String body = """
                lib:Book a owl:Class .
                lib:title a owl:DatatypeProperty ; rdfs:domain lib:Book ; rdfs:range xsd:string .
                lib:hasDataLocator a owl:DatatypeProperty ; rdfs:domain lib:Book ; rdfs:range xsd:string .
                """;
        List<TBox> both = List.of(model("north", body), model("south", body));

        assertThat(ConsistencyCheck.check(both).violations()).singleElement().satisfies(v -> {
            assertThat(v.kind()).isEqualTo(Kind.SHARED_PROPERTY);
            assertThat(v.models()).containsExactlyInAnyOrder("north", "south");
            assertThat(v.message()).isEqualTo(
                    "property lib:title is declared by several models; one model owns it (from north + south)");
        });
        assertThat(ConsistencyCheck.create().allowSharedProperty(LIB + "title").run(both).passed()).isTrue();
    }

    @Test
    @DisplayName("a model OWL cannot read without repairing it fails, naming the model, and nothing is reasoned on")
    void unreadableModel() {
        CheckReport report = ConsistencyCheck.check(MUSEUM, model("broken", """
                lib:Book a owl:Class . lib:p a owl:ObjectProperty ; rdfs:domain "not a class" .
                """));

        assertThat(report.violations()).singleElement().satisfies(v -> {
            assertThat(v.kind()).isEqualTo(Kind.NOT_OWL);
            assertThat(v.models()).containsExactly("broken");
            assertThat(v.message()).startsWith("model broken is not clean OWL");
        });
        assertThat(report.consistent()).isFalse();
        assertThat(report.reasoned()).isFalse();
    }

    @Test
    @DisplayName("an axiom HermiT refuses is reported as outside OWL 2 DL, and not reasoned on")
    void outsideTheProfileIsNotReasonedOn() {
        CheckReport report = ConsistencyCheck.check(model("library", """
                lib:Book a owl:Class .
                lib:partOf a owl:ObjectProperty , owl:TransitiveProperty ; rdfs:domain lib:Book ; rdfs:range lib:Book .
                lib:Book rdfs:subClassOf [ a owl:Restriction ; owl:onProperty lib:partOf ; owl:maxCardinality 1 ] .
                """));

        assertThat(report.reasoned()).isFalse();
        assertThat(report.violations()).isNotEmpty()
                .allSatisfy(v -> assertThat(v.kind()).isEqualTo(Kind.OUTSIDE_OWL2_DL));
        assertThat(report.notes()).contains("not reasoned on: the models are outside OWL 2 DL");
    }

    @Test
    @DisplayName("xsd:date and xsd:time are reasoned on as opaque datatypes and noted, not failed")
    void xsdDateAndTimeAreNoted() {
        CheckReport report = ConsistencyCheck.check(model("library", """
                lib:Book a owl:Class .
                lib:publishedOn a owl:DatatypeProperty ; rdfs:domain lib:Book ; rdfs:range xsd:date .
                lib:opensAt a owl:DatatypeProperty ; rdfs:domain lib:Book ; rdfs:range xsd:time .
                """));

        report.assertPassed();
        assertThat(report.reasoned()).isTrue();
        assertThat(report.notes()).containsExactly(
                "reasoned on as opaque datatypes, outside the OWL 2 datatype map: xsd:date, xsd:time");
    }

    @Test
    @DisplayName("an owl:imports between models is not fetched; the models are merged as given")
    void importsAreNotFollowed() {
        CheckReport report = ConsistencyCheck.check(
                model("base", "<https://example.org/library/base> a owl:Ontology . lib:Item a owl:Class ."),
                model("books", """
                        <https://example.org/library/books> a owl:Ontology ;
                            owl:imports <https://example.org/library/base> .
                        lib:Book a owl:Class ; rdfs:subClassOf lib:Item .
                        """));

        report.assertPassed();
        assertThat(report.subsumptions()).containsExactly("lib:Book ⊑ lib:Item");
    }

    @Test
    @DisplayName("two models may name the same ontology IRI")
    void sameOntologyIri() {
        String body = "<https://example.org/library> a owl:Ontology . ";
        CheckReport report = ConsistencyCheck.check(
                model("north", body + "lib:Book a owl:Class ."), model("south", body + "lib:Map a owl:Class ."));

        report.assertPassed();
    }

    @Test
    @DisplayName("assertPassed lists every violation")
    void assertPassedListsEveryViolation() throws IOException {
        CheckReport report = ConsistencyCheck.check(TBox.of("defect", fixture("unsatisfiable.ttl")),
                model("library", "lib:title a owl:DatatypeProperty ."));

        assertThatThrownBy(report::assertPassed)
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("unsatisfiable class lib:OnBoth")
                .hasMessageContaining("property lib:title has no range");
        assertThat(report.text()).contains("violation(s)", "unsatisfiable class lib:OnBoth");
    }

    @Test
    @DisplayName("no model, or two models with one name, is refused")
    void refusesBadInput() {
        assertThatThrownBy(() -> ConsistencyCheck.check(List.of()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ConsistencyCheck.check(MUSEUM, MUSEUM))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("museum");
        assertThatThrownBy(() -> TBox.of(" ", "")).isInstanceOf(IllegalArgumentException.class);
    }

    // ── Against the Java types ────────────────────────────────────────────────

    @Test
    @DisplayName("the model the processor wrote for the sample types passes, read from the class path")
    void processorModelPasses() {
        List<TBox> models = TBox.fromClasspath(getClass().getClassLoader());

        assertThat(models).singleElement().satisfies(m -> {
            assertThat(m.binding()).isNotNull();
            assertThat(m.name()).endsWith("test-classes");
        });
        CheckReport report = ConsistencyCheck.check(models);
        report.assertPassed();
        // The processor declares no prefix, so the report writes whole IRIs.
        assertThat(report.subsumptions()).contains("<" + LIB + "Book> ⊑ <" + LIB + "Item>",
                "<" + LIB + "Map> ⊑ <" + LIB + "Item>");
        assertThat(report.javaSideSkipped()).isEmpty();
        // The sample types hold a LocalDate and a LocalTime.
        assertThat(report.notes()).singleElement().asString().contains("xsd:date", "xsd:time");
    }

    @Test
    @DisplayName("two jars with one file name are told apart; a location listed twice is read once")
    void classpathNames(@TempDir Path dir) throws IOException {
        Path a = jar(dir.resolve("a").resolve("shared-1.0.jar"), "lib:Book a owl:Class .");
        Path b = jar(dir.resolve("b").resolve("shared-1.0.jar"), "lib:Map a owl:Class .");
        Path c = jar(dir.resolve("c").resolve("other-1.0.jar"), "lib:Atlas a owl:Class .");
        try (URLClassLoader loader = new URLClassLoader(new URL[] {
                a.toUri().toURL(), b.toUri().toURL(), c.toUri().toURL(), c.toUri().toURL()}, null)) {
            List<TBox> models = TBox.fromClasspath(loader);

            assertThat(models).extracting(TBox::name).hasSize(3).contains("other-1.0.jar")
                    .filteredOn(n -> n.contains("shared-1.0.jar")).hasSize(2)
                    .allSatisfy(n -> assertThat(n).startsWith("jar:"));
            assertThat(models).allSatisfy(m -> assertThat(m.binding()).isNull());
            ConsistencyCheck.check(models).assertPassed();
        }
    }

    private static Path jar(Path file, String body) throws IOException {
        Files.createDirectories(file.getParent());
        try (JarOutputStream out = new JarOutputStream(Files.newOutputStream(file))) {
            out.putNextEntry(new JarEntry(TBox.TBOX_RESOURCE));
            out.write((PREFIXES + body).getBytes(StandardCharsets.UTF_8));
            out.closeEntry();
        }
        return file;
    }

    @Test
    @DisplayName("a Java subtype the model does not entail fails")
    void subtypeNotEntailed() {
        TBox flat = model("flat", "lib:Item a owl:Class . lib:Book a owl:Class .")
                .withBinding(binding("ai.metaagentic.semantic.check.sample.Item", "Item",
                        "ai.metaagentic.semantic.check.sample.Book", "Book"), getClass().getClassLoader());

        assertThat(ConsistencyCheck.check(flat).violations()).singleElement().satisfies(v -> {
            assertThat(v.kind()).isEqualTo(Kind.SUBTYPE_NOT_ENTAILED);
            assertThat(v.entity()).isEqualTo(LIB + "Book");
            assertThat(v.message()).startsWith("Java subtype not entailed: lib:Book ⊑ lib:Item");
        });
    }

    @Test
    @DisplayName("an enum whose class has fewer individuals than constants fails")
    void openEnum() {
        TBox open = model("open", """
                lib:Condition a owl:Class .
                lib:Condition_GOOD a owl:NamedIndividual , lib:Condition .
                lib:Condition_WORN a owl:NamedIndividual , lib:Condition .
                """).withBinding(binding("ai.metaagentic.semantic.check.sample.Condition", "Condition"),
                getClass().getClassLoader());

        assertThat(ConsistencyCheck.check(open).violations()).singleElement().satisfies(v -> {
            assertThat(v.kind()).isEqualTo(Kind.OPEN_ENUM);
            assertThat(v.message()).isEqualTo("enum lib:Condition has 2 individual(s) for 3 constant(s) of "
                    + "ai.metaagentic.semantic.check.sample.Condition (from open)");
        });
    }

    @Test
    @DisplayName("a nested type named by its canonical name in the binding fails; a model without one is noted")
    void bindingNameAndMissingBinding() {
        TBox nested = model("nested", "lib:Shelf a owl:Class .")
                .withBinding(binding("ai.metaagentic.semantic.check.ConsistencyCheckTest.Shelf", "Shelf"),
                        getClass().getClassLoader());

        CheckReport report = ConsistencyCheck.check(nested, MUSEUM);

        assertThat(report.violations()).singleElement().satisfies(v -> {
            assertThat(v.kind()).isEqualTo(Kind.BINDING_NAME);
            assertThat(v.message()).contains("ConsistencyCheckTest$Shelf");
        });
        assertThat(report.javaSideSkipped()).containsExactly("museum: no binding");
    }

    /** A nested type, to be named wrongly. */
    static final class Shelf { }
}
