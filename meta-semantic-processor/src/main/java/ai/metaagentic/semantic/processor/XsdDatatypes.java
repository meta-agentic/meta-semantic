// SPDX-License-Identifier: Apache-2.0
package ai.metaagentic.semantic.processor;

import java.util.Map;

/**
 * The XSD datatype of the literal the ABox mapper writes for a Java value type
 * ({@link EmissionRule#DATATYPE_RANGE}). The mapper writes {@code value.toString()} as
 * the lexical form, so a type is mapped to a datatype only where that lexical form is
 * valid for it; every other type is {@code xsd:string}, which is what the mapper writes.
 */
final class XsdDatatypes {

    static final String XSD = "http://www.w3.org/2001/XMLSchema#";
    static final String STRING = XSD + "string";

    private static final Map<String, String> BY_TYPE = Map.ofEntries(
            Map.entry("boolean", XSD + "boolean"),
            Map.entry("java.lang.Boolean", XSD + "boolean"),
            Map.entry("byte", XSD + "byte"),
            Map.entry("java.lang.Byte", XSD + "byte"),
            Map.entry("short", XSD + "short"),
            Map.entry("java.lang.Short", XSD + "short"),
            Map.entry("int", XSD + "int"),
            Map.entry("java.lang.Integer", XSD + "int"),
            Map.entry("long", XSD + "long"),
            Map.entry("java.lang.Long", XSD + "long"),
            Map.entry("float", XSD + "float"),
            Map.entry("java.lang.Float", XSD + "float"),
            Map.entry("double", XSD + "double"),
            Map.entry("java.lang.Double", XSD + "double"),
            Map.entry("java.math.BigDecimal", XSD + "decimal"),
            Map.entry("java.math.BigInteger", XSD + "integer"),
            Map.entry("java.time.Instant", XSD + "dateTime"),
            Map.entry("java.time.OffsetDateTime", XSD + "dateTime"),
            Map.entry("java.time.LocalDateTime", XSD + "dateTime"),
            Map.entry("java.time.LocalDate", XSD + "date"),
            Map.entry("java.time.LocalTime", XSD + "time"),
            Map.entry("java.net.URI", XSD + "anyURI"));

    private XsdDatatypes() { }

    /** The datatype IRI for a Java type's erased qualified name (or primitive keyword). */
    static String forJavaType(String qualifiedName) {
        return BY_TYPE.getOrDefault(qualifiedName, STRING);
    }
}
