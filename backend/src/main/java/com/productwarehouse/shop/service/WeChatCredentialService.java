package com.productwarehouse.shop.service;

import com.productwarehouse.common.exception.BusinessException;
import com.productwarehouse.common.model.PlatformType;
import com.productwarehouse.shop.dto.WeChatCredentialInfo;
import com.productwarehouse.shop.dto.WeChatCredentialRequest;
import com.productwarehouse.shop.dto.WeChatTokenCheckResponse;
import com.productwarehouse.shop.entity.Shop;
import com.productwarehouse.shop.entity.ShopWeChatCredential;
import com.productwarehouse.shop.repository.ShopWeChatCredentialRepository;
import com.productwarehouse.shop.service.WeChatStableTokenClient.TokenResult;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Validates and persists per-shop WeChat stable-token credentials.
 *
 * <p>A credential is written only after the official endpoint returns an access_token.
 * Editing unrelated shop fields never re-sends stored secrets to WeChat. On update a blank
 * AppSecret means "keep the already encrypted secret", unless AppID or force_refresh asks
 * for a fresh verification.</p>
 */
@Service
@RequiredArgsConstructor
public class WeChatCredentialService {

    public static final String API_MODE = "STABLE_TOKEN";
    private static final Pattern APP_ID_PATTERN = Pattern.compile("^wx[0-9A-Za-z]{16}$");
    private static final Pattern APP_SECRET_PATTERN = Pattern.compile("^[0-9A-Fa-f]{32}$");

    private final ShopWeChatCredentialRepository credentialRepository;
    private final WeChatStableTokenClient tokenClient;
    private final CredentialCipher cipher;

    /**
     * Format validation + live detection for the editable form. Nothing is persisted.
     */
    public WeChatTokenCheckResponse check(WeChatCredentialRequest request) {
        if (request == null) {
            throw BusinessException.badRequest("请填写 appid 与 secret");
        }
        String appId = trimToNull(request.appId());
        String secret = trimToNull(request.appSecret());
        if (appId == null || secret == null) {
            throw BusinessException.badRequest("请同时填写 appid 与 secret");
        }
        validateFormat(appId, secret);
        TokenResult result = tokenClient.fetch(appId, secret, Boolean.TRUE.equals(request.forceRefresh()));
        return toCheckResponse(result);
    }

    /**
     * Works out what should happen to the credential row for a create/update operation.
     * The remote call happens here, before the caller writes the shop.
     */
    public CredentialChange prepareChange(PlatformType targetPlatform, ShopWeChatCredential existing,
                                          WeChatCredentialRequest input) {
        if (targetPlatform != PlatformType.WECHAT) {
            return existing != null ? CredentialChange.delete() : CredentialChange.none();
        }
        if (input == null) {
            return CredentialChange.none();
        }
        String rawAppId = trimToNull(input.appId());
        String rawSecret = trimToNull(input.appSecret());
        boolean forceRefresh = Boolean.TRUE.equals(input.forceRefresh());
        if (rawAppId == null && rawSecret == null && !forceRefresh) {
            return CredentialChange.none();
        }

        String appId;
        String secret;
        if (existing == null) {
            if (rawAppId == null || rawSecret == null) {
                throw BusinessException.badRequest("首次接入微信小店 API 需同时填写 appid 与 secret");
            }
            appId = rawAppId;
            secret = rawSecret;
        } else if (rawSecret == null) {
            appId = rawAppId == null ? existing.getAppId() : rawAppId;
            if (!appId.equals(existing.getAppId())) {
                throw BusinessException.badRequest("更换 appid 时必须同时填写新的 secret");
            }
            if (!forceRefresh) {
                // Pre-filled AppID with an empty secret means "continue using the saved credential".
                return CredentialChange.none();
            }
            secret = cipher.decrypt(existing.getAppSecretCipher());
        } else {
            appId = rawAppId == null ? existing.getAppId() : rawAppId;
            secret = rawSecret;
        }

        validateFormat(appId, secret);
        TokenResult result = tokenClient.fetch(appId, secret, forceRefresh);
        if (!result.success()) {
            throw BusinessException.badRequest(describeFailure(result));
        }
        Instant checkedAt = result.checkedAt();
        Instant validUntil = checkedAt.plusSeconds(result.expiresIn());
        ShopWeChatCredential target = existing != null ? existing : new ShopWeChatCredential();
        target.setAppId(appId);
        target.setAppSecretCipher(cipher.encrypt(secret));
        target.setAccessTokenCipher(cipher.encrypt(result.accessToken()));
        target.setTokenExpiresAt(validUntil);
        target.setVerifiedAt(checkedAt);
        return new CredentialChange(target, false);
    }

