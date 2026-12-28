// SPDX-License-Identifier: Apache-2.0
package ai.metaagentic.semantic.processor;

import ai.metaagentic.semantic.annotation.OntologyMapping;
import ai.metaagentic.semantic.annotation.OntologyPropertyMapping;
import ai.metaagentic.semantic.annotation.SemanticId;
import ai.metaagentic.semantic.annotation.SemanticModel;
import ai.metaagentic.semantic.annotation.SemanticUnit;
import ai.metaagentic.semantic.annotation.SemanticUnits;
import java.io.IOException;
import java.io.Writer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Pattern;
import javax.annotation.processing.AbstractProcessor;
import javax.annotation.processing.Filer;
import javax.annotation.processing.Messager;
import javax.annotation.processing.RoundEnvironment;
import javax.lang.model.SourceVersion;
import javax.lang.model.element.Element;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.Modifier;
import javax.lang.model.element.PackageElement;
import javax.lang.model.element.TypeElement;
import javax.lang.model.element.VariableElement;
import javax.lang.model.type.DeclaredType;
import javax.lang.model.type.TypeKind;
import javax.lang.model.type.TypeMirror;
import javax.tools.Diagnostic;
import javax.tools.FileObject;
import javax.tools.StandardLocation;

/**
 * Compile-time JSR 269 processor that turns {@link OntologyMapping} /
 * {@link OntologyPropertyMapping} markers into two build-time artifacts:
 *
 * <ol>
 *   <li>{@code META-INF/semantic/tbox.ttl} — a PURE ontology schema with no Java FQNs or
 *       external-ontology references (fixes D1/D3).</li>
 *   <li>{@code META-INF/semantic/binding.json} — a PRIVATE Jackson-readable sidecar that
 *       maps Java FQCNs to ontology concepts (fixes D4); the runtime registry loads this,
 *       never the TBox itself, for the Java&#8596;SSO binding.</li>
 * </ol>
 *
 * <p>The processor is strict: blank {@code value()}, external URIs in {@code value()},
 * property mappings outside an {@code @OntologyMapping} type, or an
 * {@code @OntologyMapping} type with no {@code @SemanticModel} in scope all produce
 * compile errors.
 *
 * <p>What the TBox says follows the emission rules, one constant each in
 * {@link EmissionRule}: a union domain, subclass and
 * disjointness axioms from the Java type hierarchy, a range on every property, closed
 * enums, one kind per property, plain local names, and binary names in the binding. A
 * compilation with an error writes neither artefact.
 */
public class TBoxProcessor extends AbstractProcessor {

    /** Canonical path for the pure TBox artifact (class-output relative). */
    public static final String TBOX_RESOURCE = "META-INF/semantic/tbox.ttl";

    /** Canonical path for the private binding sidecar (class-output relative). */
    public static final String BINDING_RESOURCE = "META-INF/semantic/binding.json";

    private static final String OWL_NS  = "http://www.w3.org/2002/07/owl#";
    private static final String RDF_NS  = "http://www.w3.org/1999/02/22-rdf-syntax-ns#";
    private static final String RDFS_NS = "http://www.w3.org/2000/01/rdf-schema#";

    /** Known external ontology hosts rejected in @OntologyMapping.value(). */
    private static final List<String> EXTERNAL_HOSTS = List.of(
            "qudt.org", "esa.int", "w3.org/ns/sosa", "sweetontology");

    /**
     * Local name of the property the ABox writes for a {@code @DataLocator} field. It is
     * declared under the base IRI of each type that has such a field, so the address is
     * the user's.
     */
    static final String DATA_LOCATOR_LOCAL_NAME = "hasDataLocator";

    /**
     * A plain local name: letters and digits of any script, '_', '-', '.'; it cannot leave
     * the IRI it is appended to (LOCAL_NAME_ONLY).
     */
    private static final Pattern LOCAL_NAME = Pattern.compile("[\\p{L}_][\\p{L}\\p{N}_.-]*");

    /** Characters an IRI must not hold (RFC 3987 excludes them; Turtle cannot write them in {@code <>}). */
    private static final Pattern IRI_FORBIDDEN = Pattern.compile("[\\s<>\"{}|^`\\\\]");

    /** Accumulated class bindings across processing rounds, keyed by binary name. */
    private final Map<String, ClassRecord> classes = new TreeMap<>();

