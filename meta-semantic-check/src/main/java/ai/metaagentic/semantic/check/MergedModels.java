// SPDX-License-Identifier: Apache-2.0
package ai.metaagentic.semantic.check;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import org.semanticweb.owlapi.apibinding.OWLManager;
import org.semanticweb.owlapi.formats.PrefixDocumentFormat;
import org.semanticweb.owlapi.formats.TurtleDocumentFormat;
import org.semanticweb.owlapi.io.StringDocumentSource;
import org.semanticweb.owlapi.model.AxiomType;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.MissingImportHandlingStrategy;
import org.semanticweb.owlapi.model.OWLAxiom;
import org.semanticweb.owlapi.model.OWLEntity;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyCreationException;
import org.semanticweb.owlapi.model.OWLOntologyLoaderConfiguration;
import org.semanticweb.owlapi.model.OWLOntologyManager;
import org.semanticweb.owlapi.model.parameters.Imports;

/**
 * The models loaded with the OWL API, each into its own ontology, and merged into one, with
 * the source of every axiom and every declaration kept so a finding can name the model that
 * emits it.
 *
 * <p>A model the OWL API cannot read as OWL is a finding, not something to repair: a triple
 * the parser could not map to an axiom, an entity it had to invent, or a triple it could only
 * keep as an annotation each make the model {@link #unreadable()}. An {@code owl:imports} is not
 * followed: the check merges the models it is given, and only those. (The parser's strict mode
 * is not used: it also refuses well-formed {@code owl:unionOf} class expressions.)
 */
final class MergedModels {

    private static final String DOCUMENT_BASE = "urn:meta-semantic:check:";

    /** An empty document, loaded in place of every {@code owl:imports}. */
    private static final IRI NO_IMPORT = IRI.create(Objects.requireNonNull(
            MergedModels.class.getResource("/META-INF/meta-semantic-check/no-import.ttl"),
            "no-import.ttl is packaged with the check").toExternalForm());

    /** Annotation properties a model may use without declaring them. */
    private static final Set<String> BUILT_IN_ANNOTATIONS = Set.of(
            "http://www.w3.org/2000/01/rdf-schema#label",
            "http://www.w3.org/2000/01/rdf-schema#comment",
            "http://www.w3.org/2000/01/rdf-schema#seeAlso",
            "http://www.w3.org/2000/01/rdf-schema#isDefinedBy",
            "http://www.w3.org/2002/07/owl#deprecated",
            "http://www.w3.org/2002/07/owl#versionInfo");

    private final OWLOntologyManager manager;
    private final Map<String, OWLOntology> byModel = new LinkedHashMap<>();
    private final Map<OWLAxiom, Set<String>> axiomSources = new LinkedHashMap<>();
    private final Map<OWLEntity, Set<String>> declarationSources = new LinkedHashMap<>();
    private final Map<String, String> prefixes = new TreeMap<>();
    private final List<Violation> unreadable = new ArrayList<>();
    private OWLOntology merged;

    private MergedModels(OWLOntologyManager manager) {
        this.manager = manager;
    }

