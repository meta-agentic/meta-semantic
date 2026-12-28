// SPDX-License-Identifier: Apache-2.0
package ai.metaagentic.semantic.check;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Field;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.semanticweb.HermiT.Configuration;
import org.semanticweb.HermiT.ReasonerFactory;
import org.semanticweb.owlapi.model.IRI;
import org.semanticweb.owlapi.model.OWLAxiom;
import org.semanticweb.owlapi.model.OWLDataFactory;
import org.semanticweb.owlapi.model.OWLClassExpression;
import org.semanticweb.owlapi.model.OWLDataProperty;
import org.semanticweb.owlapi.model.OWLDatatype;
import org.semanticweb.owlapi.model.OWLEntity;
import org.semanticweb.owlapi.model.OWLNamedIndividual;
import org.semanticweb.owlapi.model.OWLObjectProperty;
import org.semanticweb.owlapi.model.OWLOntology;
import org.semanticweb.owlapi.model.OWLOntologyCreationException;
import org.semanticweb.owlapi.model.parameters.Imports;
import org.semanticweb.owlapi.profiles.OWL2DLProfile;
import org.semanticweb.owlapi.profiles.OWLProfileViolation;
import org.semanticweb.owlapi.profiles.violations.UseOfUndeclaredDatatype;
import org.semanticweb.owlapi.reasoner.InferenceType;
import org.semanticweb.owlapi.reasoner.OWLReasoner;

/**
 * Checks one or more models together with HermiT, a complete OWL 2 DL reasoner, and lists
 * every reason they fail, each naming the class or property and the model that emits it.
 *
 * <pre>{@code
 * ConsistencyCheck.check(TBox.fromClasspath(getClass().getClassLoader())).assertPassed();
 * }</pre>
 *
 * <p>The models fail when, merged: they are inconsistent; a class is unsatisfiable; a
 * property can never have a value; an axiom is outside OWL 2 DL; one IRI is both an object
 * and a datatype property; several domains are read as their intersection; a Java subtype
 * between mapped types is not entailed; a property has no range; a property is declared by
 * several models; a mapped enum is open; or a binding names a type the runtime cannot find.
 *
 * <p>A property every model may declare alike, such as the data-locator property the
 * processor writes under each base IRI, is allowed in several models: properties named
 * {@code hasDataLocator} are by default, and {@link #allowSharedProperty} adds others.
 *
 * <p>HermiT is LGPL-3.0: keep this artifact in test scope.
 */
public final class ConsistencyCheck {

    private static final String PROBE = "urn:meta-semantic:check:probe#";
    private static final String DATA_LOCATOR = "hasDataLocator";
    private static final String XSD = "http://www.w3.org/2001/XMLSchema#";

    private final Set<String> sharedProperties;

    private ConsistencyCheck(Set<String> sharedProperties) {
        this.sharedProperties = Set.copyOf(sharedProperties);
    }

    /** A check with the default rules. */
    public static ConsistencyCheck create() {
        return new ConsistencyCheck(Set.of());
    }

    /** Checks {@code models} with the default rules. */
    public static CheckReport check(List<TBox> models) {
        return create().run(models);
    }

    /** Checks {@code models} with the default rules. */
    public static CheckReport check(TBox... models) {
        return create().run(List.of(models));
    }

    /** This check, with {@code iri} allowed to be declared by several models. */
    public ConsistencyCheck allowSharedProperty(String iri) {
        Set<String> more = new LinkedHashSet<>(sharedProperties);
        more.add(Objects.requireNonNull(iri, "iri"));
        return new ConsistencyCheck(more);
    }

    /** Runs the check on {@code models}, which must not be empty. */
    public CheckReport run(List<TBox> models) {
        if (models.isEmpty()) {
            throw new IllegalArgumentException("no model to check");
        }
        MergedModels merged = MergedModels.load(models);
        List<String> names = models.stream().map(TBox::name).toList();
        if (!merged.unreadable().isEmpty()) {
            return new CheckReport(names, 0, false, false, List.of(), List.of(), List.of(),
                    List.of("not reasoned on: a model is not readable as OWL"), merged.unreadable());
        }
        return new Run(merged, models, sharedProperties).report(names);
    }

    /** One run over one set of merged models. */
    private static final class Run {

