// SPDX-License-Identifier: Apache-2.0
package ai.metaagentic.semantic.assertj;

import static ai.metaagentic.semantic.assertj.SemanticAssertions.assertThat;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.StringReader;
import org.apache.jena.rdf.model.Model;
import org.apache.jena.rdf.model.ModelFactory;
import org.apache.jena.riot.Lang;
import org.apache.jena.riot.RDFDataMgr;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("Assertions on a model and on facts")
class GraphAssertTest {

    private static final String LIB = "https://example.org/library#";
    private static final String ITEMS = "https://example.org/library/items/";
    private static final String XSD = "http://www.w3.org/2001/XMLSchema#";
    private static final String PREFIXES = """
            @prefix : <https://example.org/library#> .
            @prefix i: <https://example.org/library/items/> .
            @prefix owl: <http://www.w3.org/2002/07/owl#> .
            @prefix rdfs: <http://www.w3.org/2000/01/rdf-schema#> .
            @prefix xsd: <http://www.w3.org/2001/XMLSchema#> .
            """;

    private final Model model = turtle("""
            :Item a owl:Class . :Book a owl:Class ; rdfs:subClassOf :Item . :Film a owl:Class .
            :lends a owl:ObjectProperty ; rdfs:domain :Loan ;
                rdfs:range [ a owl:Class ; owl:unionOf ( :Book :Film ) ] .
            :title a owl:DatatypeProperty ; rdfs:domain :Item ; rdfs:range xsd:string .
            :twice a owl:DatatypeProperty ; rdfs:domain :Book , :Film .
            """);

    private final Model facts = turtle("""
            i:L7 a :Loan ; :lends i:B1 ; :days "14"^^xsd:int ; :open true ; :due "2026-01-31"^^xsd:date .
            i:B1 a :Book ; :title "Dune" ; :weight 0.5 .
            """);

    // ---- the model ----

    @Test
    void aDeclaredClassPasses() {
        assertThat(model).declaresClass(LIB + "Book").doesNotDeclareClass(LIB + "Ghost");
    }

    @Test
    void aMissingClassFailsWithTheClassesThereAre() {
        fails(() -> assertThat(model).declaresClass(LIB + "Ghost"),
                "declare the class <" + LIB + "Ghost>", "<" + LIB + "Book>", "<" + LIB + "Film>");
    }

    @Test
    void anUnwantedClassFails() {
        fails(() -> assertThat(model).doesNotDeclareClass(LIB + "Book"), "not to declare the class <" + LIB + "Book>");
    }

    @Test
    void aStatedSubclassPasses() {
        assertThat(model).declaresSubclass(LIB + "Book", LIB + "Item");
    }

    @Test
    void aMissingSubclassFailsWithTheSuperclassesThereAre() {
        fails(() -> assertThat(model).declaresSubclass(LIB + "Film", LIB + "Item"),
                "<" + LIB + "Film> to be a subclass of <" + LIB + "Item>", "nothing");
    }

    @Test
    void aPropertyWithItsDomainAndRangePasses() {
        assertThat(model).datatypeProperty(LIB + "title").hasDomain(LIB + "Item").hasRange(XSD + "string");
    }

    @Test
    void aUnionIsComparedWithoutOrder() {
        assertThat(model).objectProperty(LIB + "lends").hasRange(LIB + "Film", LIB + "Book");
    }

    @Test
    void aPartOfAUnionIsNotTheRange() {
        fails(() -> assertThat(model).objectProperty(LIB + "lends").hasRange(LIB + "Book"),
                "the range of <" + LIB + "lends>", "<" + LIB + "Book> or <" + LIB + "Film>");
    }

    @Test
    void severalDomainsAreNotTheirUnion() {
        fails(() -> assertThat(model).datatypeProperty(LIB + "twice").hasDomain(LIB + "Book", LIB + "Film"),
                "the domain of <" + LIB + "twice>");
    }

    @Test
    void aMissingRangeFails() {
        fails(() -> assertThat(model).datatypeProperty(LIB + "twice").hasRange(XSD + "string"), "but it is:", "nothing");
    }

    @Test
    void aPropertyOfTheOtherKindFailsWithThePropertiesThereAre() {
        fails(() -> assertThat(model).objectProperty(LIB + "title"),
                "the object property <" + LIB + "title>", "<" + LIB + "lends>");
        fails(() -> assertThat(model).datatypeProperty(LIB + "lends"),
                "the datatype property <" + LIB + "lends>", "<" + LIB + "title>");
    }

    // ---- facts ----

    @Test
    void whatIsSaidAboutAnInstancePasses() {
        assertThat(facts).instance(ITEMS + "L7").isA(LIB + "Loan").pointsTo(LIB + "lends", ITEMS + "B1")
                .hasValue(LIB + "days", 14).hasValue(LIB + "open", true)
                .hasValue(LIB + "due", "2026-01-31", XSD + "date").doesNotHave(LIB + "title");
        assertThat(facts).instance(ITEMS + "B1").hasValue(LIB + "title", "Dune");
    }

