package com.hotel.reservation.config;

import com.hotel.reservation.repository.DatabaseConnection;
import jakarta.annotation.PostConstruct;
import org.springframework.stereotype.Component;

import java.sql.SQLException;

@Component
public class DatabaseInitializer {
    private final DatabaseConnection databaseConnection;

    public DatabaseInitializer(DatabaseConnection databaseConnection) {
        this.databaseConnection = databaseConnection;
    }

    @PostConstruct
    public void init() throws SQLException {
        databaseConnection.initializeDatabase();
    }
}
