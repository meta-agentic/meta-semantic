// SPDX-License-Identifier: Apache-2.0
package org.example.library;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

/** What the README promises, read from the compiled classes. */
class ModelTest {

    private static final String BASE = "https://example.org/library#";

    private static String resource(String name) throws IOException {
        try (InputStream in = ModelTest.class.getClassLoader().getResourceAsStream(name)) {
            assertNotNull(in, name + " is written at compile time");
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    @Test
    void theModelIsWrittenAtCompileTimeUnderTheProjectsOwnAddress() throws IOException {
        String tbox = resource("META-INF/semantic/tbox.ttl");
        assertTrue(tbox.contains("<" + BASE + "Book> a owl:Class ."), tbox);
        assertTrue(tbox.contains("<" + BASE + "lendsBook> a owl:ObjectProperty"), tbox);
        assertTrue(tbox.contains("rdfs:range <" + BASE + "Book>"), tbox);
        assertTrue(tbox.contains("<" + BASE + "hasTitle> a owl:DatatypeProperty"), tbox);
        assertTrue(tbox.contains("<" + BASE + "LoanState_OPEN> a owl:NamedIndividual"), tbox);
        assertTrue(resource("META-INF/semantic/binding.json").contains("org.example.library.Loan"));
    }
}