        private final MergedModels models;
        private final List<TBox> inputs;
        private final Set<String> sharedProperties;
        private final OWLDataFactory df;
        private final List<Violation> violations = new ArrayList<>();
        private final List<String> javaSkipped = new ArrayList<>();
        private final List<String> notes = new ArrayList<>();

        Run(MergedModels models, List<TBox> inputs, Set<String> sharedProperties) {
            this.models = models;
            this.inputs = inputs;
            this.sharedProperties = sharedProperties;
            this.df = models.manager().getOWLDataFactory();
        }

        CheckReport report(List<String> names) {
            OWLOntology merged = models.merged();
            List<String> subsumptions = new ArrayList<>();
            List<List<String>> equivalences = new ArrayList<>();
            boolean inProfile = profile(merged);
            punning(merged);
            noRange(merged);
            shared(merged);
            Map<String, Mapped> mapped = mappedTypes();
            if (!inProfile) {
                // A reasoner's answers outside OWL 2 DL are not guaranteed, and HermiT refuses some
                // such axioms outright (a non-simple property in a cardinality restriction).
                notes.add("not reasoned on: the models are outside OWL 2 DL");
                return new CheckReport(names, models.axiomCount(), false, false, subsumptions, equivalences,
                        javaSkipped, notes, violations);
            }
            boolean consistent = classify(merged, subsumptions, equivalences);
            if (consistent) {
                // In an inconsistent ontology every entailment holds: these probes would say nothing.
                domains(merged);
                hierarchy(merged, mapped);
                enums(merged, mapped);
            }
            return new CheckReport(names, models.axiomCount(), true, consistent, subsumptions, equivalences,
                    javaSkipped, notes, violations);
        }

        private void add(Violation.Kind kind, String entity, Set<String> from, String message) {
            violations.add(new Violation(kind, entity, from, message + " (" + by(from) + ")"));
        }

        private static String by(Set<String> models) {
            return models.isEmpty() ? "no single model" : "from " + String.join(" + ", models);
        }

        private String n(IRI iri) {
            return models.shortName(iri.toString());
        }

        private OWLReasoner hermit(OWLOntology ontology) {
            Configuration config = new Configuration();
            config.throwInconsistentOntologyException = false;
            // xsd:date and xsd:time (what the processor writes for LocalDate and LocalTime) are not
            // in the OWL 2 datatype map: reason on them as opaque datatypes instead of refusing.
            config.ignoreUnsupportedDatatypes = true;
            OWLReasoner reasoner = new ReasonerFactory().createReasoner(ontology, config);
            try {
                // Types and instances come from the class hierarchy; with nominals (closed enums) it
                // must be computed first, or the instance manager has none.
                if (reasoner.isConsistent()) {
                    reasoner.precomputeInferences(InferenceType.CLASS_HIERARCHY, InferenceType.CLASS_ASSERTIONS);
                }
                return reasoner;
            } catch (RuntimeException e) {
                reasoner.dispose();
                throw e;
            }
        }

        private boolean classify(OWLOntology merged, List<String> subsumptions, List<List<String>> equivalences) {
            OWLReasoner reasoner = hermit(merged);
            try {
                if (!reasoner.isConsistent()) {
                    violations.add(new Violation(Violation.Kind.INCONSISTENT, null, models.byModel().keySet(),
                            "the models are inconsistent together: " + String.join(", ", models.byModel().keySet())));
                    return false;
                }
                reasoner.getUnsatisfiableClasses().getEntitiesMinusBottom().stream()
                        .sorted()
                        .forEach(c -> add(Violation.Kind.UNSATISFIABLE_CLASS, c.getIRI().toString(),
                                models.declaredBy(c), "unsatisfiable class " + n(c.getIRI())));
                Set<List<String>> eq = new LinkedHashSet<>();
                merged.classesInSignature(Imports.EXCLUDED).sorted().forEach(c -> {
                    List<String> group = reasoner.getEquivalentClasses(c).entities()
                            .filter(e -> !e.isOWLNothing()).map(e -> n(e.getIRI())).sorted().toList();
                    if (group.size() > 1) {
                        eq.add(group);
                    }
                    reasoner.getSuperClasses(c, true).entities().filter(s -> !s.isOWLThing())
                            .forEach(s -> subsumptions.add(n(c.getIRI()) + " ⊑ " + n(s.getIRI())));
                });
                equivalences.addAll(eq);
                // A property that can never have a value: ∃p.⊤ is unsatisfiable.
                merged.objectPropertiesInSignature(Imports.EXCLUDED).sorted()
                        .filter(p -> !reasoner.isSatisfiable(df.getOWLObjectSomeValuesFrom(p, df.getOWLThing())))
                        .forEach(p -> unsatisfiableProperty(p));
                merged.dataPropertiesInSignature(Imports.EXCLUDED).sorted()
                        .filter(p -> !reasoner.isSatisfiable(df.getOWLDataSomeValuesFrom(p, df.getTopDatatype())))
                        .forEach(p -> unsatisfiableProperty(p));
                return true;
            } finally {
                reasoner.dispose();
            }
        }

