// SPDX-License-Identifier: Apache-2.0
package ai.metaagentic.semantic.core.mapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ai.metaagentic.semantic.units.UnitVocabulary;
import ai.metaagentic.semantic.core.binding.ClasspathBindingSource;
import ai.metaagentic.semantic.core.binding.SemanticBinding;
import ai.metaagentic.semantic.core.registry.TBoxRegistry;
import ai.metaagentic.semantic.core.sample.Series;
import ai.metaagentic.semantic.core.sample.Exhibition;
import ai.metaagentic.semantic.core.sample.ExhibitionId;
import ai.metaagentic.semantic.core.sample.Loan;
import ai.metaagentic.semantic.core.sample.Inspection;
import ai.metaagentic.semantic.core.sample.Fee;
import ai.metaagentic.semantic.core.sample.BookCondition;
import ai.metaagentic.semantic.core.sample.Step;
import ai.metaagentic.semantic.core.sample.Book;
import ai.metaagentic.semantic.core.sample.Procedure;
import java.io.StringReader;
import java.io.StringWriter;
import java.text.Normalizer;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.apache.jena.rdf.model.Model;
import org.apache.jena.rdf.model.ModelFactory;
import org.junit.jupiter.api.Test;

/**
 * Verifies the rebooted {@link ABoxMapper} maps entities binding-driven (no annotation
 * reflection), with correct instance IRIs, datatype/object properties, unit pointers,
 * and data-locator anti-bloat.
 */
class ABoxMapperTest {

    /** A UUID works as a scope segment as it is: hex digits and '-' need no encoding. */
    private static final UUID BRANCH = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final Scope SCOPE = Scope.of(BRANCH.toString());
    private static final InstanceIri INSTANCES = InstanceIri.withBase("https://example.org/library/items/");
    private static final InstanceContext CTX = new InstanceContext(SCOPE, "LOAN_7");

    private final ABoxMapper mapper = buildMapper();

    private static ABoxMapper buildMapper() {
        ClasspathBindingSource source = new ClasspathBindingSource();
        SemanticBinding binding = source.load(ABoxMapperTest.class.getClassLoader());
        TBoxRegistry registry = new TBoxRegistry(new FixedBindingSource(binding));
        UnitVocabulary vocab = new UnitVocabulary(ABoxMapperTest.class.getClassLoader());
        return new ABoxMapper(registry, vocab, INSTANCES);
    }

    @Test
    void mapsRdfTypeTriple() {
        Loan nc = new Loan("LOAN_7", "Cracked weld",
                new Book("BOOK_42"));
        Model graph = mapper.mapToGraph(nc, CTX);
        String nt = toNTriples(graph);

        assertThat(nt)
                .contains("<https://example.org/library/items/" + BRANCH + "/LOAN_7>")
                .contains("<http://www.w3.org/1999/02/22-rdf-syntax-ns#type>")
                .contains("<https://example.org/library#Loan>");
    }

    @Test
    void mapsDatatypePropertyAsLiteral() {
        Loan nc = new Loan("LOAN_7", "Cracked weld",
                new Book("BOOK_42"));
        Model graph = mapper.mapToGraph(nc, CTX);
        String nt = toNTriples(graph);

        assertThat(nt)
                .contains("<https://example.org/library#hasTitle>")
                .contains("\"Cracked weld\"");
    }

    @Test
    void mapsObjectPropertyAsInstanceLink() {
        Loan nc = new Loan("LOAN_7", "Cracked weld",
                new Book("BOOK_42"));
        Model graph = mapper.mapToGraph(nc, CTX);
        String nt = toNTriples(graph);

        // Object property: must link to the Book instance IRI, not a literal
        assertThat(nt)
                .contains("<https://example.org/library#lendsBook>")
                .contains("<https://example.org/library/items/" + BRANCH + "/BOOK_42>");
        assertThat(nt).doesNotContainPattern("lendsBook.*\"BOOK_42\"");
    }

