package com.app.Config;

import io.github.cdimascio.dotenv.Dotenv;

/**
 * Proveedor centralizado de configuración.
 * Prioridad de lectura:
 * 1. Variables de entorno del sistema operativo ({@code System.getenv}).
 * 2. Archivo {@code .env} en el directorio de trabajo (vía {@code dotenv-java}).
 */
public class AppConfig {

    private static final Dotenv DOTENV = Dotenv.configure()
            .directory("./")
            .ignoreIfMissing()
            .load();

    private AppConfig() {
    }

    public static String get(String key) {
        String value = getOptional(key);
        if (value == null || value.isBlank()) {
            if ("DB_URL".equals(key)) {
                String host = getOrDefault("DB_HOST", "localhost");
                String port = getOrDefault("DB_PORT", "5432");
                String dbName = getOrDefault("DB_NAME", "compraventa");
                return String.format("jdbc:postgresql://%s:%s/%s", host, port, dbName);
            }
            throw new IllegalStateException(
                    "Variable de configuración '" + key + "' no encontrada. "
                            + "Copia '.env.example' como '.env' o define la variable de entorno.");
        }
        return value.trim();
    }

    public static String getOrDefault(String key, String defaultValue) {
        String value = getOptional(key);
        return (value == null || value.isBlank()) ? defaultValue : value.trim();
    }

    private static String getOptional(String key) {
        String env = System.getenv(key);
        if (env != null && !env.isBlank()) {
            return env;
        }
        return DOTENV.get(key);
    }
}
