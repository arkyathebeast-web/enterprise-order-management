package com.enterprise.auth.config;

import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.interfaces.RSAPrivateCrtKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.time.Clock;
import java.util.Base64;

import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.nimbusds.jose.proc.SecurityContext;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

@Configuration
@EnableConfigurationProperties(JwtProperties.class)
public class JwtConfiguration {

    @Bean
    Clock jwtClock() {
        return Clock.systemUTC();
    }

    @Bean
    public JwtEncoder jwtEncoder(JwtProperties properties) {
        RSAKey signingKey = loadSigningKey(properties);
        return new NimbusJwtEncoder(new ImmutableJWKSet<SecurityContext>(new JWKSet(signingKey)));
    }

    private RSAKey loadSigningKey(JwtProperties properties) {
        String keyConfigMessage = "Configure JWT_PRIVATE_KEY_BASE64 as a PKCS#8 RSA private key and "
                + "JWT_PUBLIC_KEY_BASE64 as its matching X.509 RSA public key";
        if (properties.privateKeyBase64() == null || properties.privateKeyBase64().isBlank()
                || properties.publicKeyBase64() == null || properties.publicKeyBase64().isBlank()) {
            throw new IllegalStateException("JWT signing keys are missing. " + keyConfigMessage);
        }

        try {
            KeyFactory keyFactory = KeyFactory.getInstance("RSA");
            byte[] privateBytes = Base64.getDecoder().decode(properties.privateKeyBase64());
            byte[] publicBytes = Base64.getDecoder().decode(properties.publicKeyBase64());
            var privateKey = keyFactory.generatePrivate(new PKCS8EncodedKeySpec(privateBytes));
            var publicKey = (RSAPublicKey) keyFactory.generatePublic(new X509EncodedKeySpec(publicBytes));
            if (publicKey.getModulus().bitLength() < 2048) {
                throw new GeneralSecurityException("RSA signing key must be at least 2048 bits");
            }
            if (!(privateKey instanceof RSAPrivateCrtKey rsaPrivateKey)
                    || !rsaPrivateKey.getModulus().equals(publicKey.getModulus())
                    || !rsaPrivateKey.getPublicExponent().equals(publicKey.getPublicExponent())) {
                throw new GeneralSecurityException("RSA public and private keys do not match");
            }
            return new RSAKey.Builder(publicKey)
                    .privateKey(privateKey)
                    .algorithm(com.nimbusds.jose.JWSAlgorithm.RS256)
                    .build();
        } catch (IllegalArgumentException | GeneralSecurityException exception) {
            throw new IllegalStateException("Invalid JWT signing keys. " + keyConfigMessage, exception);
        }
    }
}