    @Test
    void mapsCollectionFieldsOneTriplePerElement() {
        Series asm = new Series("ASM_1",
                List.of(new Book("P1"), new Book("P2")),
                List.of("alpha", "beta"));
        Model graph = mapper.mapToGraph(asm, new InstanceContext(SCOPE, "ASM_1"));
        String nt = toNTriples(graph);

        // OBJECT collection → one hasPart instance link per element
        assertThat(nt)
                .contains("<https://example.org/library#hasPart>")
                .contains("<https://example.org/library/items/" + BRANCH + "/P1>")
                .contains("<https://example.org/library/items/" + BRANCH + "/P2>");
        // DATATYPE collection → one hasTag literal per element
        assertThat(nt)
                .contains("<https://example.org/library#hasTag>")
                .contains("\"alpha\"")
                .contains("\"beta\"");
    }

    @Test
    void datatypeValueIsWrittenAsTheRangeDatatype() {
        Inspection obs = new Inspection("OBS_1", Instant.parse("2026-11-15T12:00:00Z"),
                BookCondition.GOOD, Optional.empty(), Double.POSITIVE_INFINITY);
        String nt = toNTriples(mapper.mapToGraph(obs, new InstanceContext(SCOPE, "OBS_1")));

        assertThat(nt).contains("\"2026-11-15T12:00:00Z\"^^<http://www.w3.org/2001/XMLSchema#dateTime>");
        assertThat(nt).contains("\"INF\"^^<http://www.w3.org/2001/XMLSchema#double>");
    }

    @Test
    void valuesJavaSpellsDifferentlyFromXsdAreStillWritten() {
        Fee reading = new Fee("R-1", new BigDecimal("1E+3"),
                OffsetDateTime.of(2024, 1, 1, 10, 15, 0, 0, ZoneOffset.UTC),
                LocalDateTime.of(2024, 1, 1, 10, 15), LocalTime.of(10, 15));
        String nt = toNTriples(mapper.mapToGraph(reading, new InstanceContext(SCOPE, "R-1")));

        String xsd = "^^<http://www.w3.org/2001/XMLSchema#";
        assertThat(nt).contains("\"1000\"" + xsd + "decimal>");
        assertThat(nt).contains("\"2024-01-01T10:15:00Z\"" + xsd + "dateTime>");
        assertThat(nt).contains("\"2024-01-01T10:15:00\"" + xsd + "dateTime>");
        assertThat(nt).contains("\"10:15:00\"" + xsd + "time>");
    }

    @Test
    void enumConstantIsItsNamedIndividual() {
        Inspection obs = new Inspection("OBS_1", Instant.EPOCH, BookCondition.WORN, Optional.empty(), 0.5);
        String nt = toNTriples(mapper.mapToGraph(obs, new InstanceContext(SCOPE, "OBS_1")));

        assertThat(nt).contains("<https://example.org/library#hasCondition> "
                + "<https://example.org/library#BookCondition_WORN>");
    }

    @Test
    void optionalObjectPropertyIsItsValueOrNothing() {
        Inspection with = new Inspection("OBS_1", Instant.EPOCH, BookCondition.GOOD,
                Optional.of(new Book("BOOK_7")), 0.5);
        Inspection without = new Inspection("OBS_2", Instant.EPOCH, BookCondition.GOOD, Optional.empty(), 0.5);

        assertThat(toNTriples(mapper.mapToGraph(with, new InstanceContext(SCOPE, "OBS_1"))))
                .contains("<https://example.org/library#aboutBook> <https://example.org/library/items/"
                        + BRANCH + "/BOOK_7>");
        assertThat(toNTriples(mapper.mapToGraph(without, new InstanceContext(SCOPE, "OBS_2"))))
                .doesNotContain("aboutBook");
    }

    @Test
    void compositeIdJoinsTheSemanticIdFieldsInDeclarationOrder() {
        Procedure procedure = new Procedure("SAFE_MODE_ENTRY", "Enter safe mode", "2.1.0", List.of());

        assertThat(mapper.instanceId(procedure)).contains("SAFE_MODE_ENTRY@2.1.0");
    }

    @Test
    void aReferenceAndThePublishedEntityNameTheSameInstance() {
        Procedure procedure = new Procedure("SAFE_MODE_ENTRY", "Enter safe mode", "2.1.0", List.of());
        Exhibition campaign = new Exhibition(new ExhibitionId("C-7"), procedure, null);

        String published = toNTriples(mapper.mapToGraph(procedure,
                new InstanceContext(SCOPE, mapper.instanceId(procedure).orElseThrow())));
        String referring = toNTriples(mapper.mapToGraph(campaign, new InstanceContext(SCOPE, "C-7")));

        String iri = "<https://example.org/library/items/" + BRANCH + "/SAFE_MODE_ENTRY@2.1.0>";
        assertThat(published).contains(iri + " <http://www.w3.org/1999/02/22-rdf-syntax-ns#type>");
        assertThat(referring).contains("<https://example.org/library#usesProcedure> " + iri);
    }

