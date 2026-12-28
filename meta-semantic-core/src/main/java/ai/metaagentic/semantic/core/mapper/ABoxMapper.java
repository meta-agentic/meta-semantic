// SPDX-License-Identifier: Apache-2.0
package ai.metaagentic.semantic.core.mapper;

import ai.metaagentic.semantic.units.UnitVocabulary;
import ai.metaagentic.semantic.core.binding.ClassBinding;
import ai.metaagentic.semantic.core.binding.PropertyBinding;
import ai.metaagentic.semantic.core.binding.PropertyKind;
import ai.metaagentic.semantic.core.registry.TBoxRegistry;
import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.apache.jena.datatypes.RDFDatatype;
import org.apache.jena.datatypes.TypeMapper;
import org.apache.jena.datatypes.xsd.XSDDatatype;
import org.apache.jena.rdf.model.Model;
import org.apache.jena.rdf.model.ModelFactory;
import org.apache.jena.rdf.model.Resource;
import org.apache.jena.vocabulary.RDF;

/**
 * Translates an annotated Java domain entity into a Jena ABox {@link Model}.
 *
 * <p>The mapping is fully binding-driven (from {@link TBoxRegistry}); no annotations are
 * read at runtime. The mapper
 * performs <em>no file IO</em> — it is a pure function of its injected dependencies
 *.
 *
 * <p>Instance addresses are minted by {@link InstanceIri} as
 * {@code {instance base}{scope}/{entity id}}, under the base you configure and the scope you pass.
 * Object-property target ids are resolved via the binding's id fields ({@link #instanceId}) —
 * no ad-hoc {@code getId()} method reflection.
 */
public class ABoxMapper {

    /** QUDT namespace for unit and numeric-value properties. */
    private static final String QUDT_NS = "http://qudt.org/schema/qudt/";
    private static final String QUDT_HAS_UNIT    = QUDT_NS + "hasUnit";
    private static final String QUDT_NUMERIC_VAL = QUDT_NS + "numericValue";

    /**
     * Local name of the property a data locator is written with, under the base IRI of the type
     * that declares the field, as the processor declares it.
     */
    private static final String DATA_LOCATOR_LOCAL_NAME = "hasDataLocator";

    /** Joins the parts of a composite instance id: {@code type@version}. */
    private static final String ID_SEPARATOR = "@";

    /** How deep embedded parts are written; a part nested deeper is linked, not described. */
    private static final int MAX_EMBED_DEPTH = 4;

    /** How deep an id may sit inside wrappers; deeper is treated as no id. */
    private static final int MAX_ID_NESTING = 4;

    private static final System.Logger LOG = System.getLogger(ABoxMapper.class.getName());

    private final TBoxRegistry registry;
    private final UnitVocabulary unitVocabulary;
    private final InstanceIri instances;

    /**
     * @param registry       the binding the processor wrote, which says how each type maps
     * @param unitVocabulary the unit table, for {@code @SemanticUnit} fields
     * @param instances      the minter of instance addresses, which holds the instance base
     */
    public ABoxMapper(TBoxRegistry registry, UnitVocabulary unitVocabulary, InstanceIri instances) {
        this.registry = Objects.requireNonNull(registry, "registry must not be null");
        this.unitVocabulary = Objects.requireNonNull(unitVocabulary, "unitVocabulary must not be null");
        this.instances = Objects.requireNonNull(instances, "instances must not be null");
    }

    /**
     * Maps a domain entity to an ABox {@link Model} using the binding-driven context.
     *
     * @param entity  the domain entity; must not be null
     * @param context the scope and the entity id; must not be null
     * @return a Jena model for this entity (possibly empty if unmapped)
     */
    public Model mapToGraph(Object entity, InstanceContext context) {
        Objects.requireNonNull(entity, "entity must not be null");
        Objects.requireNonNull(context, "context must not be null");
        Model aBox = ModelFactory.createDefaultModel();
        String fqcn = entity.getClass().getName();
        Optional<ClassBinding> bindingOpt = registry.bindingFor(fqcn);
        if (bindingOpt.isEmpty()) {
            return aBox; // not semantically mapped → empty graph
        }
        describe(aBox, entity, bindingOpt.get(),
                instances.of(context.scope(), context.entityId()), context, 0);
        return aBox;
    }

