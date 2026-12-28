// SPDX-License-Identifier: Apache-2.0
package org.example.library;

import ai.metaagentic.semantic.annotation.*;

@OntologyMapping("Loan")
public record Loan(
        @SemanticId String id,
        @OntologyPropertyMapping("lendsBook") Book book,
        @OntologyPropertyMapping("hasState") LoanState state) { }
