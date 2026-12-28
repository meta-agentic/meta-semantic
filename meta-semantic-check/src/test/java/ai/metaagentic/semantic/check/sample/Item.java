// SPDX-License-Identifier: Apache-2.0
package ai.metaagentic.semantic.check.sample;

import ai.metaagentic.semantic.annotation.OntologyMapping;

/** Anything the library lends: its subtypes are mapped below it. */
@OntologyMapping("Item")
public sealed interface Item permits Book, Map {
    String id();
}