    /** Each property IRI's kind in this module, to refuse a second kind (KIND_CONFLICT_ERROR). */
    private final Map<String, OntologyPropertyMapping.Kind> propertyKinds = new HashMap<>();

    @Override
    public Set<String> getSupportedAnnotationTypes() {
        return Set.of(
                OntologyMapping.class.getCanonicalName(),
                OntologyPropertyMapping.class.getCanonicalName(),
                SemanticUnit.class.getCanonicalName(),
                SemanticUnits.class.getCanonicalName(),
                SemanticId.class.getCanonicalName());
    }

    @Override
    public SourceVersion getSupportedSourceVersion() {
        return SourceVersion.latestSupported();
    }

    @Override
    public boolean process(Set<? extends TypeElement> annotations, RoundEnvironment roundEnv) {
        Messager msg = processingEnv.getMessager();

        for (Element element : roundEnv.getElementsAnnotatedWith(OntologyMapping.class)) {
            if (!(element instanceof TypeElement type)) {
                continue;
            }
            OntologyMapping mapping = type.getAnnotation(OntologyMapping.class);
            // Never null: getElementsAnnotatedWith(OntologyMapping.class) returned this element.
            //noinspection DataFlowIssue
            String localName = mapping.value().trim();

            if (localName.isEmpty()) {
                msg.printMessage(Diagnostic.Kind.ERROR,
                        "@OntologyMapping requires a non-blank value()", type);
                continue;
            }
            if (containsExternalRef(localName)) {
                msg.printMessage(Diagnostic.Kind.ERROR,
                        "@OntologyMapping.value() must be a local concept name, not an external URI. "
                        + "Cross-vocabulary mapping belongs in a separate alignment file.", type);
                continue;
            }
            if (!LOCAL_NAME.matcher(localName).matches()) {
                msg.printMessage(Diagnostic.Kind.ERROR, "@OntologyMapping.value() '" + localName
                        + "' is not a plain local name (letters, digits, '_', '-', '.')", type);
                continue;
            }

            String baseIri = resolveBaseIri(type, msg);
            if (baseIri == null) {
                continue; // error already reported
            }

            // BINARY_NAME_BINDING: the runtime looks a type up by Class#getName().
            String fqcn = processingEnv.getElementUtils().getBinaryName(type).toString();
            String conceptIri = baseIri + localName;
            ClassRecord cr = classes.computeIfAbsent(fqcn, k -> new ClassRecord(fqcn, conceptIri, baseIri));
            cr.superConcepts.addAll(nearestMappedSupertypes(type));
            recordSealedSubtypes(type, cr, msg);
            if (type.getKind() == ElementKind.ENUM) {
                recordEnumIndividuals(type, cr, localName, msg);
            }

            // Scan enclosed fields
            for (Element enclosed : type.getEnclosedElements()) {
                if (enclosed.getKind() != ElementKind.FIELD) {
                    continue;
                }
                VariableElement field = (VariableElement) enclosed;

                // @SemanticId can appear on any field (with or without @OntologyPropertyMapping)
                if (field.getAnnotation(SemanticId.class) != null) {
                    cr.idFields.add(field.getSimpleName().toString());
                }

                OntologyPropertyMapping prop = field.getAnnotation(OntologyPropertyMapping.class);
                if (prop == null) {
                    continue;
                }
                String propLocalName = prop.value().trim();
                if (propLocalName.isEmpty()) {
                    msg.printMessage(Diagnostic.Kind.ERROR,
                            "@OntologyPropertyMapping requires a non-blank value()", field);
                    continue;
                }
                if (containsExternalRef(propLocalName) || !LOCAL_NAME.matcher(propLocalName).matches()) {
                    msg.printMessage(Diagnostic.Kind.ERROR, "@OntologyPropertyMapping.value() '"
                            + propLocalName + "' is not a plain local name; cross-vocabulary mapping "
                            + "belongs in a separate alignment file", field);
                    continue;
                }

                // Determine kind
                OntologyPropertyMapping.Kind kind = prop.kind();
                if (kind == OntologyPropertyMapping.Kind.INFER) {
                    kind = inferKind(field.asType());
                }

                String propIri = baseIri + propLocalName;
                // KIND_CONFLICT_ERROR: one IRI, one kind.
                OntologyPropertyMapping.Kind seen = propertyKinds.putIfAbsent(propIri, kind);
                if (seen != null && seen != kind) {
                    msg.printMessage(Diagnostic.Kind.ERROR, "property " + propIri + " is declared "
                            + seen + " elsewhere in this module and " + kind + " here; one property "
                            + "IRI has one kind (OWL 2 DL forbids punning an object and a datatype property)",
                            field);
                    continue;
                }

                String range = rangeOf(field, kind, msg);
                if (range == null) {
                    continue; // error already reported
                }

                // EMBEDDED_PART_BINDING: only an object property has a part to write.
                if (prop.embedded() && kind != OntologyPropertyMapping.Kind.OBJECT) {
                    msg.printMessage(Diagnostic.Kind.ERROR, "property " + propIri + " is embedded but is "
                            + "not an object property; only the target of an object property can be "
                            + "written as a part of its owner", field);
                    continue;
                }

                // Pick up @SemanticUnit if present
                String unit = null;
                SemanticUnit su = field.getAnnotation(SemanticUnit.class);
                if (su != null) {
                    unit = su.value().trim();
                }
                // @DataLocator flag
                boolean isLocator = field.getAnnotation(
                        ai.metaagentic.semantic.annotation.DataLocator.class) != null;

                cr.properties.put(field.getSimpleName().toString(),
                        new PropertyRecord(propLocalName, kind, unit, isLocator, range, prop.embedded()));
            }
        }

        // Catch property markers on fields whose enclosing type is not mapped
        for (Element element : roundEnv.getElementsAnnotatedWith(OntologyPropertyMapping.class)) {
            Element enclosing = element.getEnclosingElement();
            if (enclosing instanceof TypeElement type
                    && type.getAnnotation(OntologyMapping.class) == null) {
                msg.printMessage(Diagnostic.Kind.ERROR,
                        "@OntologyPropertyMapping must be inside an @OntologyMapping type", element);
            }
        }

        if (roundEnv.processingOver() && !classes.isEmpty() && !roundEnv.errorRaised()) {
            Filer filer = processingEnv.getFiler();
            writeResource(filer, msg, TBOX_RESOURCE, renderTBox());
            writeResource(filer, msg, BINDING_RESOURCE, renderBinding());
        }
        return true;
    }