        private void unsatisfiableProperty(OWLEntity p) {
            add(Violation.Kind.UNSATISFIABLE_PROPERTY, p.getIRI().toString(), models.declaredBy(p),
                    "property " + n(p.getIRI()) + " can never have a value");
        }

        /**
         * The OWL 2 DL profile; {@code true} when the models are in it. An XSD datatype outside the
         * OWL 2 datatype map (e.g. {@code xsd:date}) is only undeclared: it is noted, reasoned on as
         * opaque, and does not fail the check.
         */
        private boolean profile(OWLOntology merged) {
            boolean in = true;
            Set<String> opaque = new TreeSet<>();
            for (OWLProfileViolation v : new OWL2DLProfile().checkOntology(merged).getViolations()) {
                if (v instanceof UseOfUndeclaredDatatype u) {
                    OWLDatatype d = u.getExpression();
                    if (d.getIRI().toString().startsWith(XSD)) {
                        opaque.add("xsd:" + d.getIRI().toString().substring(XSD.length()));
                        continue;
                    }
                }
                in = false;
                OWLAxiom ax = v.getAxiom();
                add(Violation.Kind.OUTSIDE_OWL2_DL, null, ax == null ? Set.of() : models.sourcesOf(ax),
                        "outside OWL 2 DL: " + v.toString().replace('\n', ' '));
            }
            if (!opaque.isEmpty()) {
                notes.add("reasoned on as opaque datatypes, outside the OWL 2 datatype map: "
                        + String.join(", ", opaque));
            }
            return in;
        }

        private void punning(OWLOntology merged) {
            merged.objectPropertiesInSignature(Imports.EXCLUDED)
                    .filter(p -> merged.containsDataPropertyInSignature(p.getIRI(), Imports.EXCLUDED))
                    .sorted()
                    .forEach(p -> {
                        Set<String> from = new TreeSet<>(models.declaredBy(p));
                        from.addAll(models.declaredBy(df.getOWLDataProperty(p.getIRI())));
                        add(Violation.Kind.PUNNED_PROPERTY, p.getIRI().toString(), from,
                                "property " + n(p.getIRI()) + " is both an object and a datatype property");
                    });
        }

        private void noRange(OWLOntology merged) {
            merged.objectPropertiesInSignature(Imports.EXCLUDED).sorted()
                    .filter(p -> merged.objectPropertyRangeAxioms(p).findAny().isEmpty())
                    .forEach(p -> add(Violation.Kind.NO_RANGE, p.getIRI().toString(), models.declaredBy(p),
                            "property " + n(p.getIRI()) + " has no range"));
            merged.dataPropertiesInSignature(Imports.EXCLUDED).sorted()
                    .filter(p -> merged.dataPropertyRangeAxioms(p).findAny().isEmpty())
                    .forEach(p -> add(Violation.Kind.NO_RANGE, p.getIRI().toString(), models.declaredBy(p),
                            "property " + n(p.getIRI()) + " has no range"));
        }

        /** A property declared by more than one model: one model owns each property. */
        private void shared(OWLOntology merged) {
            if (models.byModel().size() < 2) {
                return;
            }
            Map<String, OWLEntity> seen = new TreeMap<>();
            Stream.concat(merged.objectPropertiesInSignature(Imports.EXCLUDED),
                            merged.dataPropertiesInSignature(Imports.EXCLUDED))
                    .filter(p -> models.declaredBy(p).size() > 1)
                    .forEach(p -> seen.putIfAbsent(p.getIRI().toString(), p));
            seen.forEach((iri, p) -> {
                if (sharedProperties.contains(iri) || DATA_LOCATOR.equals(p.getIRI().getFragment())
                        || iri.endsWith("/" + DATA_LOCATOR)) {
                    return;
                }
                add(Violation.Kind.SHARED_PROPERTY, iri, models.declaredBy(p),
                        "property " + n(p.getIRI()) + " is declared by several models; one model owns it");
            });
        }

