package com.productwarehouse.agent;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.asn1.x509.BasicConstraints;
import org.bouncycastle.asn1.x509.ExtendedKeyUsage;
import org.bouncycastle.asn1.x509.Extension;
import org.bouncycastle.asn1.x509.GeneralName;
import org.bouncycastle.asn1.x509.GeneralNames;
import org.bouncycastle.asn1.x509.KeyPurposeId;
import org.bouncycastle.asn1.x509.KeyUsage;
import org.bouncycastle.cert.X509CertificateHolder;
import org.bouncycastle.cert.jcajce.JcaX509CertificateConverter;
import org.bouncycastle.cert.jcajce.JcaX509ExtensionUtils;
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder;
import org.bouncycastle.crypto.generators.Argon2BytesGenerator;
import org.bouncycastle.crypto.params.Argon2Parameters;
import org.bouncycastle.jce.provider.BouncyCastleProvider;
import org.bouncycastle.operator.ContentSigner;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.math.BigInteger;
import java.net.InetAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.SecureRandom;
import java.security.Security;
import java.security.Signature;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.X509EncodedKeySpec;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Date;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Cryptographic primitives kept inside the agent. No private key ever leaves this process unencrypted. */
final class Crypto {
    private static final SecureRandom RANDOM = new SecureRandom();
    static final ObjectMapper JSON = JsonMapper.builder()
            .enable(MapperFeature.SORT_PROPERTIES_ALPHABETICALLY)
            .enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS)
            .build();

    static {
        if (Security.getProvider(BouncyCastleProvider.PROVIDER_NAME) == null) {
            Security.addProvider(new BouncyCastleProvider());
        }
    }

    private Crypto() {}

    static KeyPair generateEcKey() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
            generator.initialize(new ECGenParameterSpec("secp256r1"), RANDOM);
            return generator.generateKeyPair();
        } catch (Exception ex) {
            throw new IllegalStateException("无法生成节点密钥", ex);
        }
    }

    static String encodePublic(PublicKey key) {
        return Base64.getEncoder().encodeToString(key.getEncoded());
    }

    static PublicKey decodePublic(String encoded) {
        try {
            return KeyFactory.getInstance("EC").generatePublic(new X509EncodedKeySpec(Base64.getDecoder().decode(encoded)));
        } catch (Exception ex) {
            throw new IllegalArgumentException("公钥格式无效", ex);
        }
    }

    static String pem(String type, byte[] der) {
        return "-----BEGIN " + type + "-----\n"
                + Base64.getMimeEncoder(64, "\n".getBytes(StandardCharsets.US_ASCII)).encodeToString(der)
                + "\n-----END " + type + "-----\n";
    }

    static byte[] derFromPem(String pem) {
        String stripped = pem.replaceAll("-----[^-]+-----", "").replaceAll("\\s", "");
        return Base64.getDecoder().decode(stripped);
    }

    static String certToPem(X509Certificate cert) {
        try {
            return pem("CERTIFICATE", cert.getEncoded());
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    static X509Certificate certFromPem(String pem) {
        try {
            return (X509Certificate) CertificateFactory.getInstance("X.509")
                    .generateCertificate(new ByteArrayInputStream(pem.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new IllegalArgumentException("证书格式无效", ex);
        }
    }

    static String fingerprint(X509Certificate cert) {
        try {
            return hex(MessageDigest.getInstance("SHA-256").digest(cert.getEncoded()));
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    static X509Certificate generateRootCert(KeyPair rootKey) {
        try {
            X500Name name = new X500Name("CN=PW-LAN Root CA");
            Instant now = Instant.now();
            JcaX509v3CertificateBuilder builder = new JcaX509v3CertificateBuilder(name,
                    new BigInteger(120, RANDOM), Date.from(now.minus(5, ChronoUnit.MINUTES)),
                    Date.from(now.plus(3650, ChronoUnit.DAYS)), name, rootKey.getPublic());
            JcaX509ExtensionUtils utils = new JcaX509ExtensionUtils();
            builder.addExtension(Extension.basicConstraints, true, new BasicConstraints(true));
            builder.addExtension(Extension.keyUsage, true, new KeyUsage(KeyUsage.keyCertSign | KeyUsage.cRLSign));
            builder.addExtension(Extension.subjectKeyIdentifier, false, utils.createSubjectKeyIdentifier(rootKey.getPublic()));
            builder.addExtension(Extension.authorityKeyIdentifier, false, utils.createAuthorityKeyIdentifier(rootKey.getPublic()));
            ContentSigner signer = new JcaContentSignerBuilder("SHA256withECDSA").setProvider(BouncyCastleProvider.PROVIDER_NAME).build(rootKey.getPrivate());
            X509CertificateHolder holder = builder.build(signer);
            X509Certificate cert = new JcaX509CertificateConverter().setProvider(BouncyCastleProvider.PROVIDER_NAME).getCertificate(holder);
            cert.checkValidity();
            cert.verify(rootKey.getPublic());
            return cert;
        } catch (Exception ex) {
            throw new IllegalStateException("生成根证书失败", ex);
        }
    }

    static X509Certificate issueNodeCert(KeyPair nodeKey, String nodeId, String advertiseUrl, X509Certificate rootCert, PrivateKey rootKey) {
        try {
            X500Name issuer = new X500Name(rootCert.getSubjectX500Principal().getName());
            X500Name subject = new X500Name("CN=pw-node-" + nodeId);
            Instant now = Instant.now();
            JcaX509v3CertificateBuilder builder = new JcaX509v3CertificateBuilder(issuer,
                    new BigInteger(160, RANDOM), Date.from(now.minus(5, ChronoUnit.MINUTES)),
                    Date.from(now.plus(730, ChronoUnit.DAYS)), subject, nodeKey.getPublic());
            JcaX509ExtensionUtils utils = new JcaX509ExtensionUtils();
            builder.addExtension(Extension.basicConstraints, true, new BasicConstraints(false));
            builder.addExtension(Extension.keyUsage, true, new KeyUsage(KeyUsage.digitalSignature | KeyUsage.keyEncipherment));
            builder.addExtension(Extension.extendedKeyUsage, false, new ExtendedKeyUsage(new KeyPurposeId[]{KeyPurposeId.id_kp_serverAuth, KeyPurposeId.id_kp_clientAuth}));
            builder.addExtension(Extension.subjectKeyIdentifier, false, utils.createSubjectKeyIdentifier(nodeKey.getPublic()));
            builder.addExtension(Extension.authorityKeyIdentifier, false, utils.createAuthorityKeyIdentifier(rootCert));
            builder.addExtension(Extension.subjectAlternativeName, false, new GeneralNames(subjectNames(advertiseUrl)));
            ContentSigner signer = new JcaContentSignerBuilder("SHA256withECDSA").setProvider(BouncyCastleProvider.PROVIDER_NAME).build(rootKey);
            X509Certificate cert = new JcaX509CertificateConverter().setProvider(BouncyCastleProvider.PROVIDER_NAME)
                    .getCertificate(builder.build(signer));
            cert.checkValidity();
            cert.verify(rootCert.getPublicKey());
            return cert;
        } catch (Exception ex) {
            throw new IllegalStateException("签发节点证书失败", ex);
        }
    }

    private static GeneralName[] subjectNames(String advertiseUrl) {
        List<GeneralName> names = new ArrayList<>();
        java.util.LinkedHashSet<String> seen = new java.util.LinkedHashSet<>();
        try {
            String host = URI.create(advertiseUrl).getHost();
            if (host != null && !host.isBlank()) {
                if (isIp(host)) {
                    InetAddress addr = InetAddress.getByName(host);
                    seen.add("ip:" + addr.getHostAddress());
                    names.add(new GeneralName(GeneralName.iPAddress, addr.getHostAddress()));
                } else {
                    seen.add("dns:" + host.toLowerCase());
                    names.add(new GeneralName(GeneralName.dNSName, host.toLowerCase()));
                }
            }
        } catch (Exception ignored) {
            // The builder below still contains loopback SANs; malformed URLs are rejected by HTTP client.
        }
        for (String loop : new String[]{"localhost", "127.0.0.1"}) {
            String key = (isIp(loop) ? "ip:" : "dns:") + loop;
            if (seen.add(key)) {
                names.add(new GeneralName(isIp(loop) ? GeneralName.iPAddress : GeneralName.dNSName, loop));
            }
        }
        return names.toArray(GeneralName[]::new);
    }

    private static boolean isIp(String host) {
        return host.matches("\\d{1,3}(\\.\\d{1,3}){3}") || host.contains(":");
    }

    static boolean verifyCertSignedBy(X509Certificate cert, X509Certificate issuer) {
        try {
            cert.verify(issuer.getPublicKey());
            if (!cert.getIssuerX500Principal().equals(issuer.getSubjectX500Principal())) return false;
            cert.checkValidity();
            return true;
        } catch (Exception ex) {
            return false;
        }
    }

    static String sign(Object value, PrivateKey key) {
        try {
            byte[] canonical = JSON.writeValueAsBytes(canonicalTree(JSON.valueToTree(value)));
            Signature signer = Signature.getInstance("SHA256withECDSA");
            signer.initSign(key);
            signer.update(canonical);
            return Base64.getEncoder().encodeToString(signer.sign());
        } catch (Exception ex) {
            throw new IllegalStateException("签名失败", ex);
        }
    }

    static boolean verify(Object value, String signatureBase64, PublicKey key) {
        try {
            byte[] canonical = JSON.writeValueAsBytes(canonicalTree(JSON.valueToTree(value)));
            Signature verifier = Signature.getInstance("SHA256withECDSA");
            verifier.initVerify(key);
            verifier.update(canonical);
            return verifier.verify(Base64.getDecoder().decode(signatureBase64));
        } catch (Exception ex) {
            return false;
        }
    }

    /** Signs an arbitrary JSON manifest after removing the signature member. */
    static JsonNode signManifest(JsonNode manifest, PrivateKey key) {
        ObjectNode copy = manifest.deepCopy();
        copy.remove("signature");
        String signature = sign(copy, key);
        copy.put("signature", signature);
        return copy;
    }

    static boolean verifyManifest(JsonNode manifest, PublicKey key) {
        if (manifest == null || !manifest.has("signature") || !manifest.get("signature").isTextual()) return false;
        String signature = manifest.get("signature").asText();
        ObjectNode copy = manifest.deepCopy();
        copy.remove("signature");
        return verify(copy, signature, key);
    }

    static JsonNode canonicalTree(JsonNode node) {
        if (node == null || node.isNull() || node.isValueNode()) return node;
        if (node.isArray()) {
            ArrayNode array = JSON.createArrayNode();
            for (JsonNode child : node) array.add(canonicalTree(child));
            return array;
        }
        Map<String, JsonNode> sorted = new TreeMap<>();
        Iterator<Map.Entry<String, JsonNode>> fields = node.fields();
        while (fields.hasNext()) {
            Map.Entry<String, JsonNode> entry = fields.next();
            sorted.put(entry.getKey(), canonicalTree(entry.getValue()));
        }
        ObjectNode result = JSON.createObjectNode();
        sorted.forEach(result::set);
        return result;
    }

    static String sha256(byte[] bytes) {
        try {
            return hex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    static String sha256Text(String text) {
        return sha256(text.getBytes(StandardCharsets.UTF_8));
    }

    static String hex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) sb.append(String.format("%02x", b));
        return sb.toString();
    }

    static String base64(byte[] bytes) {
        return Base64.getEncoder().encodeToString(bytes);
    }

    static byte[] unbase64(String value) {
        return Base64.getDecoder().decode(value);
    }

    static String randomToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    static String randomSecret() {
        return randomToken();
    }

    static String nonce() {
        return randomToken();
    }

    static String encrypt(byte[] plain, String token) {
        try {
            byte[] key = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
            byte[] iv = new byte[12];
            RANDOM.nextBytes(iv);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, iv));
            byte[] ciphertext = cipher.doFinal(plain);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            out.writeBytes(iv);
            out.writeBytes(ciphertext);
            return base64(out.toByteArray());
        } catch (Exception ex) {
            throw new IllegalStateException("密钥加密失败", ex);
        }
    }

    static byte[] decrypt(String encoded, String token) {
        try {
            byte[] all = unbase64(encoded);
            byte[] key = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, all, 0, 12));
            return cipher.doFinal(all, 12, all.length - 12);
        } catch (Exception ex) {
            throw new IllegalStateException("无法解密节点密钥：IPC token 不匹配或密钥库损坏", ex);
        }
    }

    static String encodePrivate(PrivateKey key, String token) {
        return encrypt(key.getEncoded(), token);
    }

    static PrivateKey decodePrivate(String encoded, String token) {
        byte[] pkcs8 = decrypt(encoded, token);
        try {
            return KeyFactory.getInstance("EC").generatePrivate(new java.security.spec.PKCS8EncodedKeySpec(pkcs8));
        } catch (Exception ex) {
            throw new IllegalStateException("节点私钥格式损坏", ex);
        }
    }

    /** Argon2id (v=19, m=19456 KiB, t=2, p=1), 16-byte salt and 32-byte output. */
    static String argon2(String password) {
        byte[] salt = new byte[16];
        RANDOM.nextBytes(salt);
        byte[] hash = argon2Raw(password.toCharArray(), salt, 32);
        return "argon2id$v=19$m=19456,t=2,p=1$" + base64(salt) + "$" + base64(hash);
    }

    static boolean verifyArgon2(String password, String encoded) {
        try {
            String[] parts = encoded.split("\\$");
            if (parts.length != 5 || !"argon2id".equals(parts[0])) return false;
            byte[] salt = unbase64(parts[3]);
            byte[] expected = unbase64(parts[4]);
            byte[] actual = argon2Raw(password.toCharArray(), salt, expected.length);
            return MessageDigest.isEqual(expected, actual);
        } catch (Exception ex) {
            return false;
        }
    }

    private static byte[] argon2Raw(char[] password, byte[] salt, int length) {
        Argon2Parameters params = new Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
                .withVersion(Argon2Parameters.ARGON2_VERSION_13)
                .withIterations(2).withMemoryAsKB(19456).withParallelism(1).withSalt(salt).build();
        Argon2BytesGenerator generator = new Argon2BytesGenerator();
        generator.init(params);
        byte[] out = new byte[length];
        generator.generateBytes(password, out);
        return out;
    }

    /** RFC 9562 UUIDv7: 48-bit Unix millis, version 7, variant 10. */
    static String uuidv7() {
        long millis = System.currentTimeMillis();
        byte[] random = new byte[10];
        RANDOM.nextBytes(random);
        byte[] bytes = new byte[16];
        bytes[0] = (byte) (millis >>> 40);
        bytes[1] = (byte) (millis >>> 32);
        bytes[2] = (byte) (millis >>> 24);
        bytes[3] = (byte) (millis >>> 16);
        bytes[4] = (byte) (millis >>> 8);
        bytes[5] = (byte) millis;
        bytes[6] = (byte) ((random[0] & 0x0F) | 0x70);
        bytes[7] = random[1];
        bytes[8] = (byte) ((random[2] & 0x3F) | 0x80);
        System.arraycopy(random, 3, bytes, 9, 7);
        StringBuilder sb = new StringBuilder(36);
        for (int i = 0; i < bytes.length; i++) {
            if (i == 4 || i == 6 || i == 8 || i == 10) sb.append('-');
            sb.append(String.format("%02x", bytes[i]));
        }
        return sb.toString();
    }
}