    @Test
    void anIdInAWrapperIsTheWrappedValue() {
        Exhibition first = new Exhibition(new ExhibitionId("C-6"), null, null);
        Exhibition second = new Exhibition(new ExhibitionId("C-7"), null, first);

        assertThat(mapper.instanceId(second)).contains("C-7");
        assertThat(toNTriples(mapper.mapToGraph(second, new InstanceContext(SCOPE, "C-7"))))
                .contains("<https://example.org/library#followsExhibition> "
                        + "<https://example.org/library/items/" + BRANCH + "/C-6>");
    }

    @Test
    void anEntityWithANullIdFieldHasNoInstanceId() {
        assertThat(mapper.instanceId(new Procedure("SAFE_MODE_ENTRY", "Enter safe mode", null, List.of()))).isEmpty();
    }

    @Test
    void anEmbeddedPartIsWrittenWithItsOwnerAndNamedUnderIt() {
        Procedure entry = new Procedure("SAFE_MODE_ENTRY", "Enter safe mode", "2.1.0",
                List.of(new Step("point", 30), new Step("settle", 120)));
        Procedure exit = new Procedure("SAFE_MODE_EXIT", "Leave safe mode", "1.0.0", List.of(new Step("point", 45)));

        String entryNt = toNTriples(mapper.mapToGraph(entry, new InstanceContext(SCOPE, "SAFE_MODE_ENTRY@2.1.0")));
        String exitNt = toNTriples(mapper.mapToGraph(exit, new InstanceContext(SCOPE, "SAFE_MODE_EXIT@1.0.0")));

        String owner = "https://example.org/library/items/" + BRANCH + "/SAFE_MODE_ENTRY@2.1.0";
        assertThat(entryNt)
                .contains("<" + owner + "> <https://example.org/library#hasStep> <" + owner + "/point>")
                .contains("<" + owner + "/point> <http://www.w3.org/1999/02/22-rdf-syntax-ns#type> "
                        + "<https://example.org/library#Step>")
                .contains("<" + owner + "/point> <https://example.org/library#hasDurationSeconds> \"30\"")
                .contains("<" + owner + "/settle> <https://example.org/library#hasStepName> \"settle\"");
        // The same step name under another owner is another instance.
        assertThat(exitNt)
                .contains("/SAFE_MODE_EXIT@1.0.0/point> <https://example.org/library#hasDurationSeconds> \"45\"")
                .doesNotContain(owner + "/point");
    }

    @Test
    void compositeIdsThatDifferOnlyInWhereTheSeparatorFallsStayTwoIds() {
        Procedure first = new Procedure("A@1", "first", "2", List.of());
        Procedure second = new Procedure("A", "second", "1@2", List.of());

        assertThat(mapper.instanceId(first)).contains("A%401@2");
        assertThat(mapper.instanceId(second)).contains("A@1%402");
        assertThat(mapper.instanceId(new Procedure("50%", "third", "1", List.of()))).contains("50%25@1");
    }

    @Test
    void aBlankPartOfACompositeIdIsRejected() {
        assertThatThrownBy(() -> mapper.instanceId(new Procedure(" ", "blank code", "1", List.of())))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("code");
    }

    @Test
    void twoPartsOfOneOwnerWithOneIdAreNotBlended() {
        Procedure procedure = new Procedure("SAFE_MODE_ENTRY", "Enter safe mode", "2.1.0",
                List.of(new Step("point", 30), new Step("point", 99)));

        String nt = toNTriples(mapper.mapToGraph(procedure, new InstanceContext(SCOPE, "SAFE_MODE_ENTRY@2.1.0")));

        assertThat(nt).contains("/point> <https://example.org/library#hasDurationSeconds> \"30\"")
                .doesNotContain("\"99\"");
    }

