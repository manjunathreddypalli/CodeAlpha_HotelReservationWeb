package com.hotel.reservation.security;

import com.hotel.reservation.model.UserAccount;
import com.hotel.reservation.repository.AuthRepository;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

import java.sql.SQLException;

@Service
public class DatabaseUserDetailsService implements UserDetailsService {
    private final AuthRepository authRepository;

    public DatabaseUserDetailsService(AuthRepository authRepository) {
        this.authRepository = authRepository;
    }

    @Override
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        try {
            UserAccount account = authRepository.findByEmailOrPhone(username);
            if (account == null) {
                throw new UsernameNotFoundException("User not found: " + username);
            }
            return new AuthenticatedUserPrincipal(account);
        } catch (SQLException e) {
            throw new UsernameNotFoundException("Database error loading user: " + username, e);
        }
    }
}
