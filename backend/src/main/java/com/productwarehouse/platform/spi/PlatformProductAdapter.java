package com.productwarehouse.platform.spi;

import com.productwarehouse.common.model.PlatformType;

/**
 * Extension point: one implementation per e-commerce platform.
 * Real official API SDKs can replace the bundled mock adapters without touching publish logic.
 */
public interface PlatformProductAdapter {

    PlatformType platform();

    /** Pull a product from the platform and normalize it into the warehouse shape. */
    PlatformProductSnapshot fetch(FetchCommand command);

    /** Publish a warehouse product to the platform shop and return the platform product id. */
    PlatformPublishResult publish(PublishCommand command);

    /** Delist a product from the platform shop. */
    PlatformPublishResult delist(DelistCommand command);
}