    // ── Hierarchy, sealed types and enums ─────────────────────────────────────

    /** SUBCLASS_OF_MAPPED_SUPERTYPE: the nearest mapped ancestors, through unmapped ones. */
    private Set<String> nearestMappedSupertypes(TypeElement type) {
        Set<String> out = new TreeSet<>();
        Deque<TypeMirror> todo = new ArrayDeque<>(
                processingEnv.getTypeUtils().directSupertypes(type.asType()));
        Set<String> visited = new HashSet<>();
        while (!todo.isEmpty()) {
            TypeMirror t = todo.poll();
            if (!(t instanceof DeclaredType dt) || !(dt.asElement() instanceof TypeElement sup)) {
                continue;
            }
            if (!visited.add(sup.getQualifiedName().toString())) {
                continue;
            }
            String concept = conceptIriOf(sup);
            if (concept != null) {
                out.add(concept);
            } else {
                todo.addAll(processingEnv.getTypeUtils().directSupertypes(t));
            }
        }
        return out;
    }

    /**
     * DISJOINT_SEALED_SUBTYPES: the mapped permitted subtypes of a sealed type, disjoint only
     * where Java makes them so. Two classes (records, enums, classes) neither of which
     * extends the other share no instance, by single inheritance; an interface may be
     * implemented alongside a sibling, and a subtype may extend a sibling, so a group with
     * either emits no disjointness at all.
     */
    private void recordSealedSubtypes(TypeElement type, ClassRecord cr, Messager msg) {
        if (!type.getModifiers().contains(Modifier.SEALED)) {
            return;
        }
        javax.lang.model.util.Types types = processingEnv.getTypeUtils();
        Map<String, String> byConcept = new TreeMap<>();
        List<TypeElement> mapped = new ArrayList<>();
        for (TypeMirror permitted : type.getPermittedSubclasses()) {
            if (!(permitted instanceof DeclaredType dt) || !(dt.asElement() instanceof TypeElement sub)) {
                continue;
            }
            String concept = conceptIriOf(sub);
            if (concept == null) {
                continue;
            }
            String previous = byConcept.putIfAbsent(concept, sub.getSimpleName().toString());
            if (previous != null) {
                msg.printMessage(Diagnostic.Kind.ERROR, "permitted subtypes " + previous + " and "
                        + sub.getSimpleName() + " of sealed " + type.getSimpleName() + " both map to "
                        + concept + "; the permitted subtypes of a sealed type are disjoint, so each "
                        + "needs its own concept", type);
            }
            mapped.add(sub);
        }
        boolean exclusive = mapped.stream().noneMatch(t -> t.getKind().isInterface());
        for (TypeElement a : mapped) {
            for (TypeElement b : mapped) {
                if (a != b && types.isSubtype(types.erasure(a.asType()), types.erasure(b.asType()))) {
                    exclusive = false;
                }
            }
        }
        if (exclusive && byConcept.size() >= 2) {
            cr.disjointSubtypes = new ArrayList<>(byConcept.keySet());
        }
    }

