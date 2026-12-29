package com.productwarehouse.shareimport.service;

import com.productwarehouse.common.exception.BusinessException;
import com.productwarehouse.media.dto.HotLinkProduct;
import com.productwarehouse.media.dto.HotLinkRequest;
import com.productwarehouse.media.service.HotProductLinkService;
import com.productwarehouse.shareimport.dto.ShareImportResponse;
import com.productwarehouse.shareimport.spi.ShareLinkResolver;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.util.List;
import java.util.Locale;

/**
 * Reuses the existing public-page reader for Kuaishou official domains. It does
 * not use private mini-program endpoints or bypass login/verification. When a
 * shared link cannot be read publicly the orchestrator returns an actionable
 * status and asks the operator to paste a public link or enter data manually.
 */
@Component
public class KuaishouShareLinkResolver implements ShareLinkResolver {

    private static final String PLATFORM = "KUAISHOU";
    private static final List<String> DOMAINS = List.of("kwaixiaodian.com", "kwaishop.com", "kuaishou.com");

    private final HotProductLinkService hotProductLinkService;

    public KuaishouShareLinkResolver(HotProductLinkService hotProductLinkService) {
        this.hotProductLinkService = hotProductLinkService;
    }

    @Override
    public String platform() {
        return PLATFORM;
    }

    @Override
    public boolean supports(URI target) {
        if (target == null || target.getHost() == null) {
            return false;
        }
        String host = target.getHost().toLowerCase(Locale.ROOT);
        if (host.endsWith(".")) {
            host = host.substring(0, host.length() - 1);
        }
        for (String domain : DOMAINS) {
            if (host.equals(domain) || host.endsWith("." + domain)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public ShareImportResponse resolve(URI target) {
        try {
            HotLinkProduct product = hotProductLinkService.resolveLink(new HotLinkRequest(target.toString()));
            return ShareImportResponse.resolved(PLATFORM,
                    "已读取快手小店公开商品信息，请核对表单中的字段与素材后保存", product);
        } catch (BusinessException ex) {
            return ShareImportFailures.fromBusiness(PLATFORM, ex);
        }
    }
}
