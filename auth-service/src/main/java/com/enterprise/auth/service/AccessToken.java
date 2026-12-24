package com.enterprise.auth.service;

public record AccessToken(String value, long expiresInSeconds) {
}