        /**
         * Several domain axioms on one property: OWL reads them as the intersection of their
         * expressions, never as their union. Each distinct expression is probed, so a union domain
         * beside a named one is caught too.
         */
        private void domains(OWLOntology merged) {
            merged.objectPropertiesInSignature(Imports.EXCLUDED).sorted().forEach(p -> {
                List<OWLClassExpression> domains = merged.objectPropertyDomainAxioms(p)
                        .map(a -> a.getDomain()).distinct().sorted().toList();
                if (domains.size() > 1) {
                    domainProbe(merged, p, domains, df.getOWLClassAssertionAxiom(
                            df.getOWLObjectSomeValuesFrom(p, df.getOWLThing()), probe()));
                }
            });
            merged.dataPropertiesInSignature(Imports.EXCLUDED).sorted().forEach(p -> {
                List<OWLClassExpression> domains = merged.dataPropertyDomainAxioms(p)
                        .map(a -> a.getDomain()).distinct().sorted().toList();
                if (domains.size() > 1) {
                    domainProbe(merged, p, domains, df.getOWLClassAssertionAxiom(
                            df.getOWLDataSomeValuesFrom(p, df.getTopDatatype()), probe()));
                }
            });
        }

        private OWLNamedIndividual probe() {
            return df.getOWLNamedIndividual(IRI.create(PROBE + "x"));
        }

        /**
         * One fresh individual with some value for the property ({@code ∃p.⊤}, so the probe says
         * nothing about the value and cannot clash with a range): if HermiT types it by every
         * domain expression, the domains are read as their intersection.
         */
        private void domainProbe(OWLOntology merged, OWLEntity p, List<OWLClassExpression> domains,
                OWLAxiom assertion) {
            OWLOntology probe = probeOntology(merged, assertion);
            OWLReasoner reasoner = hermit(probe);
            try {
                if (!reasoner.isConsistent()) {
                    return; // the property can never have a value: reported as unsatisfiable already
                }
                boolean all = domains.stream()
                        .allMatch(d -> reasoner.isEntailed(df.getOWLClassAssertionAxiom(d, probe())));
                if (all) {
                    add(Violation.Kind.DOMAIN_INTERSECTION, p.getIRI().toString(), models.declaredBy(p),
                            "domain of " + n(p.getIRI()) + " is read as the intersection of "
                                    + domains.stream().map(this::render).toList());
                }
            } finally {
                reasoner.dispose();
                models.manager().removeOntology(probe);
            }
        }

        private String render(OWLClassExpression e) {
            if (e.isNamed()) {
                return n(e.asOWLClass().getIRI());
            }
            String text = e.toString();
            for (OWLEntity c : e.signature().toList()) {
                text = text.replace(c.getIRI().toQuotedString(), n(c.getIRI()));
            }
            return text;
        }

        private OWLOntology probeOntology(OWLOntology merged, OWLAxiom extra) {
            try {
                OWLOntology probe = models.manager().createOntology(IRI.create(PROBE + System.nanoTime()));
                models.manager().addAxioms(probe, Stream.concat(merged.axioms(), Stream.of(extra)));
                return probe;
            } catch (OWLOntologyCreationException e) {
                throw new IllegalStateException(e);
            }
        }

        private void hierarchy(OWLOntology merged, Map<String, Mapped> mapped) {
            OWLReasoner reasoner = hermit(merged);
            try {
                for (Mapped sub : mapped.values()) {
                    if (sub.type == null) {
                        continue;
                    }
                    for (Class<?> sup : supertypes(sub.type)) {
                        Mapped up = mapped.get(sup.getName());
                        if (up == null || up.conceptIri.equals(sub.conceptIri)) {
                            continue;
                        }
                        boolean entailed = reasoner.isEntailed(df.getOWLSubClassOfAxiom(
                                df.getOWLClass(IRI.create(sub.conceptIri)), df.getOWLClass(IRI.create(up.conceptIri))));
                        if (!entailed) {
                            add(Violation.Kind.SUBTYPE_NOT_ENTAILED, sub.conceptIri, Set.of(sub.model),
                                    "Java subtype not entailed: " + n(IRI.create(sub.conceptIri)) + " ⊑ "
                                            + n(IRI.create(up.conceptIri)) + " (" + sub.type.getName() + " extends "
                                            + sup.getName() + ")");
                        }
                    }
                }
            } finally {
                reasoner.dispose();
            }
        }

