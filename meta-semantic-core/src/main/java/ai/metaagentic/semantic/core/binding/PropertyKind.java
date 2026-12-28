// SPDX-License-Identifier: Apache-2.0
package ai.metaagentic.semantic.core.binding;

/**
 * Discriminates RDF property kind for the runtime ABox mapper.
 *
 * <p>Moved out of the CLASS-retained {@code OntologyPropertyMapping} annotation so that
 * {@code space-semantic-core} does not import the annotation type at runtime. The processor writes the resolved kind as a JSON string
 * into {@code binding.json}; the mapper reads it from here without touching the
 * annotation class.
 */
public enum PropertyKind {
    /** Value emitted as an RDF datatype-property literal. */
    DATATYPE,
    /** Value emitted as a link to another instance IRI (object property). */
    OBJECT,
    /**
     * Processor-side inference sentinel: the processor resolves this to DATATYPE or OBJECT
     * at compile time and never writes {@code INFER} into {@code binding.json}.
     * Only present in {@code OntologyPropertyMapping.Kind} for the annotation contract;
     * the runtime binding model never sees it.
     */
    INFER
}
