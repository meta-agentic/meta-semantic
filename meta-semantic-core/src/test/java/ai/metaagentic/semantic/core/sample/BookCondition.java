// SPDX-License-Identifier: Apache-2.0
package ai.metaagentic.semantic.core.sample;

import ai.metaagentic.semantic.annotation.OntologyMapping;

/** Sample mapped enum: a closed class of named individuals. */
@OntologyMapping("BookCondition")
public enum BookCondition {
    GOOD,
    WORN
}