    @Test
    void numbersAreComparedByValue() {
        assertThat(facts).instance(ITEMS + "L7").hasValue(LIB + "days", 14L);
        assertThat(facts).instance(ITEMS + "B1").hasValue(LIB + "weight", new java.math.BigDecimal("0.50"));
        fails(() -> assertThat(facts).instance(ITEMS + "B1").hasValue(LIB + "weight", 0.5d), "0.5");
    }

    @Test
    void aTextIsNotANumber() {
        fails(() -> assertThat(facts).instance(ITEMS + "L7").hasValue(LIB + "days", "14"),
                "\"14\"", "\"14\"^^<" + XSD + "int>");
    }

    @Test
    void anUnknownInstanceFailsWithTheInstancesThereAre() {
        fails(() -> assertThat(facts).instance(ITEMS + "L8"),
                "facts about <" + ITEMS + "L8>", "<" + ITEMS + "L7>", "<" + ITEMS + "B1>");
    }

    @Test
    void anInstanceThatIsOnlyPointedAtIsNotDescribed() {
        Model link = turtle("i:L7 :lends i:B1 .");
        fails(() -> assertThat(link).instance(ITEMS + "B1"), "facts about <" + ITEMS + "B1>");
    }

    @Test
    void aWrongClassLinkOrValueFailsWithWhatIsThere() {
        fails(() -> assertThat(facts).instance(ITEMS + "L7").isA(LIB + "Book"), "<" + LIB + "Book>", "<" + LIB + "Loan>");
        fails(() -> assertThat(facts).instance(ITEMS + "L7").pointsTo(LIB + "lends", ITEMS + "B2"),
                "<" + LIB + "lends>", "<" + ITEMS + "B2>", "<" + ITEMS + "B1>");
        fails(() -> assertThat(facts).instance(ITEMS + "B1").hasValue(LIB + "title", "Emma"), "\"Emma\"", "\"Dune\"");
        fails(() -> assertThat(facts).instance(ITEMS + "L7").hasValue(LIB + "open", false), "false", "true");
        fails(() -> assertThat(facts).instance(ITEMS + "L7").hasValue(LIB + "due", "2026-02-01", XSD + "date"),
                "2026-02-01", "2026-01-31");
    }

    @Test
    void anUnwantedPropertyFailsWithItsValues() {
        fails(() -> assertThat(facts).instance(ITEMS + "B1").doesNotHave(LIB + "title"), "<" + LIB + "title>", "\"Dune\"");
    }

    // ---- whole graphs, and the entry points ----

    @Test
    void theSameGraphInAnotherOrderPasses() {
        assertThat(turtle(":a :p [ :q 1 ] . :b :p 2 .")).isIsomorphicTo(turtle(":b :p 2 . :a :p [ :q 1 ] ."));
    }

    @Test
    void anotherGraphFailsWithBothDifferences() {
        fails(() -> assertThat(turtle(":a :p 1 . :a :p 3 .")).isIsomorphicTo(turtle(":a :p 1 . :a :p 2 .")),
                "Missing:", "\"2\"", "Not expected:", "\"3\"");
    }

    @Test
    void theDescriptionIsKeptOnTheWay() {
        fails(() -> assertThat(facts).as("the loan of 100%").instance(ITEMS + "L7").isA(LIB + "Book"), "[the loan of 100%]");
        fails(() -> assertThat(model).as("the model").objectProperty(LIB + "lends").hasRange(LIB + "Book"), "[the model]");
    }

    @Test
    void noGraphAtAllFails() {
        fails(() -> assertThat((Model) null).declaresClass(LIB + "Book"), "not to be null");
    }

    @Test
    void theGeneratedModelIsReadFromTheClassPath() {
        assertThat(SemanticAssertions.generatedModel(getClass().getClassLoader())).declaresClass(LIB + "Shelf");
    }

    @Test
    void noGeneratedModelIsAnErrorThatNamesTheProcessor() {
        assertThatThrownBy(() -> SemanticAssertions.generatedModel(new ClassLoader(null) { }))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("annotation processor");
    }

    @Test
    void assertJsOwnAssertThatStaysUsableBesideIt() {
        assertThat("text").isEqualTo("text");
        assertThat(java.util.List.of(1)).hasSize(1);
    }

    private static void fails(ThrowingCallable assertion, String... inTheMessage) {
        assertThatThrownBy(assertion).isInstanceOf(AssertionError.class).hasMessageContainingAll(inTheMessage);
    }

    private static Model turtle(String statements) {
        Model m = ModelFactory.createDefaultModel();
        RDFDataMgr.read(m, new StringReader(PREFIXES + statements), null, Lang.TURTLE);
        return m;
    }
}
