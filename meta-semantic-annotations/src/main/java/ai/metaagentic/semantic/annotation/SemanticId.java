// SPDX-License-Identifier: Apache-2.0
package ai.metaagentic.semantic.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks the field that supplies an entity's stable instance identifier.
 *
 * <p>When an {@link OntologyMapping}-annotated type is the target of an
 * {@link OntologyPropertyMapping} with {@link OntologyPropertyMapping.Kind#OBJECT},
 * the ABox mapper needs to resolve the target entity's stable id in order to mint
 * the correct instance IRI. This annotation marks the field that holds that id,
 * removing the need for ad-hoc {@code getId()} method reflection.
 *
 * <p>If no field is annotated {@code @SemanticId} on an {@link OntologyMapping} type,
 * the runtime mapper defaults to a field named {@code id}. If neither exists, an object
 * property that points at the type is skipped.
 *
 * <p>Several fields may carry it: their values, in declaration order and joined by
 * {@code '@'}, are the instance id (for example {@code type@version}). An id held in a
 * wrapper is the wrapped value: a record with one component is that component. Two types
 * mapped to the same concept, in one service or in two, name the same instance when they
 * declare the same id.
 */
@Documented
@Retention(RetentionPolicy.CLASS)
@Target(ElementType.FIELD)
public @interface SemanticId {
}
