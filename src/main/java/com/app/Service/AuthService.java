package com.app.Service;

import com.app.Infrastructure.security.SessionManager;
import com.app.Model.Dao.EmployeeDao;
import com.app.Model.Enum.RolUser;
import com.app.Model.domain.Employee;
import com.app.Utils.ValidationUtils;
import org.mindrot.jbcrypt.BCrypt;

import java.sql.SQLException;
import java.util.Optional;
import java.util.UUID;

/**
 * Servicio de autenticación y registro local contra PostgreSQL.
 * Utiliza BCrypt para hashing y verificación segura de contraseñas.
 */
public class AuthService {

    private static final int BCRYPT_COST = 12;
    private static final int MIN_PASSWORD_LENGTH = 6;

    private final EmployeeDao employeeDao;

    public AuthService() {
        this.employeeDao = new EmployeeDao();
    }

    public AuthService(EmployeeDao employeeDao) {
        this.employeeDao = employeeDao;
    }

    /**
     * Autentica un usuario contra la tabla {@code public.employees} verificando el hash BCrypt.
     */
    public void Login(String email, String password) throws AuthException {
        if (email == null || email.isBlank()) {
            throw new AuthException("El correo electrónico es obligatorio.");
        }
        if (password == null || password.isBlank()) {
            throw new AuthException("La contraseña es obligatoria.");
        }

        String normalizedEmail = email.trim().toLowerCase();
        try {
            Optional<Employee> found = employeeDao.findByEmail(normalizedEmail);
            if (found.isEmpty()) {
                throw new AuthException("Correo o contraseña incorrectos.");
            }

            Employee employee = found.get();
            if (!verifyPassword(password, employee.getPasswordHash())) {
                throw new AuthException("Correo o contraseña incorrectos.");
            }

            if (!employee.isActive()) {
                throw new AuthException("Usuario deshabilitado. Contacta al administrador.");
            }

            SessionManager.startSession(
                    employee.getId(),
                    employee.getFullName(),
                    employee.getRol()
            );
        } catch (SQLException e) {
            throw new AuthException("No se pudo conectar con la base de datos local: " + e.getMessage());
        }
    }

    /**
     * Registro público de nuevos usuarios desde la pantalla de inicio de sesión.
     * Siempre asigna el rol estándar {@link RolUser#Empleado}.
     */
    public Employee registerSelf(
            String firstName,
            String lastName,
            String email,
            String password,
            String confirmPassword) throws AuthException {

        if (firstName == null || firstName.isBlank()) {
            throw new AuthException("El nombre es obligatorio.");
        }
        if (lastName == null || lastName.isBlank()) {
            throw new AuthException("El apellido es obligatorio.");
        }
        if (!ValidationUtils.isValidEmail(email)) {
            throw new AuthException("Ingresa un correo electrónico válido.");
        }
        validatePasswordPair(password, confirmPassword);

        String cleanFirst = firstName.trim();
        String cleanLast = lastName.trim();
        String normalizedEmail = email.trim().toLowerCase();

        try {
            if (employeeDao.existsByEmail(normalizedEmail)) {
                throw new AuthException("El correo electrónico ya se encuentra registrado.");
            }

            Employee employee = new Employee();
            employee.setId(UUID.randomUUID().toString());
            employee.setEmail(normalizedEmail);
            employee.setFirstName(cleanFirst);
            employee.setLastName(cleanLast);
            employee.setFullName(cleanFirst + " " + cleanLast);
            employee.setPasswordHash(hashPassword(password));
            employee.setRol(RolUser.Empleado); // Nunca asignar Admin en registro público
            employee.setActive(true);
            employee.setSystemAdmin(false);

            return employeeDao.save(employee);
        } catch (SQLException e) {
            if ("23505".equals(e.getSQLState())) {
                throw new AuthException("El correo electrónico ya se encuentra registrado.");
            }
            throw new AuthException("Error al registrar usuario en PostgreSQL: " + e.getMessage());
        }
    }