    /** ENUM_INDIVIDUALS: one named individual per constant. */
    private static void recordEnumIndividuals(TypeElement type, ClassRecord cr, String localName,
            Messager msg) {
        for (Element e : type.getEnclosedElements()) {
            if (e.getKind() != ElementKind.ENUM_CONSTANT) {
                continue;
            }
            String individual = localName + "_" + e.getSimpleName();
            if (!LOCAL_NAME.matcher(individual).matches()) {
                msg.printMessage(Diagnostic.Kind.ERROR, "enum constant " + e.getSimpleName()
                        + " does not make a plain local name for its individual", e);
                continue;
            }
            cr.individuals.put(e.getSimpleName().toString(), individual);
        }
    }

    // ── Ranges ──────────────────────────────────────────────────────────────

    /** OBJECT_RANGE / DATATYPE_RANGE: the range IRI, or null after reporting an error. */
    private String rangeOf(VariableElement field, OntologyPropertyMapping.Kind kind, Messager msg) {
        TypeMirror type = bound(field.asType());
        TypeMirror inspected = type instanceof DeclaredType dt
                ? bound(elementTypeIfContainer(dt).orElse(type)) : type;
        if (kind == OntologyPropertyMapping.Kind.OBJECT) {
            String concept = inspected instanceof DeclaredType dt
                    && dt.asElement() instanceof TypeElement target ? conceptIriOf(target) : null;
            if (concept == null) {
                msg.printMessage(Diagnostic.Kind.ERROR, "object property field '" + field.getSimpleName()
                        + "' must hold an @OntologyMapping type (or a collection or map of one), so the "
                        + "property has a range; a value that is not a concept is a datatype property",
                        field);
            }
            return concept;
        }
        inspected = wrappedValue(inspected);
        String javaName = inspected.getKind().isPrimitive()
                ? inspected.getKind().name().toLowerCase(java.util.Locale.ROOT)
                : processingEnv.getTypeUtils().erasure(inspected).toString();
        return XsdDatatypes.forJavaType(javaName);
    }

    /**
     * DATATYPE_RANGE: a value object that is a record of one component, and is not itself mapped, is
     * that component (an {@code Apid(int)} is an {@code xsd:int}); the ABox writes the component, not
     * the record's {@code toString()}.
     */
    private TypeMirror wrappedValue(TypeMirror type) {
        TypeMirror current = type;
        for (int depth = 0; depth < 4; depth++) {
            if (!(current instanceof DeclaredType dt) || !(dt.asElement() instanceof TypeElement te)
                    || te.getKind() != ElementKind.RECORD || te.getAnnotation(OntologyMapping.class) != null
                    || te.getRecordComponents().size() != 1) {
                break;
            }
            TypeMirror inner = te.getRecordComponents().get(0).asType();
            if (inner.getKind() == javax.lang.model.type.TypeKind.ARRAY || (inner instanceof DeclaredType id
                    && elementTypeIfContainer(id).isPresent())) {
                break; // a container stays inside its record, as the ABox writes it
            }
            current = inner;
        }
        return current;
    }

    /** The concept IRI of a mapped type, or null when it is not mapped or has no base IRI in scope. */
    private String conceptIriOf(TypeElement type) {
        OntologyMapping m = type.getAnnotation(OntologyMapping.class);
        if (m == null || m.value().isBlank()) {
            return null;
        }
        String base = resolveBaseIri(type, null);
        return base == null ? null : base + m.value().trim();
    }

