package com.app.Controllers;

import com.app.Infrastructure.security.SessionManager;
import com.app.Model.Enum.RolUser;
import com.app.Service.AuthService;
import com.app.Utils.ValidationUtils;

import java.awt.Component;

public class AuthController extends BaseController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    public AuthController() {
        this.authService = new AuthService();
    }

    public void login(String email, String password, Component parent,
                      Runnable onSuccess, OnError onError) {
        if (email == null || email.isBlank() || password == null || password.isBlank()) {
            onError.onError("Los campos son obligatorios.", null);
            return;
        }

        String normalizedEmail = email.trim();
        log.info("Iniciando sesión para: {}", normalizedEmail);
        runAsyncVoid(
                () -> authService.Login(normalizedEmail, password),
                () -> {
                    log.info("Login exitoso para: {}", normalizedEmail);
                    onSuccess.run();
                },
                (msg, ex) -> {
                    log.warn("Login fallido para {}: {}", normalizedEmail, msg);
                    onError.onError(msg != null ? msg : "Error de autenticación.", ex);
                }
        );
    }

    public void logout(Component parent, Runnable onSuccess) {
        boolean confirmed = showConfirmation(
                parent, "¿Seguro que deseas cerrar sesión?",
                "Cerrar Sesión");
        if (!confirmed) return;

        log.info("Cerrando sesión del usuario: {}", getActiveUserName());
        runAsyncVoid(
                authService::logout,
                () -> {
                    log.info("Sesión cerrada correctamente");
                    onSuccess.run();
                },
                (msg, ex) -> {
                    log.warn("Error al cerrar sesión: {}", msg);
                    onSuccess.run();
                }
        );
    }

    public String getActiveUserName() {
        try {
            return SessionManager.getFullName();
        } catch (IllegalStateException e) {
            return "";
        }
    }

    /**
     * Auto-registro público de un nuevo empleado (siempre con rol {@link RolUser#Empleado}).
     */
    public void registerSelf(String firstName, String lastName, String email,
                             String password, String confirmPassword,
                             Component parent, Runnable onSuccess, OnError onError) {
        if (firstName == null || firstName.isBlank()) {
            onError.onError("El nombre es obligatorio.", null);
            return;
        }
        if (lastName == null || lastName.isBlank()) {
            onError.onError("El apellido es obligatorio.", null);
            return;
        }
        if (!ValidationUtils.isValidEmail(email)) {
            onError.onError("Ingrese un correo electrónico válido.", null);
            return;
        }
        if (password == null || password.length() < 6) {
            onError.onError("La contraseña debe tener al menos 6 caracteres.", null);
            return;
        }
        if (!password.equals(confirmPassword)) {
            onError.onError("Las contraseñas no coinciden.", null);
            return;
        }

        String cleanEmail = email.trim();
        log.info("Auto-registro de nuevo usuario: {}", cleanEmail);
        runAsyncVoid(
                () -> authService.registerSelf(firstName.trim(), lastName.trim(), cleanEmail, password, confirmPassword),
                () -> {
                    log.info("Auto-registro exitoso para: {}", cleanEmail);
                    showSuccess(parent, "Cuenta creada correctamente. Ya puedes iniciar sesión.");
                    onSuccess.run();
                },
                (msg, ex) -> {
                    log.warn("Auto-registro fallido para {}: {}", cleanEmail, msg);
                    onError.onError(msg != null ? msg : "No se pudo crear la cuenta.", ex);
                }
        );
    }

    /**
     * Registra un nuevo empleado en PostgreSQL (solo administradores).
     */
    public void registerEmployee(String email, String password,
                                 String fullName, RolUser role, Component parent,
                                 Runnable onSuccess, OnError onError) {
        if (!SessionManager.isAdmin()) {
            showError(parent, "Solo el administrador puede registrar empleados.");
            return;
        }
        if (!validateRegistrationFields(email, password, fullName, onError)) {
            return;
        }
        String cleanEmail = email.trim();
        log.info("Registrando empleado: {} ({})", fullName, cleanEmail);
        runAsyncVoid(
                () -> authService.registerEmployee(cleanEmail, password, fullName.trim(), role),
                () -> {
                    log.info("Registro exitoso para: {}", cleanEmail);
                    showSuccess(parent, "Empleado \"" + fullName.trim() + "\" registrado exitosamente.");
                    onSuccess.run();
                },
                (msg, ex) -> {
                    log.warn("Registro fallido para {}: {}", cleanEmail, msg);
                    onError.onError("No se pudo registrar empleado: " + msg, ex);
                }
        );
    }

    private boolean validateRegistrationFields(String email, String password,
                                               String fullName, OnError onError) {
        if (fullName == null || fullName.isBlank()) {
            onError.onError("El nombre completo es obligatorio.", null);
            return false;
        }
        if (!ValidationUtils.isValidEmail(email)) {
            onError.onError("Ingrese un correo electrónico válido.", null);
            return false;
        }
        if (password == null || password.length() < 6) {
            onError.onError("La contraseña debe tener al menos 6 caracteres.", null);
            return false;
        }
        return true;
    }

    public boolean IsSessionActive() {
        return SessionManager.isActive();
    }

    public boolean IsAdmin() {
        return SessionManager.isAdmin();
    }
}
