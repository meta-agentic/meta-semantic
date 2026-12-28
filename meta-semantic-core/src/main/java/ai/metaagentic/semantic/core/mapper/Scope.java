// SPDX-License-Identifier: Apache-2.0
package ai.metaagentic.semantic.core.mapper;

import java.util.List;
import java.util.Objects;

/**
 * Where a fact belongs: one or more address segments that you choose and pass with every mapping
 * call. They sit between the instance base and the instance id, so the same id in two scopes is two
 * instances, and two owners' data never share an address.
 *
 * <p>Each segment follows the rules of an instance id: it is normalised to Unicode NFC, refused when
 * blank, longer than {@value InstanceIri#MAX_SEGMENT_LENGTH} characters, a dot segment or not
 * well-formed Unicode text, and percent-encoded as an IRI path segment.
 *
 * @param segments the scope's segments, outermost first; at least one
 */
public record Scope(List<String> segments) {

    /** Checks the segments, so a scope that exists is one an address can carry. */
    public Scope {
        Objects.requireNonNull(segments, "segments");
        if (segments.isEmpty()) {
            throw new IllegalArgumentException("A scope needs at least one segment");
        }
        segments = List.copyOf(segments);
        segments.forEach(InstanceIri::segment);
    }

    /**
     * @param first the outermost segment
     * @param more  the further segments, outermost first
     * @return the scope
     */
    public static Scope of(String first, String... more) {
        Objects.requireNonNull(first, "first");
        String[] all = new String[more.length + 1];
        all[0] = first;
        System.arraycopy(more, 0, all, 1, more.length);
        return new Scope(List.of(all));
    }

    /** @return the segments as an IRI path, encoded and joined by {@code '/'} */
    String path() {
        StringBuilder path = new StringBuilder();
        for (String segment : segments) {
            if (path.length() > 0) {
                path.append('/');
            }
            path.append(InstanceIri.segment(segment));
        }
        return path.toString();
    }
}
