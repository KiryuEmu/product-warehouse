package com.productwarehouse.shareimport.spi;

import com.productwarehouse.shareimport.dto.ShareImportResponse;

import java.net.URI;

/**
 * Extension point for one product-source platform.
 *
 * <p>A resolver owns only product reading and asset download. It does not save
 * products, publish listings, read messaging databases, or fetch mini-program
 * schemes. Add a Spring bean implementing this interface to support a new
 * public product-link source without changing the controller, orchestration,
 * or existing collection dialog.</p>
 */
public interface ShareLinkResolver {

    /** Stable platform code returned to clients, for example {@code PINDUODUO}. */
    String platform();

    /** Returns whether this resolver owns the already parsed public HTTP(S) URI. */
    boolean supports(URI target);

    /**
     * Reads the public page and returns either a normalized candidate or a
     * user-actionable status. Implementations must not throw raw upstream
     * bodies or server credentials to the caller.
     */
    ShareImportResponse resolve(URI target);
}
