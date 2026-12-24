package com.enterprise.auth.service;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.interfaces.RSAPublicKey;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.Set;

import com.enterprise.auth.config.JwtConfiguration;
import com.enterprise.auth.config.JwtProperties;
import com.enterprise.auth.entity.Role;
import com.enterprise.auth.entity.UserAccount;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;

class JwtTokenServiceTest {

    private static final Instant FIXED_ISSUED_AT = Instant.parse("2030-01-02T03:04:05Z");
    private static final long TTL_SECONDS = 900;
    private static final long MAX_TTL_SECONDS = 86_400;
    private static final String KEY_CONFIGURATION_GUIDANCE = "Configure JWT_PRIVATE_KEY_BASE64 as a PKCS#8 RSA private key and "
            + "JWT_PUBLIC_KEY_BASE64 as its matching X.509 RSA public key";

    private KeyPair keyPair;
    private JwtProperties properties;
    private JwtTokenService jwtTokenService;
    private JwtDecoder jwtDecoder;
    private LoginUserDetails user;

    @BeforeEach
    void setUp() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        keyPair = generator.generateKeyPair();
        properties = propertiesFor(keyPair, TTL_SECONDS);
        JwtConfiguration configuration = new JwtConfiguration();
        jwtTokenService = new JwtTokenService(configuration.jwtEncoder(properties), properties,
                Clock.fixed(FIXED_ISSUED_AT, ZoneOffset.UTC));
        jwtDecoder = NimbusJwtDecoder.withPublicKey((RSAPublicKey) keyPair.getPublic())
                .signatureAlgorithm(SignatureAlgorithm.RS256)
                .build();
        user = new LoginUserDetails(new UserAccount("arkya", "arkya@example.com", "never-claim-this-hash",
                new Role("CUSTOMER")));
    }

    @Test
    void createsRs256TokenWithExpectedClaimsAndVerifiableSignature() {
        AccessToken accessToken = jwtTokenService.generateAccessToken(user);
        String[] compactParts = accessToken.value().split("\\.");
        Jwt decoded = jwtDecoder.decode(accessToken.value());

        assertThat(compactParts).hasSize(3);
        assertThat(decoded.getHeaders().get("alg")).isEqualTo("RS256");
        assertThat(decoded.getSubject()).isEqualTo(user.getUserId().toString());
        assertThat(decoded.getClaimAsString("username")).isEqualTo("arkya");
        assertThat(decoded.getClaimAsStringList("roles")).containsExactly("CUSTOMER");
        assertThat(decoded.getIssuer().toString()).isEqualTo(properties.issuer());
        assertThat(decoded.getAudience()).containsExactly(properties.audience());
        assertThat(decoded.getIssuedAt()).isEqualTo(FIXED_ISSUED_AT);
        assertThat(decoded.getExpiresAt()).isEqualTo(FIXED_ISSUED_AT.plusSeconds(TTL_SECONDS));
        assertThat(accessToken.expiresInSeconds()).isEqualTo(TTL_SECONDS);
        assertThat(decoded.getClaims()).doesNotContainKeys("password", "passwordHash", "password_hash");
    }

    @Test
    void rejectsMissingSigningKeysWithClearConfigurationError() {
        JwtProperties missingKeys = new JwtProperties("", "", "issuer", "audience", TTL_SECONDS);

        assertThatThrownBy(() -> new JwtConfiguration().jwtEncoder(missingKeys))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("JWT signing keys are missing")
                .hasMessageContaining("JWT_PRIVATE_KEY_BASE64")
                .hasMessageContaining("JWT_PUBLIC_KEY_BASE64");
    }

    @Test
    void rejectsMismatchedSigningKeyPair() throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        KeyPair differentKeyPair = generator.generateKeyPair();
        JwtProperties mismatchedProperties = propertiesFor(
                keyPair.getPrivate(), differentKeyPair.getPublic(), TTL_SECONDS);

        assertInvalidSigningKeys(mismatchedProperties,
                mismatchedProperties.privateKeyBase64(), mismatchedProperties.publicKeyBase64());
    }

    @Test
    void rejectsInvalidBase64PrivateKeyWithoutExposingConfigurationValue() {
        String invalidPrivateKey = "PRIVATE_KEY_BASE64_SENTINEL!";
        JwtProperties invalidProperties = new JwtProperties(invalidPrivateKey,
                properties.publicKeyBase64(), properties.issuer(), properties.audience(), TTL_SECONDS);

        assertInvalidSigningKeys(invalidProperties, invalidPrivateKey);
    }

    @Test
    void rejectsInvalidBase64PublicKeyWithoutExposingConfigurationValue() {
        String invalidPublicKey = "PUBLIC_KEY_BASE64_SENTINEL!";
        JwtProperties invalidProperties = new JwtProperties(properties.privateKeyBase64(),
                invalidPublicKey, properties.issuer(), properties.audience(), TTL_SECONDS);

        assertInvalidSigningKeys(invalidProperties, properties.privateKeyBase64(), invalidPublicKey);
    }

    @Test
    void rejectsMalformedPrivateKeyDerWithoutExposingKeyMaterial() {
        String malformedPrivateKey = Base64.getEncoder().encodeToString(new byte[] {1, 2, 3, 4});
        JwtProperties invalidProperties = new JwtProperties(malformedPrivateKey,
                properties.publicKeyBase64(), properties.issuer(), properties.audience(), TTL_SECONDS);

        assertInvalidSigningKeys(invalidProperties, malformedPrivateKey);
    }

    @Test
    void rejectsMalformedPublicKeyDerWithoutExposingKeyMaterial() {
        String malformedPublicKey = Base64.getEncoder().encodeToString(new byte[] {5, 6, 7, 8});
        JwtProperties invalidProperties = new JwtProperties(properties.privateKeyBase64(),
                malformedPublicKey, properties.issuer(), properties.audience(), TTL_SECONDS);

        assertInvalidSigningKeys(invalidProperties, properties.privateKeyBase64(), malformedPublicKey);
    }

    @Test
    void rejectsRsaKeyPairBelow2048Bits() throws Exception {
        KeyPair weakKeyPair = generateRsaKeyPair(1024);
        JwtProperties weakProperties = propertiesFor(weakKeyPair, TTL_SECONDS);

        assertInvalidSigningKeys(weakProperties,
                weakProperties.privateKeyBase64(), weakProperties.publicKeyBase64());
    }

    @Test
    void validatesAccessTokenLifetimeBoundaries() {
        Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

        assertTtlInvalid(validator, 0);
        assertTtlInvalid(validator, -1);
        assertTtlValid(validator, TTL_SECONDS);
        assertTtlValid(validator, MAX_TTL_SECONDS);
        assertTtlInvalid(validator, MAX_TTL_SECONDS + 1);
    }

    @Test
    void rejectsAboveMaximumTtlDuringConfigurationStartupBeforeTokenServiceCreation() throws Exception {
        KeyPair testKeyPair = generateRsaKeyPair(2048);
        String privateKey = Base64.getEncoder().encodeToString(testKeyPair.getPrivate().getEncoded());
        String publicKey = Base64.getEncoder().encodeToString(testKeyPair.getPublic().getEncoded());

        new ApplicationContextRunner()
                .withUserConfiguration(JwtConfiguration.class, JwtTokenService.class)
                .withPropertyValues(
                        "auth.jwt.private-key-base64=" + privateKey,
                        "auth.jwt.public-key-base64=" + publicKey,
                        "auth.jwt.issuer=test-issuer",
                        "auth.jwt.audience=test-audience",
                        "auth.jwt.access-token-ttl-seconds=" + (MAX_TTL_SECONDS + 1))
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(context.getStartupFailure()).isNotNull();
                    assertThat(allFailureMessages(context.getStartupFailure()))
                            .contains("accessTokenTtlSeconds", "86400");
                });
    }

    private void assertInvalidSigningKeys(JwtProperties invalidProperties, String... sensitiveValues) {
        Throwable failure = catchThrowable(() -> new JwtConfiguration().jwtEncoder(invalidProperties));

        assertThat(failure)
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Invalid JWT signing keys. " + KEY_CONFIGURATION_GUIDANCE);
        String failureMessages = allFailureMessages(failure);
        for (String sensitiveValue : sensitiveValues) {
            assertThat(failureMessages).doesNotContain(sensitiveValue);
        }
    }

    private void assertTtlInvalid(Validator validator, long ttlSeconds) {
        Set<ConstraintViolation<JwtProperties>> violations = validator.validate(propertiesFor(keyPair, ttlSeconds));
        assertThat(violations).extracting(violation -> violation.getPropertyPath().toString())
                .contains("accessTokenTtlSeconds");
    }

    private void assertTtlValid(Validator validator, long ttlSeconds) {
        assertThat(validator.validate(propertiesFor(keyPair, ttlSeconds))).isEmpty();
    }

    private static String allFailureMessages(Throwable failure) {
        StringBuilder messages = new StringBuilder();
        for (Throwable current = failure; current != null; current = current.getCause()) {
            if (current.getMessage() != null) {
                messages.append(current.getMessage()).append('\n');
            }
        }
        return messages.toString();
    }

    private static KeyPair generateRsaKeyPair(int bits) throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(bits);
        return generator.generateKeyPair();
    }

    private JwtProperties propertiesFor(KeyPair pair, long ttlSeconds) {
        return propertiesFor(pair.getPrivate(), pair.getPublic(), ttlSeconds);
    }

    private JwtProperties propertiesFor(PrivateKey privateKey, PublicKey publicKey, long ttlSeconds) {
        return new JwtProperties(
                Base64.getEncoder().encodeToString(privateKey.getEncoded()),
                Base64.getEncoder().encodeToString(publicKey.getEncoded()),
                "https://auth.example.test", "enterprise-api", ttlSeconds);
    }
}
