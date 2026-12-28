// SPDX-License-Identifier: Apache-2.0
package ai.metaagentic.semantic.core.binding;

/**
 * SPI for supplying the Java&#8596;ontology binding to the {@code TBoxRegistry}.
 *
 * <p>Implementations are CDI beans; the default is {@code ClasspathBindingSource}
 * (loads {@code META-INF/semantic/binding.json} via Jackson). A higher-priority
 * alternative (e.g. a Quarkus extension recorder that bakes the binding into bytecode)
 * can be registered without changing any other code.
 */
public interface SemanticBindingSource {

    /**
     * Returns the parsed binding model.
     *
     * @return the {@link SemanticBinding}, or {@link SemanticBinding#EMPTY} when no
     *         {@code META-INF/semantic/binding.json} is present (a valid idle state)
     */
    SemanticBinding load();
}
