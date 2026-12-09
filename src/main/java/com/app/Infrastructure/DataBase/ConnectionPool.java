package com.app.Infrastructure.DataBase;

import com.app.Infrastructure.logging.LoggerFactory;
import com.app.Config.AppConfig;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.slf4j.Logger;

import java.sql.Connection;
import java.sql.SQLException;

/**
 * Pool de conexiones JDBC administrado con HikariCP para PostgreSQL local.
 */
public class ConnectionPool {

    private static final Logger log = LoggerFactory.getLogger(ConnectionPool.class);

    private static HikariDataSource dataSource;
    private static boolean migrated = false;

    private ConnectionPool() {
    }

    private static synchronized HikariDataSource getOrCreateDataSource() throws SQLException {
        if (dataSource != null && !dataSource.isClosed()) {
            return dataSource;
        }
        try {
            HikariConfig config = new HikariConfig();
            config.setJdbcUrl(AppConfig.get("DB_URL"));
            config.setUsername(AppConfig.get("DB_USERNAME"));
            config.setPassword(AppConfig.get("DB_PASSWORD"));
            config.setMaximumPoolSize(Integer.parseInt(AppConfig.getOrDefault("DB_POOL_SIZE", "10")));
            config.setPoolName(AppConfig.getOrDefault("DB_POOL_NAME", "compraventa_pool"));

            config.setConnectionTimeout(10_000);
            config.setIdleTimeout(600_000);
            config.setMaxLifetime(1_800_000);
            config.setValidationTimeout(5_000);
            config.setConnectionTestQuery("SELECT 1");

            dataSource = new HikariDataSource(config);
            return dataSource;
        } catch (Exception e) {
            throw new SQLException(
                    "No se pudo conectar con PostgreSQL local. Verifica que Docker esté activo (docker compose up -d) y revisa tu archivo .env: "
                            + e.getMessage(),
                    e);
        }
    }

    public static synchronized Connection getConnection() throws SQLException {
        HikariDataSource ds = getOrCreateDataSource();
        Connection conn = ds.getConnection();
        if (!migrated) {
            try {
                DatabaseMigrator.verifyAndMigrate(conn);
                migrated = true;
            } catch (SQLException e) {
                try {
                    conn.close();
                } catch (SQLException ignored) {
                }
                throw e;
            }
        }
        return conn;
    }

    /**
     * Verifica si existe conectividad con PostgreSQL sin romper el flujo de UI.
     */
    public static boolean isAvailable() {
        try (Connection con = getConnection()) {
            return con != null && con.isValid(3);
        } catch (SQLException e) {
            log.warn("PostgreSQL aún no disponible: {}", e.getMessage());
            return false;
        }
    }

    public static synchronized void close() {
        migrated = false;
        if (dataSource != null && !dataSource.isClosed()) {
            dataSource.close();
            dataSource = null;
        }
    }
}