    /**
     * Writes one instance: its type and its mapped properties. An embedded part is written
     * through here again, under its owner's IRI, one level deeper.
     */
    private void describe(Model aBox, Object entity, ClassBinding cb, String instanceIri,
            InstanceContext context, int depth) {
        String fqcn = entity.getClass().getName();
        Resource instance = aBox.createResource(instanceIri);
        instance.addProperty(RDF.type, aBox.createResource(cb.baseIri() + cb.concept()));

        for (PropertyBinding pb : cb.properties()) {
            Object value = readField(entity, pb.field(), fqcn);
            if (value == null) {
                continue;
            }
            String propIri = cb.baseIri() + pb.property();

            // Generic aggregate/container support: a Collection or Map field
            // emits one triple per element; a single value emits exactly one. Map keys
            // are discarded (values are the targets); null elements are skipped. A
            // per-element emit only mints the target IRI, so self-referential structures
            // (e.g. a node's children) stay bounded and acyclic; only a property the
            // binding marks embedded also writes its target, to a bounded depth.
            if (value instanceof Optional<?> opt) {
                // An Optional is a value or nothing: the TBox gives
                // the property the range of its type argument.
                opt.ifPresent(element -> emitValue(aBox, instance, propIri, element, pb, cb.baseIri(), context, depth));
            } else if (value instanceof Collection<?> coll) {
                for (Object element : coll) {
                    if (element != null) {
                        emitValue(aBox, instance, propIri, element, pb, cb.baseIri(), context, depth);
                    }
                }
            } else if (value instanceof Map<?, ?> map) {
                for (Object element : map.values()) {
                    if (element != null) {
                        emitValue(aBox, instance, propIri, element, pb, cb.baseIri(), context, depth);
                    }
                }
            } else {
                emitValue(aBox, instance, propIri, value, pb, cb.baseIri(), context, depth);
            }
        }
    }

    // ── Emission helpers ────────────────────────────────────────────────────

    /** Dispatches a single, non-null, non-container value to the right emitter. */
    private void emitValue(Model aBox, Resource instance, String propIri,
            Object value, PropertyBinding pb, String baseIri, InstanceContext context, int depth) {
        if (pb.dataLocator()) {
            emitDataLocator(aBox, instance, value, pb, baseIri);
        } else if (pb.kind() == PropertyKind.OBJECT) {
            emitObjectProperty(aBox, instance, propIri, value, pb, context, depth);
        } else {
            emitDatatypeProperty(aBox, instance, propIri, value, pb);
        }
    }

    private void emitDatatypeProperty(Model aBox, Resource instance,
            String propIri, Object wrapped, PropertyBinding pb) {
        Object value = wrappedValue(wrapped);
        if (value == null) {
            return;
        }
        if (pb.unit() != null && value instanceof Number num) {
            Optional<String> unitIri = unitVocabulary.iriForSymbol(pb.unit());
            if (unitIri.isEmpty()) {
                LOG.log(System.Logger.Level.WARNING, String.format("Unknown QUDT unit symbol '%s' on field '%s'; emitting raw value",
                        pb.unit(), pb.field()));
                emitLiteral(aBox, instance, propIri, value, pb);
            } else {
                instance.addProperty(
                        aBox.createProperty(QUDT_NUMERIC_VAL),
                        aBox.createTypedLiteral(num.doubleValue(), XSDDatatype.XSDdouble));
                instance.addProperty(
                        aBox.createProperty(QUDT_HAS_UNIT),
                        aBox.createResource(unitIri.get()));
            }
        } else {
            emitLiteral(aBox, instance, propIri, value, pb);
        }
    }

    /**
     * Writes the literal as the datatype the TBox gives the property its range
     *, so the ABox never contradicts the range. A
     * binding from before that rule carries no datatype and keeps the plain literal. A
     * value whose lexical form the datatype does not accept is skipped, never written
     * under another type.
     */
    private static void emitLiteral(Model aBox, Resource instance, String propIri,
            Object value, PropertyBinding pb) {
        String lexical = lexicalForm(value);
        if (pb.datatype() == null) {
            instance.addProperty(aBox.createProperty(propIri), lexical);
            return;
        }
        RDFDatatype type = TypeMapper.getInstance().getSafeTypeByName(pb.datatype());
        if (!type.isValid(lexical)) {
            LOG.log(System.Logger.Level.WARNING, String.format("Value of field '%s' is not a valid %s lexical form; skipping it",
                    pb.field(), pb.datatype()));
            return;
        }
        instance.addProperty(aBox.createProperty(propIri), aBox.createTypedLiteral(lexical, type));
    }

