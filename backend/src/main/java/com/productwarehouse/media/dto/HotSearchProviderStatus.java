package com.productwarehouse.media.dto;

import java.util.List;

/**
 * Safe, credential-free readiness for a real keyword-search provider. Environment variable
 * names may be shown to an authenticated operator; secret values never enter this DTO.
 */
public record HotSearchProviderStatus(String platform, String label, String provider,
                                      boolean configured, boolean accessTokenRequired,
                                      List<String> missingConfiguration, String apiBaseUrl,
                                      String storefrontUrl) {
}
