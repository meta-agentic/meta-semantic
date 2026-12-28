// SPDX-License-Identifier: Apache-2.0
package ai.metaagentic.semantic.check.sample;

import ai.metaagentic.semantic.annotation.OntologyMapping;
import ai.metaagentic.semantic.annotation.OntologyPropertyMapping;
import ai.metaagentic.semantic.annotation.SemanticId;

/** A map, at a scale. */
@OntologyMapping("Map")
public record Map(@SemanticId String id, @OntologyPropertyMapping("hasScale") int scale) implements Item { }
