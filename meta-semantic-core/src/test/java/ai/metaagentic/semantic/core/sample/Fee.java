// SPDX-License-Identifier: Apache-2.0
package ai.metaagentic.semantic.core.sample;

import ai.metaagentic.semantic.annotation.OntologyMapping;
import ai.metaagentic.semantic.annotation.OntologyPropertyMapping;
import ai.metaagentic.semantic.annotation.SemanticId;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetDateTime;

/** Sample mapped record whose Java {@code toString()} spellings XSD rejects. */
@OntologyMapping("Fee")
public record Fee(
        @SemanticId String id,
        @OntologyPropertyMapping("amount") BigDecimal amount,
        @OntologyPropertyMapping("paidAt") OffsetDateTime paidAt,
        @OntologyPropertyMapping("localAt") LocalDateTime localAt,
        @OntologyPropertyMapping("dailyAt") LocalTime dailyAt) {
}
