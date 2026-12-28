// SPDX-License-Identifier: Apache-2.0
package ai.metaagentic.semantic.core.mapper;

import java.util.Objects;

/**
 * What one mapping call needs besides the object: the scope its facts belong to and the id of the
 * instance. The mapper takes no call without a scope, so a scope cannot be forgotten.
 *
 * @param scope    where the facts belong
 * @param entityId the instance id, as {@code ABoxMapper.instanceId} gives it
 */
public record InstanceContext(Scope scope, String entityId) {

    /** Refuses a missing scope or a blank id. */
    public InstanceContext {
        Objects.requireNonNull(scope, "scope");
        if (entityId == null || entityId.isBlank()) {
            throw new IllegalArgumentException("entityId must not be blank");
        }
    }
}
