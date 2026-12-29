package com.productwarehouse.shop.entity;

import com.productwarehouse.common.persistence.BaseEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/**
 * Per-shop WeChat Shop stable-token credential.
 *
 * <p>AppSecret and the obtained access_token are stored only as AES-GCM ciphertext.
 * A row is created only after the official stable_token endpoint has accepted the
 * credentials, so its presence also means "verified at least once". The plaintext
 * secret is never returned by an API.</p>
 */
@Entity
@Table(name = "shop_wechat_credential")
@Getter
@Setter
@NoArgsConstructor
public class ShopWeChatCredential extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "shop_id", nullable = false, unique = true)
    private Long shopId;

    @Column(name = "app_id", nullable = false, length = 64)
    private String appId;

    @Column(name = "app_secret_cipher", nullable = false, columnDefinition = "TEXT")
    private String appSecretCipher;

    @Column(name = "access_token_cipher", nullable = false, columnDefinition = "TEXT")
    private String accessTokenCipher;

    @Column(name = "token_expires_at", nullable = false)
    private Instant tokenExpiresAt;

    @Column(name = "verified_at", nullable = false)
    private Instant verifiedAt;
}
