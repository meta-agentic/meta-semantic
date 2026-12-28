// SPDX-License-Identifier: Apache-2.0
package ai.metaagentic.semantic.core.sample;

import ai.metaagentic.semantic.annotation.DataLocator;
import ai.metaagentic.semantic.annotation.OntologyMapping;
import ai.metaagentic.semantic.annotation.OntologyPropertyMapping;
import ai.metaagentic.semantic.annotation.SemanticId;
import java.util.List;

/**
 * Sample mapped record holding value objects where the unwrap rule has edges: a wrapper as a
 * data locator, and a wrapper of a container.
 */
@OntologyMapping("Shelf")
public record Shelf(
        @SemanticId String id,
        @OntologyPropertyMapping("hasLocation") @DataLocator SerialNumber location,
        @OntologyPropertyMapping("hasLabels") Labels labels,
        @OntologyPropertyMapping("hasBay") Bay bay) {

    /** A shelf with no bay. */
    public Shelf(String id, SerialNumber location, Labels labels) {
        this(id, location, labels, null);
    }

    /** A shelf in a bay, whose number is a wrapper no other class can see. */
    public static Shelf inBay(String id, int bay) {
        return new Shelf(id, null, null, new Bay(bay));
    }

    /** A wrapper that is not public: the mapper still reads it. */
    private record Bay(int number) {
    }

    /** A wrapper of a container: it stays one value, written as the record. */
    public record Labels(List<String> values) {
    }
}
