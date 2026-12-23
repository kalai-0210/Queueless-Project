package com.queueless.appointment.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * JWT verification settings matching Auth & User Service.
 */
@ConfigurationProperties(prefix = "app.jwt")
public class JwtProperties {

    private String secret;
    private String cookieName = "queueless_token";

    public String getSecret() {
        return secret;
    }

    public void setSecret(String secret) {
        this.secret = secret;
    }

    public String getCookieName() {
        return cookieName;
    }

    public void setCookieName(String cookieName) {
        this.cookieName = cookieName;
    }
}
