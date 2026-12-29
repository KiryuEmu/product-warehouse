package com.productwarehouse.shareimport.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.productwarehouse.config.AppProperties;
import com.productwarehouse.shareimport.dto.ShareImportResponse;
import com.productwarehouse.shareimport.dto.ShareImportStatus;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class WechatKuaishouWindowCaptureServiceTest {

    @Test
    void disabledByDefaultWithoutLaunchingAnyLocalHelper() {
        AppProperties properties = new AppProperties();
        assertThat(properties.getWechatCapture().isEnabled()).isFalse();

        WechatKuaishouWindowCaptureService service = new WechatKuaishouWindowCaptureService(
                properties, new ObjectMapper(), new KuaishouWindowCaptureParser(),
                mock(WechatKuaishouWindowMediaService.class));

        ShareImportResponse response = service.captureKuaishou();

        assertThat(response.status()).isEqualTo(ShareImportStatus.CAPTURE_DISABLED);
        assertThat(response.success()).isFalse();
        assertThat(response.platform()).isEqualTo("KUAISHOU");
        assertThat(response.product()).isNull();
        assertThat(response.message()).contains("APP_WECHAT_CAPTURE_ENABLED");
        assertThat(response.nextAction()).isEqualTo("USE_PASTE_OR_MANUAL_INPUT");
    }
}
