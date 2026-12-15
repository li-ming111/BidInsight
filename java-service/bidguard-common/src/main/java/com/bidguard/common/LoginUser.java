package com.bidguard.common;

import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.util.List;

public record LoginUser(Long id, String username, List<String> roles) {
    public List<SimpleGrantedAuthority> authorities() {
        if (roles == null) {
            return List.of();
        }
        return roles.stream().map(r -> new SimpleGrantedAuthority("ROLE_" + r)).toList();
    }
}
