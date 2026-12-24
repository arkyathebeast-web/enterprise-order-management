package com.enterprise.auth.controller;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPublicKey;
import java.util.Base64;
import java.util.Optional;

import com.enterprise.auth.config.JwtConfiguration;
import com.enterprise.auth.config.SecurityConfiguration;
import com.enterprise.auth.entity.Role;
import com.enterprise.auth.entity.UserAccount;
import com.enterprise.auth.exception.GlobalExceptionHandler;
import com.enterprise.auth.repository.UserRepository;
import com.enterprise.auth.service.LoginService;
import com.enterprise.auth.service.LoginUserDetailsService;
import com.enterprise.auth.service.JwtTokenService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;

import static org.mockito.Mockito.when;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = LoginController.class,
        excludeAutoConfiguration = UserDetailsServiceAutoConfiguration.class)
@Import({SecurityConfiguration.class, GlobalExceptionHandler.class,
        JwtConfiguration.class, LoginUserDetailsService.class,
        LoginService.class, JwtTokenService.class})
class LoginAuthenticationMvcTest {

    private static final KeyPair TEST_KEY_PAIR = generateTestKeyPair();

    @DynamicPropertySource
    static void jwtProperties(DynamicPropertyRegistry registry) {
        registry.add("auth.jwt.private-key-base64", () -> Base64.getEncoder()
                .encodeToString(TEST_KEY_PAIR.getPrivate().getEncoded()));
        registry.add("auth.jwt.public-key-base64", () -> Base64.getEncoder()
                .encodeToString(TEST_KEY_PAIR.getPublic().getEncoded()));
        registry.add("auth.jwt.issuer", () -> "https://auth.test.local");
        registry.add("auth.jwt.audience", () -> "enterprise-api-test");
        registry.add("auth.jwt.access-token-ttl-seconds", () -> "900");
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @MockitoBean
    private UserRepository userRepository;

    @Test
    void realAuthenticationChainAcceptsTrimmedUsernameAndBcryptPassword() throws Exception {
        UserAccount account = new UserAccount("arkya", "arkya@example.com",
                passwordEncoder.encode("MyPassword123"), new Role("CUSTOMER"));
        when(userRepository.findByUsernameIgnoreCase("arkya")).thenReturn(Optional.of(account));

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"  arkya  ","password":"MyPassword123"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("arkya"))
                .andExpect(jsonPath("$.roles[0]").value("CUSTOMER"))
                .andExpect(jsonPath("$.tokenType").value("Bearer"))
                .andExpect(jsonPath("$.expiresIn").value(900))
                .andExpect(header().doesNotExist("Set-Cookie"))
                .andExpect(header().doesNotExist("JSESSIONID"));

        String issuedToken = mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"arkya","password":"MyPassword123"}
                                """))
                .andReturn().getResponse().getContentAsString();
        String compactToken = new com.fasterxml.jackson.databind.ObjectMapper()
                .readTree(issuedToken).get("accessToken").asText();
        String[] compactSections = compactToken.split("\\.");
        assertThat(compactSections).hasSize(3);
        JwtDecoder testDecoder = NimbusJwtDecoder.withPublicKey((RSAPublicKey) TEST_KEY_PAIR.getPublic())
                .signatureAlgorithm(SignatureAlgorithm.RS256)
                .build();
        assertThat(testDecoder.decode(compactToken).getHeaders().get("alg")).isEqualTo("RS256");
    }

    @Test
    void wrongPasswordReturnsGenericUnauthorizedResponse() throws Exception {
        UserAccount account = new UserAccount("arkya", "arkya@example.com",
                passwordEncoder.encode("MyPassword123"), new Role("CUSTOMER"));
        when(userRepository.findByUsernameIgnoreCase("arkya")).thenReturn(Optional.of(account));

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"arkya","password":"wrong-password"}
                                """))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Invalid username or password."))
                .andExpect(jsonPath("$.accessToken").doesNotExist());
    }

    @Test
    void unknownUsernameReturnsSameGenericUnauthorizedResponse() throws Exception {
        when(userRepository.findByUsernameIgnoreCase("unknown")).thenReturn(Optional.empty());

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"unknown","password":"MyPassword123"}
                                """))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Invalid username or password."))
                .andExpect(jsonPath("$.accessToken").doesNotExist());
    }

    @Test
    void disabledAccountReturnsSameGenericUnauthorizedResponse() throws Exception {
        UserAccount account = new UserAccount("disabled", "disabled@example.com",
                passwordEncoder.encode("MyPassword123"), new Role("CUSTOMER"));
        ReflectionTestUtils.setField(account, "enabled", false);
        when(userRepository.findByUsernameIgnoreCase("disabled")).thenReturn(Optional.of(account));

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"disabled","password":"MyPassword123"}
                                """))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Invalid username or password."))
                .andExpect(jsonPath("$.accessToken").doesNotExist());
    }

    @Test
    void privilegedJsonFieldsCannotChangeAuthenticatedIdentityOrRole() throws Exception {
        UserAccount account = new UserAccount("arkya", "arkya@example.com",
                passwordEncoder.encode("MyPassword123"), new Role("CUSTOMER"));
        when(userRepository.findByUsernameIgnoreCase("arkya")).thenReturn(Optional.of(account));

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"arkya","password":"MyPassword123","roles":["ADMIN"],"enabled":false,"userId":"attacker-id","passwordHash":"attacker-hash"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("arkya"))
                .andExpect(jsonPath("$.email").value("arkya@example.com"))
                .andExpect(jsonPath("$.roles[0]").value("CUSTOMER"))
                .andExpect(jsonPath("$.password").doesNotExist())
                .andExpect(jsonPath("$.passwordHash").doesNotExist())
                .andExpect(jsonPath("$.accessToken").exists());
    }

    private static KeyPair generateTestKeyPair() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            return generator.generateKeyPair();
        } catch (Exception exception) {
            throw new ExceptionInInitializerError(exception);
        }
    }
}
