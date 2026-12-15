package com.enterprise.auth.exception;

public class MissingRequiredRoleException extends RuntimeException {

    public MissingRequiredRoleException(String roleName) {
        super("Required role is not configured: " + roleName);
    }
}
