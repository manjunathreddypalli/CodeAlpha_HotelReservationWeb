package com.hotel.reservation.security;

import com.hotel.reservation.model.UserAccount;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.util.Collection;
import java.util.List;

/**
 * Spring Security UserDetails wrapper backed by SQLite UserAccount.
 */
public class AuthenticatedUserPrincipal implements UserDetails {
    private final int userId;
    private final String username;
    private final String passwordHash;
    private final String roleName;
    private final boolean verified;

    public AuthenticatedUserPrincipal(UserAccount account) {
        this.userId = account.getUserId();
        this.username = account.getEmail() != null ? account.getEmail() : account.getPhone();
        this.passwordHash = account.getPasswordHash();
        this.roleName = account.getRoleName();
        this.verified = account.isVerified();
    }

    public int getUserId() {
        return userId;
    }

    public String getRoleName() {
        return roleName;
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return List.of(new SimpleGrantedAuthority(roleName));
    }

    @Override
    public String getPassword() {
        return passwordHash;
    }

    @Override
    public String getUsername() {
        return username;
    }

    @Override
    public boolean isAccountNonExpired() {
        return true;
    }

    @Override
    public boolean isAccountNonLocked() {
        return true;
    }

    @Override
    public boolean isCredentialsNonExpired() {
        return true;
    }

    @Override
    public boolean isEnabled() {
        return verified;
    }
}