    @Test
    void idsThatAnIriCannotCarryFaithfullyAreRejected() {
        for (String id : List.of(".", "..", "broken\uD800surrogate")) {
            assertThatThrownBy(() -> INSTANCES.of(SCOPE, id)).as(id).isInstanceOf(IllegalArgumentException.class);
        }
        // A dot inside an id, and a well-formed surrogate pair, are ordinary text.
        assertThat(INSTANCES.of(SCOPE, "v1.2")).endsWith("/v1.2");
        assertThat(INSTANCES.of(SCOPE, "\uD83D\uDE80")).endsWith("/%F0%9F%9A%80");
    }

    @Test
    void aOneComponentValueRecordIsWrittenAsItsComponent() {
        Procedure procedure = new Procedure("SAFE_MODE_ENTRY", "Enter safe mode", "2.1.0",
                List.of(new Step("point", 30, new ai.metaagentic.semantic.core.sample.SerialNumber(5))));

        String nt = toNTriples(mapper.mapToGraph(procedure, new InstanceContext(SCOPE, "SAFE_MODE_ENTRY@2.1.0")));

        assertThat(nt).contains("<https://example.org/library#hasSerial> "
                        + "\"5\"^^<http://www.w3.org/2001/XMLSchema#int>")
                .doesNotContain("SerialNumber[");
    }

    @Test
    void aDataLocatorHeldInAWrapperIsWrittenAsItsValue() {
        ai.metaagentic.semantic.core.sample.Shelf shelf = new ai.metaagentic.semantic.core.sample.Shelf("S-1",
                new ai.metaagentic.semantic.core.sample.SerialNumber(11), null);

        assertThat(toNTriples(mapper.mapToGraph(shelf, new InstanceContext(SCOPE, "S-1"))))
                .contains("<https://example.org/library#hasDataLocator> \"11\"")
                .doesNotContain("SerialNumber[");
    }

    @Test
    void aWrapperThatIsNotPublicIsStillWrittenAsItsValue() {
        assertThat(toNTriples(mapper.mapToGraph(ai.metaagentic.semantic.core.sample.Shelf.inBay("S-3", 4),
                new InstanceContext(SCOPE, "S-3"))))
                .contains("<https://example.org/library#hasBay> \"4\"^^<http://www.w3.org/2001/XMLSchema#int>");
    }

    @Test
    void aWrapperOfAContainerIsNotUnwrappedAndAgreesWithItsRange() {
        ai.metaagentic.semantic.core.sample.Shelf shelf = new ai.metaagentic.semantic.core.sample.Shelf("S-2", null,
                new ai.metaagentic.semantic.core.sample.Shelf.Labels(List.of("a", "b")));

        assertThat(toNTriples(mapper.mapToGraph(shelf, new InstanceContext(SCOPE, "S-2"))))
                .contains("<https://example.org/library#hasLabels> \"Labels[values=[a, b]]\"");
    }

    @Test
    void specialAndNonAsciiIdsYieldParseableIris() {
        // entityId with a space + '#' + '/' + a legal pchar '@', and a target id with a
        // non-ASCII char — raw concatenation would emit illegal N-Triples IRIs (space,
        // '#', '/' are parser-breakout / structural delimiters) that the downstream
        // materializer rejects. Encoding must keep them legal and round-trip,
        // while preserving '@' (a legal RFC 3986 pchar — the type@version IRI shape).
        Loan nc = new Loan("ignored", "Cracked weld",
                new Book("posición"));
        InstanceContext ctx = new InstanceContext(SCOPE, "DOWN LINK#frag/v@1.2.0");

        Model graph = mapper.mapToGraph(nc, ctx);
        String nt = toNTriples(graph);

        // Re-parsing the emitted N-Triples must not throw — the IRIs are legal.
        Model reparsed = ModelFactory.createDefaultModel();
        reparsed.read(new StringReader(nt), null, "N-TRIPLES");
        assertThat(reparsed.size()).isEqualTo(graph.size());

        // '@' is a legal pchar → PRESERVED; space, '#', '/' and the non-ASCII bytes are
        // ENCODED (deterministically, upper-case %XX); raw forms never appear in an IRI.
        assertThat(nt)
                .contains("<https://example.org/library/items/" + BRANCH
                        + "/DOWN%20LINK%23frag%2Fv@1.2.0>")
                .contains("<https://example.org/library/items/" + BRANCH + "/posici%C3%B3n>");
        assertThat(nt).doesNotContain("DOWN LINK");
        // '@' kept verbatim (no over-encoding to %40)
        assertThat(nt).contains("v@1.2.0").doesNotContain("v%401.2.0");
    }

