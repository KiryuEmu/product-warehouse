package com.productwarehouse.shareimport.service;

import com.productwarehouse.common.exception.BusinessException;
import com.productwarehouse.media.dto.HotLinkProduct;
import com.productwarehouse.media.dto.HotLinkRequest;
import com.productwarehouse.media.service.HotProductLinkService;
import com.productwarehouse.shareimport.dto.ShareImportRequest;
import com.productwarehouse.shareimport.dto.ShareImportResponse;
import com.productwarehouse.shareimport.dto.ShareImportStatus;
import com.productwarehouse.shareimport.spi.ShareLinkResolver;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;

import java.net.URI;
import java.util.List;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ShareImportServiceTest {

    @Test
    void privateMiniProgramCardIsRejectedBeforeUrlExtractionOrAnyResolverCall() {
        ShareLinkResolver resolver = mock(ShareLinkResolver.class);
        ShareImportService service = new ShareImportService(List.of(resolver));

        ShareImportResponse response = service.resolve("9.9元包邮！复制本条信息 #小程序://拼多多/AbCdEf 打开拼多多");

        assertThat(response.status()).isEqualTo(ShareImportStatus.NEEDS_PUBLIC_LINK);
        assertThat(response.success()).isFalse();
        assertThat(response.product()).isNull();
        assertThat(response.message()).contains("无法读取", "未发起外网请求");
        verify(resolver, never()).supports(any());
        verify(resolver, never()).resolve(any());
    }

    @Test
    void privateCardWinsEvenWhenMixedWithPublicUrl() {
        ShareLinkResolver resolver = mock(ShareLinkResolver.class);
        ShareImportService service = new ShareImportService(List.of(resolver));

        ShareImportResponse response = service.resolve(
                "小程序卡片 #小程序://快手小店/abc https://mobile.yangkeduo.com/goods.html?goods_id=1");

        assertThat(response.status()).isEqualTo(ShareImportStatus.NEEDS_PUBLIC_LINK);
        verify(resolver, never()).supports(any());
        verify(resolver, never()).resolve(any());
    }

    @Test
    void missingOrOversizedInputReturnsStructuredInvalidLink() {
        ShareImportService service = new ShareImportService(List.of());

        assertThat(service.resolve("   ").status()).isEqualTo(ShareImportStatus.INVALID_LINK);
        assertThat(service.resolve("只有商品标题，没有公开链接").status()).isEqualTo(ShareImportStatus.INVALID_LINK);
        assertThat(service.resolve("https://example.com/" + "a".repeat(4000)).status())
                .isEqualTo(ShareImportStatus.INVALID_LINK);
    }

    @Test
    void publicShareTextExtractsLinkAndDelegatesOnlyToSupportingResolver() {
        ShareLinkResolver pdd = mock(ShareLinkResolver.class);
        when(pdd.platform()).thenReturn("PINDUODUO");
        when(pdd.supports(any(URI.class))).thenAnswer(inv -> ((URI) inv.getArgument(0)).getHost().endsWith("yangkeduo.com"));
        when(pdd.resolve(any(URI.class))).thenReturn(new ShareImportResponse(
                ShareImportStatus.RESOLVED, true, "PINDUODUO", "ok", false, "REVIEW_AND_SAVE", null));
        ShareImportService service = new ShareImportService(List.of(pdd));

        ShareImportResponse response = service.resolve(new ShareImportRequest(
                "【拼多多】超值保温杯 https://mobile.yangkeduo.com/goods.html?goods_id=123456&refer_share_id=abc。", "WECHAT_PASTE"));

        assertThat(response.success()).isTrue();
        assertThat(response.status()).isEqualTo(ShareImportStatus.RESOLVED);
        assertThat(response.platform()).isEqualTo("PINDUODUO");
        verify(pdd).resolve(URI.create("https://mobile.yangkeduo.com/goods.html?goods_id=123456&refer_share_id=abc"));
    }

    @Test
    void publicUrlWithNonOfficialHostIsUnsupportedAndNeverFetched() {
        ShareLinkResolver pdd = mock(ShareLinkResolver.class);
        when(pdd.supports(any(URI.class))).thenReturn(false);
        ShareImportService service = new ShareImportService(List.of(pdd));

        ShareImportResponse response = service.resolve("https://evil.example.test/goods.html?goods_id=1");

        assertThat(response.status()).isEqualTo(ShareImportStatus.UNSUPPORTED_PLATFORM);
        assertThat(response.retryable()).isFalse();
        verify(pdd, never()).resolve(any());
    }

    @Test
    void nonDefaultPortAndCredentialsInUrlAreBlockedBeforeResolver() {
        ShareLinkResolver pdd = mock(ShareLinkResolver.class);
        ShareImportService service = new ShareImportService(List.of(pdd));

        assertThat(service.resolve("https://user:secret@mobile.yangkeduo.com/goods.html?goods_id=1").status())
                .isEqualTo(ShareImportStatus.BLOCKED_UNSAFE_TARGET);
        assertThat(service.resolve("https://mobile.yangkeduo.com:8080/goods.html?goods_id=1").status())
                .isEqualTo(ShareImportStatus.BLOCKED_UNSAFE_TARGET);
        verify(pdd, never()).resolve(any());
    }

    @Test
    void unexpectedResolverFailureIsSafeAndDoesNotLeakRawInput() {
        ShareLinkResolver pdd = mock(ShareLinkResolver.class);
        when(pdd.platform()).thenReturn("PINDUODUO");
        when(pdd.supports(any())).thenReturn(true);
        when(pdd.resolve(any())).thenThrow(new IllegalStateException("upstream body with secret=do-not-return"));
        ShareImportService service = new ShareImportService(List.of(pdd));

        ShareImportResponse response = service.resolve("https://mobile.yangkeduo.com/goods.html?goods_id=1");

        assertThat(response.status()).isEqualTo(ShareImportStatus.CONTENT_UNAVAILABLE);
        assertThat(response.retryable()).isTrue();
        assertThat(response.message()).doesNotContain("secret", "do-not-return");
    }

    @Test
    void businessFailuresMapToStableActionableStatuses() {
        assertThat(failure("尚未配置拼多多网页登录会话")).isEqualTo(ShareImportStatus.NEEDS_AUTH);
        assertThat(failure("拼多多网页要求安全验证，系统不会绕过")).isEqualTo(ShareImportStatus.NEEDS_AUTH);
        assertThat(failure("重定向到了非官方域名，已停止解析")).isEqualTo(ShareImportStatus.BLOCKED_UNSAFE_TARGET);
        assertThat(failure("商品链接格式不正确")).isEqualTo(ShareImportStatus.INVALID_LINK);
        assertThat(failure("拼多多网页未返回可识别的商品结果，页面结构已变化"))
                .isEqualTo(ShareImportStatus.UPSTREAM_CHANGED);
        assertThat(failure("无法连接拼多多移动商城")).isEqualTo(ShareImportStatus.CONTENT_UNAVAILABLE);
        assertThat(ShareImportFailures.fromBusiness("PINDUODUO",
                new BusinessException(HttpStatus.TOO_MANY_REQUESTS, "HTTP 429")).status())
                .isEqualTo(ShareImportStatus.RATE_LIMITED);
    }

    @Test
    void kuaishouShareTextUsesOnlyTheOfficialReaderAndReturnsItsUnmodifiedProduct() {
        HotProductLinkService reader = mock(HotProductLinkService.class);
        HotLinkProduct product = mock(HotLinkProduct.class);
        when(reader.resolveLink(any(HotLinkRequest.class))).thenReturn(product);
        ShareImportService service = new ShareImportService(List.of(new KuaishouShareLinkResolver(reader)));

        ShareImportResponse response = service.resolve(
                "好友分享给你一个快手好物 https://v.kuaishou.com/AbCdEf，打开快手查看！");

        assertThat(response.status()).isEqualTo(ShareImportStatus.RESOLVED);
        assertThat(response.success()).isTrue();
        assertThat(response.platform()).isEqualTo("KUAISHOU");
        assertThat(response.nextAction()).isEqualTo("REVIEW_AND_SAVE");
        assertThat(response.product()).isSameAs(product);
        ArgumentCaptor<HotLinkRequest> request = ArgumentCaptor.forClass(HotLinkRequest.class);
        verify(reader).resolveLink(request.capture());
        assertThat(request.getValue().url()).isEqualTo("https://v.kuaishou.com/AbCdEf");
    }

    private static ShareImportStatus failure(String message) {
        return ShareImportFailures.fromBusiness("PINDUODUO", BusinessException.badRequest(message)).status();
    }
}
