// SPDX-License-Identifier: Apache-2.0
package org.example.library;

import ai.metaagentic.semantic.annotation.*;

@OntologyMapping("Book")
public record Book(
        @SemanticId String isbn,
        @OntologyPropertyMapping("hasTitle") String title) { }