    /**
     * Applies a prepared change after the owning shop has been saved. Runs in the same
     * transaction as the caller's shop create/update.
     */
    public ShopWeChatCredential applyChange(Shop savedShop, ShopWeChatCredential existing,
                                            CredentialChange change) {
        if (change == null) {
            return existing;
        }
        if (change.deleteExisting()) {
            if (existing != null) {
                credentialRepository.delete(existing);
                credentialRepository.flush();
            }
            return null;
        }
        if (change.candidate() != null) {
            change.candidate().setShopId(savedShop.getId());
            return credentialRepository.saveAndFlush(change.candidate());
        }
        return existing;
    }

    public ShopWeChatCredential findByShopId(Long shopId) {
        return credentialRepository.findByShopId(shopId).orElse(null);
    }

    public Map<Long, ShopWeChatCredential> byShopIds(Collection<Long> shopIds) {
        if (shopIds == null || shopIds.isEmpty()) {
            return Map.of();
        }
        return credentialRepository.findByShopIdIn(shopIds).stream()
                .collect(Collectors.toMap(ShopWeChatCredential::getShopId, Function.identity(), (a, b) -> a));
    }

    /**
     * Non-secret credential status for the managing user only. Distributed recipients never
     * receive AppID, timestamps or any credential metadata.
     */
    public WeChatCredentialInfo info(Shop shop, ShopWeChatCredential credential, boolean manageable) {
        if (!manageable || shop.getPlatform() != PlatformType.WECHAT) {
            return null;
        }
        if (credential == null) {
            return new WeChatCredentialInfo(null, false, false, API_MODE, null, null, false);
        }
        Instant validUntil = credential.getTokenExpiresAt();
        return new WeChatCredentialInfo(credential.getAppId(), true, true, API_MODE,
                credential.getVerifiedAt(), validUntil,
                validUntil != null && validUntil.isAfter(Instant.now()));
    }

    private static WeChatTokenCheckResponse toCheckResponse(TokenResult result) {
        if (result.success()) {
            Instant validUntil = result.checkedAt().plusSeconds(result.expiresIn());
            return new WeChatTokenCheckResponse(true,
                    "检测通过：微信官方已签发稳定版 access_token（仅保存在服务端）",
                    null, null, null, result.expiresIn(), result.checkedAt(), validUntil,
                    result.endpoint(), API_MODE);
        }
        String message = StringUtils.hasText(result.errMsg()) ? result.errMsg() : "微信接口检测未通过";
        return new WeChatTokenCheckResponse(false, message, result.errCode(), result.errMsg(),
                result.solution(), null, result.checkedAt(), null, result.endpoint(), API_MODE);
    }

    private static String describeFailure(TokenResult result) {
        StringBuilder message = new StringBuilder("微信接口检测未通过：");
        message.append(StringUtils.hasText(result.errMsg()) ? result.errMsg() : "未知错误");
        if (StringUtils.hasText(result.errCode())) {
            message.append("（").append(result.errCode()).append("）");
        }
        if (StringUtils.hasText(result.solution())) {
            message.append("；").append(result.solution());
        }
        return message.toString();
    }

    private static void validateFormat(String appId, String secret) {
        if (!APP_ID_PATTERN.matcher(appId).matches()) {
            throw BusinessException.badRequest("appid 格式不正确：应为 wx 开头的 18 位字符（wx + 16 位字母或数字）");
        }
        if (!APP_SECRET_PATTERN.matcher(secret).matches()) {
            throw BusinessException.badRequest("secret 格式不正确：应为 32 位十六进制字符");
        }
    }

    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    public record CredentialChange(ShopWeChatCredential candidate, boolean deleteExisting) {
        static CredentialChange none() {
            return new CredentialChange(null, false);
        }

        static CredentialChange delete() {
            return new CredentialChange(null, true);
        }
    }
}