    /**
     * Registro administrativo de empleados (solo ejecutable por un Administrador).
     */
    public void registerEmployee(String email, String password, String fullName, RolUser role) throws AuthException {
        if (!SessionManager.isAdmin()) {
            throw new AuthException("Solo el administrador puede registrar empleados.");
        }
        if (fullName == null || fullName.isBlank()) {
            throw new AuthException("El nombre completo es obligatorio.");
        }
        if (!ValidationUtils.isValidEmail(email)) {
            throw new AuthException("Ingresa un correo electrónico válido.");
        }
        if (password == null || password.length() < MIN_PASSWORD_LENGTH) {
            throw new AuthException("La contraseña debe tener al menos " + MIN_PASSWORD_LENGTH + " caracteres.");
        }

        String normalizedEmail = email.trim().toLowerCase();
        String cleanFullName = fullName.trim();
        RolUser effectiveRole = (role != null) ? role : RolUser.Empleado;

        try {
            if (employeeDao.existsByEmail(normalizedEmail)) {
                throw new AuthException("Ya existe un empleado registrado con ese correo.");
            }

            Employee employee = new Employee();
            employee.setId(UUID.randomUUID().toString());
            employee.setEmail(normalizedEmail);
            String[] parts = cleanFullName.split("\\s+", 2);
            employee.setFirstName(parts[0]);
            employee.setLastName(parts.length > 1 ? parts[1] : "");
            employee.setFullName(cleanFullName);
            employee.setPasswordHash(hashPassword(password));
            employee.setRol(effectiveRole);
            employee.setActive(true);
            employee.setSystemAdmin(false);

            employeeDao.save(employee);
        } catch (SQLException e) {
            if ("23505".equals(e.getSQLState())) {
                throw new AuthException("Ya existe un empleado registrado con ese correo.");
            }
            throw new AuthException("Error al registrar empleado en PostgreSQL: " + e.getMessage());
        }
    }

    /**
     * Cierra la sesión local en memoria.
     */
    public void logout() {
        if (!SessionManager.isActive()) {
            return;
        }
        SessionManager.endSession();
    }

    /**
     * Actualiza la contraseña del usuario actualmente autenticado en PostgreSQL.
     */
    public void updateCurrentUser(String newPassword) throws AuthException {
        if (!SessionManager.isActive()) {
            throw new AuthException("No hay una sesión activa.");
        }
        if (newPassword == null || newPassword.length() < MIN_PASSWORD_LENGTH) {
            throw new AuthException("La contraseña debe tener al menos " + MIN_PASSWORD_LENGTH + " caracteres.");
        }

        try {
            boolean updated = employeeDao.updatePassword(
                    SessionManager.getEmployeeId(),
                    hashPassword(newPassword)
            );
            if (!updated) {
                throw new AuthException("No se encontró la cuenta del usuario actual.");
            }
        } catch (SQLException e) {
            throw new AuthException("Error al actualizar contraseña en PostgreSQL: " + e.getMessage());
        }
    }

    public static String hashPassword(String plainPassword) {
        return BCrypt.hashpw(plainPassword, BCrypt.gensalt(BCRYPT_COST));
    }

    public static boolean verifyPassword(String plainPassword, String storedHash) {
        if (plainPassword == null || storedHash == null || storedHash.isBlank()) {
            return false;
        }
        try {
            return BCrypt.checkpw(plainPassword, storedHash);
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private void validatePasswordPair(String password, String confirmPassword) throws AuthException {
        if (password == null || password.length() < MIN_PASSWORD_LENGTH) {
            throw new AuthException("La contraseña debe tener al menos " + MIN_PASSWORD_LENGTH + " caracteres.");
        }
        if (confirmPassword == null || !password.equals(confirmPassword)) {
            throw new AuthException("Las contraseñas no coinciden.");
        }
    }

    public static class AuthException extends Exception {
        public AuthException(String message) {
            super(message);
        }
    }
}
