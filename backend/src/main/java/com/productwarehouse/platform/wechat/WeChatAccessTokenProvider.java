package com.productwarehouse.platform.wechat;

import com.productwarehouse.platform.spi.PlatformApiException;
import com.productwarehouse.shop.entity.ShopWeChatCredential;
import com.productwarehouse.shop.repository.ShopWeChatCredentialRepository;
import com.productwarehouse.shop.service.CredentialCipher;
import com.productwarehouse.shop.service.WeChatStableTokenClient;
import com.productwarehouse.shop.service.WeChatStableTokenClient.TokenResult;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.time.Instant;

/**
 * Supplies the encrypted stable access_token of a WeChat shop to the product sync layer.
 * Tokens are refreshed ahead of expiry and re-encrypted at rest; plaintext never leaves this class.
 */
@Component
@RequiredArgsConstructor
public class WeChatAccessTokenProvider {

    private static final long REFRESH_AHEAD_SECONDS = 300;

    private final ShopWeChatCredentialRepository credentialRepository;
    private final CredentialCipher cipher;
    private final WeChatStableTokenClient stableTokenClient;

    public synchronized String getAccessToken(Long shopId) {
        ShopWeChatCredential credential = requireCredential(shopId);
        Instant now = Instant.now();
        if (credential.getTokenExpiresAt() != null
                && credential.getTokenExpiresAt().isAfter(now.plusSeconds(REFRESH_AHEAD_SECONDS))) {
            String token = decrypt(credential.getAccessTokenCipher());
            if (StringUtils.hasText(token)) {
                return token;
            }
        }
        return fetchAndPersist(credential, false, now);
    }

    /** Called after WeChat reports an invalidated / expired token. */
    public synchronized String forceRefresh(Long shopId) {
        return fetchAndPersist(requireCredential(shopId), true, Instant.now());
    }

    public boolean hasCredential(Long shopId) {
        return credentialRepository.findByShopId(shopId).isPresent();
    }

    private String fetchAndPersist(ShopWeChatCredential credential, boolean forceRefresh, Instant now) {
        String appSecret;
        try {
            appSecret = cipher.decrypt(credential.getAppSecretCipher());
        } catch (RuntimeException ex) {
            throw new PlatformApiException("微信小店凭据无法解密，请重新保存 AppID / AppSecret");
        }
        TokenResult result = stableTokenClient.fetch(credential.getAppId(), appSecret, forceRefresh);
        if (!result.success() || !StringUtils.hasText(result.accessToken())) {
            StringBuilder detail = new StringBuilder("微信 access_token 获取失败");
            if (StringUtils.hasText(result.errMsg())) {
                detail.append("：").append(result.errMsg());
            }
            if (StringUtils.hasText(result.errCode())) {
                detail.append("（").append(result.errCode()).append("）");
            }
            if (StringUtils.hasText(result.solution())) {
                detail.append("；").append(result.solution());
            }
            throw new PlatformApiException(detail.toString());
        }
        long expiresIn = result.expiresIn() == null ? 7200 : Math.max(60, result.expiresIn());
        credential.setAccessTokenCipher(cipher.encrypt(result.accessToken()));
        credential.setTokenExpiresAt(now.plusSeconds(expiresIn));
        credential.setVerifiedAt(now);
        credentialRepository.saveAndFlush(credential);
        return result.accessToken();
    }

    private ShopWeChatCredential requireCredential(Long shopId) {
        return credentialRepository.findByShopId(shopId)
                .orElseThrow(() -> new PlatformApiException("该店铺尚未配置微信小店稳定版凭据，无法调用商品接口"));
    }

    private String decrypt(String ciphertext) {
        try {
            return cipher.decrypt(ciphertext);
        } catch (RuntimeException ex) {
            throw new PlatformApiException("微信小店凭据无法解密，请重新保存 AppID / AppSecret");
        }
    }
}
