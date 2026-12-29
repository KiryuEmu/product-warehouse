package com.productwarehouse.security;

public record IssuedToken(String value, long expiresInSeconds) {
}
