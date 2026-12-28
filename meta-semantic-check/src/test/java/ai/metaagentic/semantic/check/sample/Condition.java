// SPDX-License-Identifier: Apache-2.0
package ai.metaagentic.semantic.check.sample;

import ai.metaagentic.semantic.annotation.OntologyMapping;

/** The condition of an item: a closed set. */
@OntologyMapping("Condition")
public enum Condition {
    GOOD,
    WORN,
    DAMAGED
}