    // ── Base-IRI resolution ─────────────────────────────────────────────────

    /** Whether a base IRI is absolute, with an {@code http} or {@code https} scheme and a host. */
    static boolean isAbsoluteHttpIri(String iri) {
        if (IRI_FORBIDDEN.matcher(iri).find()) {
            return false;
        }
        try {
            java.net.URI uri = new java.net.URI(iri);
            String scheme = uri.getScheme();
            return uri.isAbsolute()
                    && ("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme))
                    && uri.getHost() != null && !uri.getHost().isBlank();
        } catch (java.net.URISyntaxException e) {
            return false;
        }
    }

    private String resolveBaseIri(TypeElement type, Messager msg) {
        // Walk from the type's package outward until we find @SemanticModel
        PackageElement pkg = processingEnv.getElementUtils().getPackageOf(type);
        while (pkg != null && !pkg.isUnnamed()) {
            SemanticModel sm = pkg.getAnnotation(SemanticModel.class);
            if (sm != null) {
                String iri = sm.baseIri().trim();
                if (IRI_FORBIDDEN.matcher(iri).find()) {
                    report(msg, "@SemanticModel.baseIri() holds a character an IRI cannot (space, <, >, \", "
                            + "{, }, |, ^, `, \\)", type);
                    return null;
                }
                if (!isAbsoluteHttpIri(iri)) {
                    report(msg, "@SemanticModel.baseIri() must be an absolute http or https IRI with a host, "
                            + "for example \"https://example.org/library#\"; got \"" + iri + "\"", type);
                    return null;
                }
                if (!iri.endsWith("#") && !iri.endsWith("/")) {
                    report(msg, "@SemanticModel.baseIri() must end with '#' or '/'", type);
                    return null;
                }
                return iri;
            }
            // Walk up: parent package
            String pkgName = pkg.getQualifiedName().toString();
            int dot = pkgName.lastIndexOf('.');
            if (dot < 0) {
                break;
            }
            pkg = processingEnv.getElementUtils()
                    .getPackageElement(pkgName.substring(0, dot));
        }
        report(msg, "No @SemanticModel base IRI in scope for " + type.getQualifiedName()
                + "; declare one in package-info.java", type);
        return null;
    }

    /** Reports an error, or stays quiet when {@code msg} is null (a lookup, not a check). */
    private static void report(Messager msg, String text, Element at) {
        if (msg != null) {
            msg.printMessage(Diagnostic.Kind.ERROR, text, at);
        }
    }

    // ── Kind inference ──────────────────────────────────────────────────────

    /**
     * The declared type a type variable or wildcard stands for: its (extends) upper bound,
     * {@code Object} for an unbounded wildcard; any other type unchanged.
     */
    private TypeMirror bound(TypeMirror type) {
        TypeMirror t = type;
        for (int guard = 0; guard < 8; guard++) {
            if (t instanceof javax.lang.model.type.TypeVariable tv) {
                t = tv.getUpperBound();
            } else if (t instanceof javax.lang.model.type.WildcardType wt) {
                t = wt.getExtendsBound() != null ? wt.getExtendsBound()
                        : processingEnv.getElementUtils().getTypeElement("java.lang.Object").asType();
            } else if (t instanceof javax.lang.model.type.IntersectionType it) {
                // T extends A & B: the first mapped bound, else the first bound.
                t = it.getBounds().stream().<TypeMirror>map(b -> b)
                        .filter(b -> b instanceof DeclaredType d && d.asElement().getAnnotation(OntologyMapping.class) != null)
                        .findFirst().orElse(it.getBounds().get(0));
            } else {
                return t;
            }
        }
        return t;
    }

    private OntologyPropertyMapping.Kind inferKind(TypeMirror rawFieldType) {
        TypeMirror fieldType = bound(rawFieldType);
        if (fieldType.getKind() != TypeKind.DECLARED) {
            return OntologyPropertyMapping.Kind.DATATYPE;
        }
        // Unwrap one level of container generics so kind=INFER on a Collection/Map of a
        // mapped type resolves to OBJECT rather than silently DATATYPE: for a
        // Collection<E> the element type E is inspected; for a Map<K,V> the value type V.
        DeclaredType declared = (DeclaredType) fieldType;
        TypeMirror inspected = bound(elementTypeIfContainer(declared).orElse(declared));
        if (inspected.getKind() != TypeKind.DECLARED) {
            return OntologyPropertyMapping.Kind.DATATYPE;
        }
        TypeElement el = (TypeElement) ((DeclaredType) inspected).asElement();
        return el.getAnnotation(OntologyMapping.class) != null
                ? OntologyPropertyMapping.Kind.OBJECT
                : OntologyPropertyMapping.Kind.DATATYPE;
    }

    /**
     * If {@code declared} is a {@code java.util.Collection} (element type), a
     * {@code java.util.Map} (value type) or a {@code java.util.Optional} (its type), returns
     * that type argument; otherwise empty.
     */
    private java.util.Optional<TypeMirror> elementTypeIfContainer(DeclaredType declared) {
        java.util.List<? extends TypeMirror> args = declared.getTypeArguments();
        if (args.isEmpty()) {
            return java.util.Optional.empty();
        }
        javax.lang.model.util.Types types = processingEnv.getTypeUtils();
        javax.lang.model.util.Elements elements = processingEnv.getElementUtils();
        TypeMirror erasure = types.erasure(declared);
        TypeElement mapEl = elements.getTypeElement("java.util.Map");
        if (mapEl != null && types.isAssignable(erasure, types.erasure(mapEl.asType()))) {
            return java.util.Optional.of(args.get(args.size() - 1));
        }
        TypeElement optionalEl = elements.getTypeElement("java.util.Optional");
        if (optionalEl != null && types.isSameType(erasure, types.erasure(optionalEl.asType()))) {
            return java.util.Optional.of(args.get(0));
        }
        TypeElement collEl = elements.getTypeElement("java.util.Collection");
        if (collEl != null && types.isAssignable(erasure, types.erasure(collEl.asType()))) {
            return java.util.Optional.of(args.get(0));
        }
        return java.util.Optional.empty();
    }

    // ── External-URI guard ──────────────────────────────────────────────────

    private static boolean containsExternalRef(String value) {
        if (value.contains("://")) {
            return true;
        }
        String lower = value.toLowerCase();
        for (String host : EXTERNAL_HOSTS) {
            if (lower.contains(host)) {
                return true;
            }
        }
        return false;
    }

    // ── Artifact rendering ──────────────────────────────────────────────────

    private String renderTBox() {
        // Fold the class records into concepts and properties: several Java types may map
        // to one concept, and a property's domain and range are over every class using it.
        Map<String, ConceptOut> concepts = new TreeMap<>();
        Map<String, PropertyOut> properties = new TreeMap<>();
        Set<String> locatorBases = new TreeSet<>();
        for (ClassRecord cr : classes.values()) {
            ConceptOut c = concepts.computeIfAbsent(cr.conceptIri, k -> new ConceptOut());
            c.supers.addAll(cr.superConcepts);
            if (cr.disjointSubtypes != null) {
                c.disjointGroups.add(cr.disjointSubtypes);
            }
            cr.individuals.values().forEach(i -> c.individuals.add(cr.baseIri + i));
            for (PropertyRecord pr : cr.properties.values()) {
                PropertyOut p = properties.computeIfAbsent(cr.baseIri + pr.localName,
                        k -> new PropertyOut(pr.kind));
                p.domains.add(cr.conceptIri);
                p.ranges.add(pr.range);
                if (pr.isDataLocator) {
                    locatorBases.add(cr.baseIri);
                }
            }
        }

        StringBuilder ttl = new StringBuilder();
        ttl.append("@prefix owl:  <").append(OWL_NS).append("> .\n");
        ttl.append("@prefix rdf:  <").append(RDF_NS).append("> .\n");
        ttl.append("@prefix rdfs: <").append(RDFS_NS).append("> .\n");
        ttl.append("@prefix xsd:  <").append(XsdDatatypes.XSD).append("> .\n");
        ttl.append('\n');

        for (Map.Entry<String, ConceptOut> e : concepts.entrySet()) {
            String c = iri(e.getKey());
            ConceptOut out = e.getValue();
            ttl.append(c).append(" a owl:Class .\n");
            for (String sup : out.supers) {
                ttl.append(c).append(" rdfs:subClassOf ").append(iri(sup)).append(" .\n");
            }
            if (!out.individuals.isEmpty()) {
                ttl.append(c).append(" rdfs:subClassOf [ a owl:Class ; owl:oneOf ")
                        .append(list(out.individuals)).append(" ] .\n");
                for (String i : out.individuals) {
                    ttl.append(iri(i)).append(" a owl:NamedIndividual , ").append(c).append(" .\n");
                }
                if (out.individuals.size() > 1) {
                    ttl.append("[] a owl:AllDifferent ; owl:distinctMembers ")
                            .append(list(out.individuals)).append(" .\n");
                }
            }
            for (List<String> group : out.disjointGroups) {
                ttl.append("[] a owl:AllDisjointClasses ; owl:members ").append(list(group)).append(" .\n");
            }
            ttl.append('\n');
        }

        for (Map.Entry<String, PropertyOut> e : properties.entrySet()) {
            PropertyOut p = e.getValue();
            boolean object = p.kind == OntologyPropertyMapping.Kind.OBJECT;
            ttl.append(iri(e.getKey())).append(" a ")
                    .append(object ? "owl:ObjectProperty" : "owl:DatatypeProperty").append(" ;\n");
            ttl.append("    rdfs:domain ").append(classOrUnion(p.domains)).append(" ;\n");
            ttl.append("    rdfs:range ").append(object ? classOrUnion(p.ranges) : datatypeOrUnion(p.ranges))
                    .append(" .\n\n");
        }

        // DATA_LOCATOR_DECLARATION: the ABox writes {base}hasDataLocator for a locator field,
        // under the base IRI of the type that declares it.
        for (String base : locatorBases) {
            String locator = base + DATA_LOCATOR_LOCAL_NAME;
            if (!properties.containsKey(locator)) {
                ttl.append(iri(locator)).append(" a owl:DatatypeProperty ;\n")
                        .append("    rdfs:range ").append(iri(XsdDatatypes.STRING)).append(" .\n");
            }
        }
        return ttl.toString();
    }

    private static String iri(String iri) {
        return "<" + iri + ">";
    }

    private static String list(java.util.Collection<String> iris) {
        StringBuilder sb = new StringBuilder("(");
        iris.forEach(i -> sb.append(' ').append(iri(i)));
        return sb.append(" )").toString();
    }

    /** UNION_DOMAIN / OBJECT_RANGE: one class, or the union of several. */
    private static String classOrUnion(Set<String> classIris) {
        return classIris.size() == 1 ? iri(classIris.iterator().next())
                : "[ a owl:Class ; owl:unionOf " + list(classIris) + " ]";
    }

    /** DATATYPE_RANGE: one datatype, or the datatype union of several. */
    private static String datatypeOrUnion(Set<String> datatypes) {
        return datatypes.size() == 1 ? iri(datatypes.iterator().next())
                : "[ a rdfs:Datatype ; owl:unionOf " + list(datatypes) + " ]";
    }

    private String renderBinding() {
        // Each class carries its own baseIri: a compilation may hold several models.
        StringBuilder json = new StringBuilder();
        json.append("{\n");
        json.append("  \"version\": 1,\n");
        json.append("  \"classes\": [\n");

        List<ClassRecord> sorted = new ArrayList<>(classes.values());
        for (int i = 0; i < sorted.size(); i++) {
            ClassRecord cr = sorted.get(i);
            json.append("    {\n");
            json.append("      \"java\": ").append(jsonString(cr.fqcn)).append(",\n");
            json.append("      \"concept\": ").append(jsonString(
                    cr.conceptIri.startsWith(cr.baseIri)
                    ? cr.conceptIri.substring(cr.baseIri.length())
                    : cr.conceptIri)).append(",\n");
            json.append("      \"baseIri\": ").append(jsonString(cr.baseIri)).append(",\n");
            // COMPOSITE_ID_BINDING: one id field keeps the "idField" entry; several are listed
            // in declaration order, and their values joined are the instance id.
            if (cr.idFields.size() == 1) {
                json.append("      \"idField\": ").append(jsonString(cr.idFields.get(0))).append(",\n");
            } else if (cr.idFields.size() > 1) {
                json.append("      \"idFields\": [");
                for (int k = 0; k < cr.idFields.size(); k++) {
                    json.append(k == 0 ? "" : ", ").append(jsonString(cr.idFields.get(k)));
                }
                json.append("],\n");
            }
            if (!cr.individuals.isEmpty()) {
                json.append("      \"individuals\": {");
                List<Map.Entry<String, String>> inds = new ArrayList<>(cr.individuals.entrySet());
                for (int k = 0; k < inds.size(); k++) {
                    json.append(k == 0 ? "\n" : ",\n").append("        ")
                            .append(jsonString(inds.get(k).getKey())).append(": ")
                            .append(jsonString(inds.get(k).getValue()));
                }
                json.append("\n      },\n");
            }
            json.append("      \"properties\": [\n");
            List<Map.Entry<String, PropertyRecord>> props =
                    new ArrayList<>(cr.properties.entrySet());
            for (int j = 0; j < props.size(); j++) {
                Map.Entry<String, PropertyRecord> pe = props.get(j);
                PropertyRecord pr = pe.getValue();
                json.append("        {\n");
                json.append("          \"field\": ").append(jsonString(pe.getKey())).append(",\n");
                json.append("          \"property\": ").append(jsonString(pr.localName)).append(",\n");
                json.append("          \"kind\": ").append(jsonString(pr.kind.name()));
                if (pr.kind == OntologyPropertyMapping.Kind.DATATYPE) {
                    json.append(",\n          \"datatype\": ").append(jsonString(pr.range));
                }
                if (pr.unit != null) {
                    json.append(",\n          \"unit\": ").append(jsonString(pr.unit));
                }
                if (pr.isDataLocator) {
                    json.append(",\n          \"dataLocator\": true");
                }
                if (pr.embedded) {
                    json.append(",\n          \"embedded\": true");
                }
                json.append("\n        }");
                if (j < props.size() - 1) {
                    json.append(",");
                }
                json.append("\n");
            }
            json.append("      ]\n");
            json.append("    }");
            if (i < sorted.size() - 1) {
                json.append(",");
            }
            json.append("\n");
        }
        json.append("  ]\n");
        json.append("}\n");
        return json.toString();
    }

    // ── File output ─────────────────────────────────────────────────────────

    private static void writeResource(Filer filer, Messager msg, String path, String content) {
        try {
            // Package arg must be "" and full relative path goes as the 3rd arg
            // to avoid the slashed-path Filer bug.
            FileObject file = filer.createResource(StandardLocation.CLASS_OUTPUT, "", path);
            try (Writer w = file.openWriter()) {
                w.write(content);
            }
        } catch (IOException e) {
            msg.printMessage(Diagnostic.Kind.ERROR,
                    "Failed to write " + path + ": " + e.getMessage());
        }
    }

    // ── JSON helpers ─────────────────────────────────────────────────────────

    private static String jsonString(String value) {
        StringBuilder sb = new StringBuilder(value.length() + 2);
        sb.append('"');
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '\\' -> sb.append("\\\\");
                case '"'  -> sb.append("\\\"");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                default   -> sb.append(c);
            }
        }
        return sb.append('"').toString();
    }

    // ── Internal model ───────────────────────────────────────────────────────

    private static final class ClassRecord {
        final String fqcn;
        final String conceptIri;
        final String baseIri;
        /** The {@code @SemanticId} fields, in declaration order. */
        final List<String> idFields = new ArrayList<>();
        final Map<String, PropertyRecord> properties = new TreeMap<>();
        final Set<String> superConcepts = new TreeSet<>();
        /** Enum constant name → individual local name, in declaration order. */
        final Map<String, String> individuals = new java.util.LinkedHashMap<>();
        List<String> disjointSubtypes;

        ClassRecord(String fqcn, String conceptIri, String baseIri) {
            this.fqcn = fqcn;
            this.conceptIri = conceptIri;
            this.baseIri = baseIri;
        }
    }

    private record PropertyRecord(
            String localName,
            OntologyPropertyMapping.Kind kind,
            String unit,
            boolean isDataLocator,
            String range,
            boolean embedded) {
    }

    private static final class ConceptOut {
        final Set<String> supers = new TreeSet<>();
        final Set<String> individuals = new java.util.LinkedHashSet<>();
        final List<List<String>> disjointGroups = new ArrayList<>();
    }

    private static final class PropertyOut {
        final OntologyPropertyMapping.Kind kind;
        final Set<String> domains = new TreeSet<>();
        final Set<String> ranges = new TreeSet<>();

        PropertyOut(OntologyPropertyMapping.Kind kind) {
            this.kind = kind;
        }
    }
}
