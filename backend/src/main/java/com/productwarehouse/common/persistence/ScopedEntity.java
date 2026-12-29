package com.productwarehouse.common.persistence;

/**
 * Implemented by business data that participates in organization / owner data scope.
 */
public interface ScopedEntity {

    Long getOrgId();

    Long getOwnerId();
}
