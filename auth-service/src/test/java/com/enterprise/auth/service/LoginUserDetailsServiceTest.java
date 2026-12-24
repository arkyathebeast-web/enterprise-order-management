package com.enterprise.auth.service;

import java.util.HashSet;
import java.util.Optional;
import java.util.Set;

import com.enterprise.auth.entity.Role;
import com.enterprise.auth.entity.UserAccount;
import com.enterprise.auth.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LoginUserDetailsServiceTest {

    @Mock
    private UserRepository userRepository;

    @Test
    void loadsUsernameAndMapsRolesToSpringAuthorities() {
        UserAccount account = new UserAccount("arkya", "arkya@example.com", "bcrypt-hash", new Role("CUSTOMER"));
        when(userRepository.findByUsernameIgnoreCase("ARKYA")).thenReturn(Optional.of(account));
        LoginUserDetailsService service = new LoginUserDetailsService(userRepository);

        LoginUserDetails userDetails = (LoginUserDetails) service.loadUserByUsername("ARKYA");

        verify(userRepository).findByUsernameIgnoreCase("ARKYA");
        assertThat(userDetails.getUsername()).isEqualTo("arkya");
        assertThat(userDetails.getAuthorities()).extracting(GrantedAuthority::getAuthority)
                .containsExactly("ROLE_CUSTOMER");
        assertThat(userDetails.getRoles()).containsExactly("CUSTOMER");
        assertThat(userDetails.isEnabled()).isTrue();
    }

    @Test
    void daoProviderRejectsDisabledAccountsSupportedByCurrentEntity() {
        PasswordEncoder passwordEncoder = new BCryptPasswordEncoder();
        UserAccount account = new UserAccount("disabled", "disabled@example.com",
                passwordEncoder.encode("MyPassword123"), new Role("CUSTOMER"));
        ReflectionTestUtils.setField(account, "enabled", false);
        LoginUserDetails details = new LoginUserDetails(account);
        LoginUserDetailsService detailsService = new LoginUserDetailsService(userRepository) {
            @Override
            public UserDetails loadUserByUsername(String username) {
                return details;
            }
        };
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider(detailsService);
        provider.setPasswordEncoder(passwordEncoder);

        assertThatThrownBy(() -> provider.authenticate(
                new UsernamePasswordAuthenticationToken("disabled", "MyPassword123")))
                .isInstanceOf(DisabledException.class);
    }

    @Test
    void realProviderAuthenticatesCorrectBCryptPassword() {
        PasswordEncoder encoder = new BCryptPasswordEncoder();
        LoginUserDetailsService detailsService = new LoginUserDetailsService(userRepository) {
            @Override
            public UserDetails loadUserByUsername(String username) {
                return new LoginUserDetails(new UserAccount("arkya", "arkya@example.com",
                        encoder.encode("MyPassword123"), new Role("CUSTOMER")));
            }
        };
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider(detailsService);
        provider.setPasswordEncoder(encoder);

        org.springframework.security.core.Authentication result = provider.authenticate(
                new UsernamePasswordAuthenticationToken("arkya", "MyPassword123"));

        assertThat(result.isAuthenticated()).isTrue();
        assertThat(((LoginUserDetails) result.getPrincipal()).getUsername()).isEqualTo("arkya");
    }

    @Test
    void realProviderRejectsIncorrectPassword() {
        PasswordEncoder encoder = new BCryptPasswordEncoder();
        LoginUserDetailsService detailsService = new LoginUserDetailsService(userRepository) {
            @Override
            public UserDetails loadUserByUsername(String username) {
                return new LoginUserDetails(new UserAccount("arkya", "arkya@example.com",
                        encoder.encode("MyPassword123"), new Role("CUSTOMER")));
            }
        };
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider(detailsService);
        provider.setPasswordEncoder(encoder);

        assertThatThrownBy(() -> provider.authenticate(
                new UsernamePasswordAuthenticationToken("arkya", "wrong-password")))
                .isInstanceOf(BadCredentialsException.class);
    }

    @Test
    void realProviderRejectsUnknownUsernameWithoutExposingIdentity() {
        PasswordEncoder encoder = new BCryptPasswordEncoder();
        LoginUserDetailsService detailsService = new LoginUserDetailsService(userRepository) {
            @Override
            public UserDetails loadUserByUsername(String username) {
                throw new org.springframework.security.core.userdetails.UsernameNotFoundException("Invalid username or password.");
            }
        };
        DaoAuthenticationProvider provider = new DaoAuthenticationProvider(detailsService);
        provider.setPasswordEncoder(encoder);

        assertThatThrownBy(() -> provider.authenticate(
                new UsernamePasswordAuthenticationToken("unknown", "MyPassword123")))
                .isInstanceOf(BadCredentialsException.class)
                .hasMessage("Bad credentials");
    }

    @Test
    void mapsEverySupportedRoleToAGrantedAuthority() {
        for (String roleName : Set.of("CUSTOMER", "ADMIN", "INVENTORY_MANAGER", "PAYMENT_MANAGER")) {
            LoginUserDetails userDetails = new LoginUserDetails(
                    new UserAccount("arkya", "arkya@example.com", "bcrypt-hash", new Role(roleName)));
            assertThat(userDetails.getAuthorities()).extracting(GrantedAuthority::getAuthority)
                    .containsExactly("ROLE_" + roleName);
        }
    }

    @Test
    void mapsMultipleRolesToAllGrantedAuthorities() {
        UserAccount account = new UserAccount("arkya", "arkya@example.com", "bcrypt-hash", new Role("CUSTOMER"));
        ReflectionTestUtils.setField(account, "roles", new HashSet<>(Set.of(
                new Role("CUSTOMER"), new Role("ADMIN"),
                new Role("INVENTORY_MANAGER"), new Role("PAYMENT_MANAGER"))));

        LoginUserDetails userDetails = new LoginUserDetails(account);

        assertThat(userDetails.getAuthorities()).extracting(GrantedAuthority::getAuthority)
                .containsExactlyInAnyOrder("ROLE_CUSTOMER", "ROLE_ADMIN",
                        "ROLE_INVENTORY_MANAGER", "ROLE_PAYMENT_MANAGER");
    }
}