    static MergedModels load(List<TBox> models) {
        MergedModels out = new MergedModels(OWLManager.createOWLOntologyManager());
        List<OWLAxiom> all = new ArrayList<>();
        int n = 0;
        for (TBox model : models) {
            if (out.byModel.containsKey(model.name())) {
                throw new IllegalArgumentException("two models are named " + model.name());
            }
            OWLOntology ontology;
            // A manager per model: two models may name the same ontology IRI.
            OWLOntologyManager loader = OWLManager.createOWLOntologyManager();
            // Every supplied model is merged anyway: an owl:imports is never fetched, but read as an
            // empty document.
            loader.getIRIMappers().set(iri -> NO_IMPORT);
            loader.setOntologyLoaderConfiguration(new OWLOntologyLoaderConfiguration().setStrict(false)
                    .setMissingImportHandlingStrategy(MissingImportHandlingStrategy.SILENT));
            try {
                ontology = loader.loadOntologyFromOntologyDocument(new StringDocumentSource(model.turtle(),
                        IRI.create(DOCUMENT_BASE + "model-" + (n++)), new TurtleDocumentFormat(), null));
            } catch (OWLOntologyCreationException | RuntimeException e) {
                out.unreadable.add(new Violation(Violation.Kind.NOT_OWL, null, Set.of(model.name()),
                        "model " + model.name() + " is not readable as OWL: " + firstLine(e.getMessage())));
                continue;
            }
            List<String> problems = problems(ontology);
            if (!problems.isEmpty()) {
                out.unreadable.add(new Violation(Violation.Kind.NOT_OWL, null, Set.of(model.name()),
                        "model " + model.name() + " is not clean OWL: " + String.join("; ", problems)));
                continue;
            }
            out.byModel.put(model.name(), ontology);
            ontology.axioms().forEach(ax -> {
                all.add(ax);
                out.axiomSources.computeIfAbsent(ax.getAxiomWithoutAnnotations(), k -> new TreeSet<>())
                        .add(model.name());
            });
            ontology.axioms(AxiomType.DECLARATION).forEach(d -> out.declarationSources
                    .computeIfAbsent(d.getEntity(), k -> new TreeSet<>()).add(model.name()));
            if (ontology.getFormat() instanceof PrefixDocumentFormat format) {
                format.getPrefixName2PrefixMap().forEach((name, ns) -> {
                    if (!name.equals(":") && !ns.startsWith("http://www.w3.org/")) {
                        out.prefixes.putIfAbsent(ns, name);
                    }
                });
            }
        }
        try {
            out.merged = out.manager.createOntology(IRI.create(DOCUMENT_BASE + "merged"));
        } catch (OWLOntologyCreationException e) {
            throw new IllegalStateException(e);
        }
        out.manager.addAxioms(out.merged, all.stream());
        return out;
    }

    /**
     * The OWL API recovers from a triple it cannot map rather than refusing it: it keeps it as
     * an annotation assertion (e.g. {@code rdfs:domain} with a literal object, or a predicate
     * nobody declared), lists it as unparsed, or invents an error entity.
     */
    private static List<String> problems(OWLOntology ontology) {
        List<String> problems = new ArrayList<>();
        long unparsed = ontology.getFormat() == null ? 0
                : ontology.getFormat().getOntologyLoaderMetaData()
                        .map(md -> md.getUnparsedTriples().count()).orElse(0L);
        if (unparsed > 0) {
            problems.add(unparsed + " unparsed triple(s)");
        }
        ontology.signature()
                .filter(e -> e.getIRI().toString().startsWith("http://org.semanticweb.owlapi/error#"))
                .findAny().ifPresent(e -> problems.add("entities the parser had to invent"));
        ontology.axioms(AxiomType.ANNOTATION_ASSERTION)
                .filter(a -> !BUILT_IN_ANNOTATIONS.contains(a.getProperty().getIRI().toString()))
                .filter(a -> !ontology.isDeclared(a.getProperty()))
                .forEach(a -> problems.add("triple read only as an annotation: " + a));
        return problems;
    }

    private static String firstLine(String message) {
        if (message == null) {
            return "no detail";
        }
        int nl = message.indexOf('\n');
        return nl < 0 ? message : message.substring(0, nl);
    }

    OWLOntologyManager manager() {
        return manager;
    }

    OWLOntology merged() {
        return merged;
    }

    Map<String, OWLOntology> byModel() {
        return Collections.unmodifiableMap(byModel);
    }

    List<Violation> unreadable() {
        return List.copyOf(unreadable);
    }

    /** The models that assert {@code axiom}; empty for an axiom no model wrote. */
    Set<String> sourcesOf(OWLAxiom axiom) {
        return axiomSources.getOrDefault(axiom.getAxiomWithoutAnnotations(), Set.of());
    }

    /** The models that declare {@code entity}. */
    Set<String> declaredBy(OWLEntity entity) {
        return declarationSources.getOrDefault(entity, Set.of());
    }

    long axiomCount() {
        return merged.getAxiomCount(Imports.EXCLUDED);
    }

    /** {@code prefix:local} when a model declared a prefix for the namespace, else {@code <iri>}. */
    String shortName(String iri) {
        String best = null;
        for (Map.Entry<String, String> e : prefixes.entrySet()) {
            if (iri.startsWith(e.getKey()) && (best == null || e.getKey().length() > best.length())) {
                best = e.getKey();
            }
        }
        return best == null ? "<" + iri + ">" : prefixes.get(best) + iri.substring(best.length());
    }
}