    /**
     * The XSD lexical form of a value: {@code toString()}, except where Java's spelling is
     * not one XSD accepts: the floating-point infinities, a {@code BigDecimal} in exponent
     * notation, and date-times whose {@code toString()} drops zero seconds.
     */
    private static String lexicalForm(Object value) {
        if (value instanceof Double d && d.isInfinite() || value instanceof Float f && f.isInfinite()) {
            return ((Number) value).doubleValue() > 0 ? "INF" : "-INF";
        }
        if (value instanceof BigDecimal decimal) {
            return decimal.toPlainString();
        }
        if (value instanceof OffsetDateTime odt) {
            return DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(odt);
        }
        if (value instanceof LocalDateTime ldt) {
            return DateTimeFormatter.ISO_LOCAL_DATE_TIME.format(ldt);
        }
        if (value instanceof LocalTime lt) {
            return DateTimeFormatter.ISO_LOCAL_TIME.format(lt);
        }
        return value.toString();
    }

    private void emitObjectProperty(Model aBox, Resource instance, String propIri,
            Object value, PropertyBinding pb, InstanceContext context, int depth) {
        if (value instanceof Enum<?> constant) {
            // ENUM_INDIVIDUALS: a mapped enum's constant is a named
            // individual of the TBox, not an instance minted per scope.
            Optional<ClassBinding> enumBinding = registry.bindingFor(constant.getDeclaringClass().getName());
            String individual = enumBinding.map(b -> b.individuals().get(constant.name())).orElse(null);
            if (individual == null) {
                LOG.log(System.Logger.Level.WARNING, String.format("Enum %s has no individual for %s in the binding; skipping object property",
                        constant.getDeclaringClass().getName(), constant.name()));
                return;
            }
            instance.addProperty(aBox.createProperty(propIri),
                    aBox.createResource(enumBinding.get().baseIri() + individual));
            return;
        }
        Optional<String> targetId = instanceId(value);
        if (targetId.isEmpty()) {
            LOG.log(System.Logger.Level.WARNING, String.format("No instance id on %s (an id field is missing or null); skipping object property",
                    value.getClass().getName()));
            return;
        }
        if (!pb.embedded()) {
            String targetIri = instances.of(context.scope(), targetId.get());
            instance.addProperty(aBox.createProperty(propIri), aBox.createResource(targetIri));
            return;
        }
        // An embedded part is named under its owner
        // and written with it, so two owners' parts with the same id stay two instances.
        String partIri = InstanceIri.part(instance.getURI(), targetId.get());
        Resource part = aBox.createResource(partIri);
        boolean alreadyDescribed = aBox.contains(part, RDF.type);
        instance.addProperty(aBox.createProperty(propIri), part);
        Optional<ClassBinding> partBinding = registry.bindingFor(value.getClass().getName());
        if (partBinding.isEmpty()) {
            return;
        }
        if (alreadyDescribed) {
            // Two parts of one owner with one id are one IRI: the first is kept as written,
            // never blended with the second.
            LOG.log(System.Logger.Level.WARNING, String.format("Two embedded parts share the id of %s; only the first is described", partIri));
            return;
        }
        if (depth >= MAX_EMBED_DEPTH) {
            LOG.log(System.Logger.Level.WARNING, String.format("Embedded parts nest deeper than %d at %s; the part is linked, not described",
                    MAX_EMBED_DEPTH, partIri));
            return;
        }
        describe(aBox, value, partBinding.get(), partIri, context, depth + 1);
    }

    /**
     * DATATYPE_RANGE: a value object that is a record of one component, and is not itself
     * mapped, is written as that component, the literal its range names; never as the record's
     * {@code toString()}.
     */
    private Object wrappedValue(Object value) {
        Object current = value;
        for (int depth = 0; depth < MAX_ID_NESTING && current != null; depth++) {
            Class<?> type = current.getClass();
            if (!type.isRecord() || type.getRecordComponents().length != 1
                    || registry.bindingFor(type.getName()).isPresent()
                    || isContainer(type.getRecordComponents()[0].getType())) {
                break;
            }
            // The component's field, as for any mapped field: a wrapper need not be public.
            current = readField(current, type.getRecordComponents()[0].getName(), type.getName());
        }
        return current;
    }

    /** A container is written element by element where it is a field, never unwrapped out of a record. */
    private static boolean isContainer(Class<?> type) {
        return Optional.class.isAssignableFrom(type) || Collection.class.isAssignableFrom(type)
                || Map.class.isAssignableFrom(type) || type.isArray();
    }


    // ── Instance identity ───────────────────────────────────────────────────

    /**
     * @param type an entity type
     * @return whether the binding maps it, so {@link #mapToGraph} writes something for its instances
     */
    public boolean isMapped(Class<?> type) {
        return registry.bindingFor(Objects.requireNonNull(type, "type must not be null").getName()).isPresent();
    }

