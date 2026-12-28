// SPDX-License-Identifier: Apache-2.0
package ai.metaagentic.semantic.check.sample;

import ai.metaagentic.semantic.annotation.OntologyMapping;
import ai.metaagentic.semantic.annotation.OntologyPropertyMapping;
import ai.metaagentic.semantic.annotation.SemanticId;
import java.time.LocalTime;

/** A map, at a scale, on show from a time of day (xsd:time). */
@OntologyMapping("Map")
public record Map(@SemanticId String id, @OntologyPropertyMapping("hasScale") int scale,
        @OntologyPropertyMapping("onShowFrom") LocalTime onShowFrom) implements Item { }
