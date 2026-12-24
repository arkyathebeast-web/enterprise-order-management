package com.enterprise.auth.controller;

import java.util.Optional;

import com.enterprise.auth.config.SecurityConfiguration;
import com.enterprise.auth.entity.Role;
import com.enterprise.auth.entity.UserAccount;
import com.enterprise.auth.exception.GlobalExceptionHandler;
import com.enterprise.auth.repository.UserRepository;
import com.enterprise.auth.service.LoginService;
import com.enterprise.auth.service.LoginUserDetailsService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = LoginController.class,
        excludeAutoConfiguration = UserDetailsServiceAutoConfiguration.class)
@Import({SecurityConfiguration.class, GlobalExceptionHandler.class,
        LoginUserDetailsService.class, LoginService.class})
class LoginAuthenticationMvcTest {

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
                .andExpect(header().doesNotExist("Set-Cookie"))
                .andExpect(header().doesNotExist("JSESSIONID"));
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
                .andExpect(jsonPath("$.message").value("Invalid username or password."));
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
                .andExpect(jsonPath("$.message").value("Invalid username or password."));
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
                .andExpect(jsonPath("$.message").value("Invalid username or password."));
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
                .andExpect(jsonPath("$.passwordHash").doesNotExist());
    }
}
