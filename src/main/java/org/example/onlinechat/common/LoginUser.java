package org.example.onlinechat.common;

import com.fasterxml.jackson.annotation.JsonIgnore;

import java.io.Serial;
import java.io.Serializable;
import java.security.Principal;

public record LoginUser(Integer userId, Integer role) implements Serializable, Principal {
    @Serial
    private static final long serialVersionUID = 1L;

    public LoginUser(Integer userId) {
        this(userId, 0);
    }

    @Override
    @JsonIgnore
    public String getName() {
        return userId.toString();
    }
}