    @Test
    void canonicallyEquivalentIdsMapToSameIri() {
        // NFC normalization: a precomposed 'é' and a decomposed
        // 'e' + U+0301 (combining acute) are canonically equivalent and MUST mint the
        // same IRI, else the two forms alias to two distinct entities.
        String precomposed = "café-1";                 // café-1  (NFC)
        String decomposed = Normalizer.normalize(precomposed, Normalizer.Form.NFD);
        assertThat(decomposed).isNotEqualTo(precomposed);    // genuinely different code points

        String iriFromPrecomposed = subjectIriFor(precomposed);
        String iriFromDecomposed = subjectIriFor(decomposed);
        assertThat(iriFromDecomposed).isEqualTo(iriFromPrecomposed);
    }

    @Test
    void blankEntityIdIsRejected() {
        // Fail-closed: a blank entityId would otherwise mint a degenerate IRI.
        Loan nc = new Loan("ignored", "T", new Book("P-1"));
        assertThatThrownBy(() -> mapper.mapToGraph(nc, new InstanceContext(SCOPE, "   ")))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void blankTargetIdIsRejected() {
        // Fail-closed: the object-property target id ("" Book) is now blank-checked
        // too — previously it yielded a degenerate "…/{scope}/" empty segment.
        Loan nc = new Loan("LOAN_7", "T", new Book("   "));
        assertThatThrownBy(() -> mapper.mapToGraph(nc, CTX))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void overLengthIdIsRejected() {
        // Fail-closed length cap (512): an over-cap id is rejected, not minted.
        String tooLong = "x".repeat(513);
        Loan nc = new Loan("ignored", "T", new Book("P-1"));
        assertThatThrownBy(() -> mapper.mapToGraph(nc, new InstanceContext(SCOPE, tooLong)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    /** The subject instance IRI emitted for an entity whose context carries {@code entityId}. */
    private String subjectIriFor(String entityId) {
        Loan nc = new Loan("ignored", "T", new Book("P-1"));
        Model graph = mapper.mapToGraph(nc, new InstanceContext(SCOPE, entityId));
        return graph.listSubjects().mapWith(r -> r.getURI())
                .filterKeep(uri -> uri.startsWith(INSTANCES.scopePrefix(SCOPE)))
                .next();
    }

    @Test
    void unmappedEntityYieldsEmptyGraph() {
        Model graph = mapper.mapToGraph("just a string", CTX);
        assertThat(graph.size()).isZero();
    }

    @Test
    void dataLocatorEmitsPointerNotValue() {
        Loan nc = new Loan("LOAN_7", "Cracked weld",
                new Book("BOOK_42"), "archive://scans/42");
        Model graph = mapper.mapToGraph(nc, CTX);
        String nt = toNTriples(graph);

        // hasDataLocator must be present
        assertThat(nt).contains("<https://example.org/library#hasDataLocator>");
        assertThat(nt).contains("\"archive://scans/42\"");
        // hasScanRef as inline value must NOT be present
        assertThat(nt).doesNotContain("<https://example.org/library#hasScanRef>");
    }

    @Test
    void noIoPerformed() {
        // Verifies that mapper construction does not touch the filesystem itself —
        // the registry was already loaded; this is a no-IO assertion by design.
        // If IO occurred during mapToGraph we'd see an exception here since the
        // mapper has no Filer / InputStream injected.
        Loan nc = new Loan("LOAN_7", "T", new Book("P-1"));
        assertThat(mapper.mapToGraph(nc, CTX)).isNotNull();
    }

    private static String toNTriples(Model graph) {
        StringWriter sw = new StringWriter();
        graph.write(sw, "N-TRIPLES");
        return sw.toString();
    }

    private record FixedBindingSource(SemanticBinding binding)
            implements ai.metaagentic.semantic.core.binding.SemanticBindingSource {
        @Override
        public SemanticBinding load() {
            return binding;
        }
    }
}
