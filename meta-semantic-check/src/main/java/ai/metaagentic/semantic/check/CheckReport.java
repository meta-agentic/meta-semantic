// SPDX-License-Identifier: Apache-2.0
package ai.metaagentic.semantic.check;

import java.util.List;
import java.util.stream.Collectors;

/**
 * What the check found: the violations, which fail it, and what the reasoner inferred, which
 * explains it.
 *
 * @param models           the names of the models checked
 * @param axioms           the number of axioms in the models together
 * @param reasoned         whether the reasoner ran: not when a model is not OWL or the models
 *                         are outside OWL 2 DL, which the violations then say
 * @param consistent       whether the reasoner found the models consistent together; {@code false}
 *                         when it did not run
 * @param subsumptions     the direct named subsumptions the reasoner inferred, as {@code A ⊑ B}
 * @param equivalences     classes the reasoner found equivalent, each group sorted
 * @param javaSideSkipped  why some checks against the Java types did not run, e.g. a model
 *                         without a binding; never a violation
 * @param notes            what else the reader should know, e.g. a datatype reasoned on as opaque;
 *                         never a violation
 * @param violations       every reason the models fail; empty means they pass
 */
public record CheckReport(List<String> models, long axioms, boolean reasoned, boolean consistent,
        List<String> subsumptions, List<List<String>> equivalences, List<String> javaSideSkipped,
        List<String> notes, List<Violation> violations) {

    public CheckReport {
        models = List.copyOf(models);
        subsumptions = List.copyOf(subsumptions);
        equivalences = equivalences.stream().map(List::copyOf).toList();
        javaSideSkipped = List.copyOf(javaSideSkipped);
        notes = List.copyOf(notes);
        violations = List.copyOf(violations);
    }

    /** {@code true} when nothing fails the check. */
    public boolean passed() {
        return violations.isEmpty();
    }

    /**
     * Returns when the models pass; otherwise throws an {@link AssertionError} listing every
     * violation, so a test fails with the whole finding.
     */
    public void assertPassed() {
        if (!passed()) {
            throw new AssertionError("the models fail the consistency check:\n  "
                    + violations.stream().map(Violation::message).collect(Collectors.joining("\n  ")));
        }
    }

    /** The report as plain text, for a log or a build artefact. */
    public String text() {
        StringBuilder out = new StringBuilder();
        out.append("Consistency check of ").append(String.join(", ", models)).append('\n');
        out.append("  axioms: ").append(axioms).append('\n');
        out.append("  consistent: ").append(!reasoned ? "not reasoned on" : consistent ? "yes" : "no").append('\n');
        out.append("  result: ").append(passed() ? "passed" : violations.size() + " violation(s)").append('\n');
        violations.forEach(v -> out.append("    - ").append(v.message()).append('\n'));
        if (!subsumptions.isEmpty()) {
            out.append("  inferred subsumptions:\n");
            subsumptions.forEach(s -> out.append("    ").append(s).append('\n'));
        }
        if (!equivalences.isEmpty()) {
            out.append("  equivalent classes:\n");
            equivalences.forEach(e -> out.append("    ").append(String.join(" ≡ ", e)).append('\n'));
        }
        if (!javaSideSkipped.isEmpty()) {
            out.append("  not compared with the Java types:\n");
            javaSideSkipped.forEach(s -> out.append("    ").append(s).append('\n'));
        }
        if (!notes.isEmpty()) {
            out.append("  notes:\n");
            notes.forEach(s -> out.append("    ").append(s).append('\n'));
        }
        return out.toString();
    }
}