        private static Set<Class<?>> supertypes(Class<?> type) {
            Set<Class<?>> seen = new LinkedHashSet<>();
            Deque<Class<?>> todo = new ArrayDeque<>();
            todo.add(type);
            while (!todo.isEmpty()) {
                Class<?> c = todo.poll();
                if (c.getSuperclass() != null && seen.add(c.getSuperclass())) {
                    todo.add(c.getSuperclass());
                }
                for (Class<?> i : c.getInterfaces()) {
                    if (seen.add(i)) {
                        todo.add(i);
                    }
                }
            }
            return seen;
        }

        private void enums(OWLOntology merged, Map<String, Mapped> mapped) {
            OWLReasoner reasoner = hermit(merged);
            try {
                for (Mapped m : mapped.values()) {
                    if (m.type == null || !m.type.isEnum()) {
                        continue;
                    }
                    long constants = Arrays.stream(m.type.getDeclaredFields()).filter(Field::isEnumConstant).count();
                    long individuals = reasoner.getInstances(df.getOWLClass(IRI.create(m.conceptIri)), false)
                            .entities().count();
                    if (individuals != constants) {
                        add(Violation.Kind.OPEN_ENUM, m.conceptIri, Set.of(m.model), "enum "
                                + n(IRI.create(m.conceptIri)) + " has " + individuals + " individual(s) for "
                                + constants + " constant(s) of " + m.type.getName());
                    }
                }
            } finally {
                reasoner.dispose();
            }
        }

        private record Mapped(String model, String conceptIri, Class<?> type) { }

        /** The mapped Java types of every model that has a binding, keyed by binary name. */
        private Map<String, Mapped> mappedTypes() {
            ObjectMapper json = new ObjectMapper();
            Map<String, Mapped> out = new LinkedHashMap<>();
            for (TBox model : inputs) {
                if (model.binding() == null || model.classes() == null) {
                    javaSkipped.add(model.name() + ": no binding");
                    continue;
                }
                try {
                    for (JsonNode c : json.readTree(model.binding()).path("classes")) {
                        String fqcn = c.path("java").asText();
                        String concept = c.path("baseIri").asText() + c.path("concept").asText();
                        Class<?> type;
                        try {
                            type = load(fqcn, model.classes());
                        } catch (LinkageError e) {
                            javaSkipped.add(model.name() + ": " + fqcn + " cannot be loaded: " + e);
                            continue;
                        }
                        if (type == null) {
                            javaSkipped.add(model.name() + ": " + fqcn + " is not on the class path");
                        } else if (!type.getName().equals(fqcn)) {
                            // The binding named a nested type by its canonical name; the runtime looks
                            // types up by their binary name (Class#getName).
                            add(Violation.Kind.BINDING_NAME, concept, Set.of(model.name()),
                                    "binding name the runtime cannot find: " + fqcn + " (its binary name is "
                                            + type.getName() + ")");
                        }
                        out.put(type == null ? fqcn : type.getName(), new Mapped(model.name(), concept, type));
                    }
                } catch (IOException e) {
                    throw new UncheckedIOException("cannot read the binding of " + model.name(), e);
                }
            }
            return out;
        }

        /**
         * Loads {@code name} as written, then, if it is not a binary name, with each trailing
         * {@code .} turned into {@code $} in turn (a nested type written by its canonical name).
         * A class that is found but cannot be linked throws its {@link LinkageError}.
         */
        private static Class<?> load(String name, ClassLoader loader) {
            String candidate = name;
            while (true) {
                try {
                    return Class.forName(candidate, false, loader);
                } catch (ClassNotFoundException e) {
                    int dot = candidate.lastIndexOf('.');
                    if (dot < 0) {
                        return null;
                    }
                    candidate = candidate.substring(0, dot) + '$' + candidate.substring(dot + 1);
                }
            }
        }
    }
}
