// SPDX-License-Identifier: Apache-2.0
package ai.metaagentic.semantic.assertj;

import java.util.List;
import java.util.stream.Stream;
import org.apache.jena.rdf.model.Literal;
import org.apache.jena.rdf.model.RDFNode;
import org.apache.jena.rdf.model.Statement;
import org.apache.jena.vocabulary.XSD;

/** How failures show nodes, statements and lists. */
final class Texts {

    private Texts() { }

    /** One line per entry, sorted, so a message reads the same on every run. */
    static String lines(Stream<String> entries) {
        List<String> sorted = entries.sorted().toList();
        return sorted.isEmpty() ? String.format("%n  nothing")
                : String.format("%n  ") + String.join(String.format("%n  "), sorted);
    }

    static String node(RDFNode node) {
        if (node.isURIResource()) {
            return "<" + node.asResource().getURI() + ">";
        }
        if (node.isAnon()) {
            return "[a node without an address]";
        }
        Literal literal = node.asLiteral();
        String text = "\"" + literal.getLexicalForm() + "\"";
        if (!literal.getLanguage().isEmpty()) {
            return text + "@" + literal.getLanguage();
        }
        return XSD.xstring.getURI().equals(literal.getDatatypeURI()) ? text
                : text + "^^<" + literal.getDatatypeURI() + ">";
    }

    static String statement(Statement s) {
        return node(s.getSubject()) + " " + node(s.getPredicate()) + " " + node(s.getObject());
    }
}
