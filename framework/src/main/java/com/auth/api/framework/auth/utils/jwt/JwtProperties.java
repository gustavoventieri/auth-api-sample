package com.auth.api.framework.auth.utils.jwt;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

/**
 * @param privateKey chave privada RSA em PEM (PKCS#8). Opcional: se vazia, um par efêmero é gerado no boot
 *                   (tokens deixam de valer a cada restart — use apenas em desenvolvimento).
 * @param publicKey  chave pública RSA em PEM (X.509). Opcional: se vazia, é derivada da chave privada.
 * @param keyId      identificador (`kid`) publicado no JWKS e no header dos tokens. Opcional.
 */
@ConfigurationProperties(prefix = "app.jwt")
public record JwtProperties(
        String privateKey,
        String publicKey,
        String keyId,
        String issuer,
        Duration expiration
) {
}