    /**
     * The instance id of an entity: the values of
     * its {@code @SemanticId} fields in declaration order, joined by {@code '@'} (a part's own
     * {@code '@'} and {@code '%'} escaped, so the join is unambiguous); the field named
     * {@code id} when it declares none. It is the id an object property that points at
     * the entity uses, so a publisher that passes it as the {@link InstanceContext} entity id
     * and a reference written by another type, or another service, name the same instance.
     *
     * @param entity the entity; must not be null
     * @return the id, or empty when an id field is missing or holds no value
     * @throws IllegalArgumentException when a part of a composite id is blank
     */
    public Optional<String> instanceId(Object entity) {
        Objects.requireNonNull(entity, "entity must not be null");
        return instanceId(entity, 0);
    }

    private Optional<String> instanceId(Object entity, int depth) {
        String fqcn = entity.getClass().getName();
        List<String> idFields = registry.bindingFor(fqcn)
                .map(ClassBinding::effectiveIdFields)
                .orElse(List.of("id"));
        List<String> parts = new ArrayList<>(idFields.size());
        for (String idField : idFields) {
            Object idVal = readField(entity, idField, fqcn);
            Optional<String> part = idVal == null ? Optional.empty() : idText(idVal, depth);
            if (part.isEmpty()) {
                return Optional.empty();
            }
            parts.add(idFields.size() == 1 ? part.get() : component(part.get(), idField, fqcn));
        }
        return Optional.of(String.join(ID_SEPARATOR, parts));
    }

    /**
     * One part of a composite id, made safe to join: a part's own {@code '@'} and {@code '%'} are
     * escaped, so {@code ("A@1", "2")} and {@code ("A", "1@2")} stay two ids, and a blank part is
     * refused, fail-closed, as a blank id is.
     */
    private static String component(String part, String idField, String fqcn) {
        if (part.isBlank()) {
            throw new IllegalArgumentException(
                    "id field '" + idField + "' of " + fqcn + " is blank; a composite id needs every part");
        }
        return part.replace("%", "%25").replace(ID_SEPARATOR, "%40");
    }

    /**
     * The text of one id value. An id held in a wrapper is the wrapped value, not the
     * wrapper's {@code toString()}: a mapped type is its own instance id, and a record with
     * one component is that component (so {@code NodeId("N-1")} is {@code N-1}).
     */
    private Optional<String> idText(Object idVal, int depth) {
        if (depth >= MAX_ID_NESTING) {
            return Optional.empty();
        }
        Class<?> type = idVal.getClass();
        if (registry.bindingFor(type.getName()).isPresent() && !type.isEnum()) {
            return instanceId(idVal, depth + 1);
        }
        if (type.isRecord() && type.getRecordComponents().length == 1) {
            Object inner = readField(idVal, type.getRecordComponents()[0].getName(), type.getName());
            return inner == null ? Optional.empty() : idText(inner, depth + 1);
        }
        // A blank text is not filtered here: the mint rejects it, fail-closed.
        return Optional.of(idVal.toString());
    }

    private void emitDataLocator(Model aBox, Resource instance,
            Object wrapped, PropertyBinding pb, String baseIri) {
        Object value = wrappedValue(wrapped);
        if (value == null) {
            return;
        }
        instance.addProperty(
                aBox.createProperty(baseIri + DATA_LOCATOR_LOCAL_NAME),
                value.toString());
        if (pb.unit() != null) {
            unitVocabulary.iriForSymbol(pb.unit()).ifPresent(unitIri ->
                    instance.addProperty(
                            aBox.createProperty(QUDT_HAS_UNIT),
                            aBox.createResource(unitIri)));
        }
    }

    // ── Field access ────────────────────────────────────────────────────────

    private static Object readField(Object target, String fieldName, String ownerFqcn) {
        try {
            Field field = target.getClass().getDeclaredField(fieldName);
            field.setAccessible(true);
            return field.get(target);
        } catch (NoSuchFieldException e) {
            Class<?> superCls = target.getClass().getSuperclass();
            while (superCls != null && superCls != Object.class) {
                try {
                    Field f = superCls.getDeclaredField(fieldName);
                    f.setAccessible(true);
                    return f.get(target);
                } catch (NoSuchFieldException | IllegalAccessException ignored) {
                    // continue up the hierarchy
                }
                superCls = superCls.getSuperclass();
            }
            LOG.log(System.Logger.Level.DEBUG, String.format("Field '%s' not found on %s", fieldName, ownerFqcn));
            return null;
        } catch (IllegalAccessException e) {
            throw new IllegalStateException(
                    "Cannot read semantic field '" + fieldName + "' on " + ownerFqcn, e);
        }
    }
}
