// SPDX-License-Identifier: Apache-2.0
package ai.metaagentic.semantic.units;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Properties;
import java.util.TreeMap;

/**
 * The table from a unit symbol, as {@code @SemanticUnit} carries it, to the IRI of that unit in
 * the public QUDT vocabulary: {@code "km"} to {@code http://qudt.org/vocab/unit/KiloM}.
 *
 * <p>The table is {@value #UNITS_RESOURCE}, a properties file read as UTF-8. It is read once, when
 * the vocabulary is made, and the vocabulary holds no other state, so one instance can be shared.
 */
public final class UnitVocabulary {

    /** Where the table is found on the class path. */
    public static final String UNITS_RESOURCE = "META-INF/semantic/units.properties";

    private final Map<String, String> symbolToIri;

    /** Reads the table with the class loader that loaded this class. */
    public UnitVocabulary() {
        this(UnitVocabulary.class.getClassLoader());
    }

    /**
     * Reads the table with a class loader of your choice.
     *
     * @param classLoader the loader to find {@value #UNITS_RESOURCE} with
     * @throws IllegalStateException when the table is missing or cannot be read
     */
    public UnitVocabulary(ClassLoader classLoader) {
        this.symbolToIri = Collections.unmodifiableMap(load(Objects.requireNonNull(classLoader, "classLoader")));
    }

    /**
     * @param symbol a unit symbol, for example {@code "V"} or {@code "km"}
     * @return the QUDT unit IRI, or empty when the symbol is not in the table
     */
    public Optional<String> iriForSymbol(String symbol) {
        if (symbol == null || symbol.isBlank()) {
            return Optional.empty();
        }
        return Optional.ofNullable(symbolToIri.get(symbol));
    }

    /** @return the whole table, symbol to QUDT unit IRI, sorted by symbol */
    public Map<String, String> all() {
        return symbolToIri;
    }

    private static Map<String, String> load(ClassLoader classLoader) {
        try (InputStream in = classLoader.getResourceAsStream(UNITS_RESOURCE)) {
            if (in == null) {
                throw new IllegalStateException(UNITS_RESOURCE + " not found on the class path");
            }
            Properties table = new Properties();
            try (Reader reader = new InputStreamReader(in, StandardCharsets.UTF_8)) {
                table.load(reader);
            }
            Map<String, String> map = new TreeMap<>();
            table.forEach((symbol, iri) -> map.put(symbol.toString().trim(), iri.toString().trim()));
            return map;
        } catch (IOException e) {
            throw new IllegalStateException("Failed to read " + UNITS_RESOURCE, e);
        }
    }
}
