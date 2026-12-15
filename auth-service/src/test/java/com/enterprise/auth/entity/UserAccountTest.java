package com.enterprise.auth.entity;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class UserAccountTest {

    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper().findAndRegisterModules();
    }

    @Test
    void passwordHashIsExcludedFromJsonSerialization() throws Exception {
        UserAccount user = new UserAccount("buyer_1", "buyer@example.com",
                "$2a$10$examplehashedpasswordvalue", new Role("CUSTOMER"));

        String json = objectMapper.writeValueAsString(user);

        assertThat(json).doesNotContain("passwordHash");
        assertThat(json).doesNotContain("password_hash");
        assertThat(json).doesNotContain("$2a$10$examplehashedpasswordvalue");
    }

    @Test
    void passwordHashIsExcludedFromToString() {
        String passwordHash = "$2a$10$examplehashedpasswordvalue";
        UserAccount user = new UserAccount("buyer_1", "buyer@example.com", passwordHash,
                new Role("CUSTOMER"));

        assertThat(user.toString()).doesNotContain(passwordHash);
        assertThat(user.toString()).doesNotContain("passwordHash");
    }
}