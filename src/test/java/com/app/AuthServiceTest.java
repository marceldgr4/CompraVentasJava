package com.app;

import com.app.Infrastructure.security.SessionManager;
import com.app.Model.Dao.EmployeeDao;
import com.app.Model.Enum.RolUser;
import com.app.Model.domain.Employee;
import com.app.Service.AuthService;
import com.app.Service.AuthService.AuthException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class AuthServiceTest {

    @AfterEach
    void cleanupSession() {
        SessionManager.endSession();
    }

    @Test
    void bcryptHashingAndVerificationWorks() {
        String hash = AuthService.hashPassword("AdminDemo2026!");
        assertNotNull(hash);
        assertTrue(hash.startsWith("$2a$12$"));
        assertTrue(AuthService.verifyPassword("AdminDemo2026!", hash));
        assertFalse(AuthService.verifyPassword("WrongPass!", hash));
        assertFalse(AuthService.verifyPassword("AdminDemo2026!", "invalid-hash"));
    }

    @Test
    void registerSelfAssignsEmpleadoRoleAndPreventsDuplicates() throws Exception {
        InMemoryEmployeeDao dao = new InMemoryEmployeeDao();
        AuthService service = new AuthService(dao);

        Employee created = service.registerSelf("Ana", "Pérez", "ana@ejemplo.com", "Secreto123", "Secreto123");
        assertEquals(RolUser.Empleado, created.getRol());
        assertFalse(created.isSystemAdmin());
        assertTrue(created.isActive());
        assertTrue(AuthService.verifyPassword("Secreto123", created.getPasswordHash()));

        AuthException dup = assertThrows(AuthException.class,
                () -> service.registerSelf("Ana", "Pérez", "ANA@ejemplo.com", "Secreto123", "Secreto123"));
        assertTrue(dup.getMessage().toLowerCase().contains("registrado"));
    }

    @Test
    void loginStartsSessionAndRejectsInvalidOrInactiveUsers() throws Exception {
        InMemoryEmployeeDao dao = new InMemoryEmployeeDao();
        AuthService service = new AuthService(dao);

        Employee admin = new Employee("00000000-0000-0000-0000-000000000001", "admin@compraventa.com", "Administrador Demo", RolUser.Admin, true);
        admin.setPasswordHash(AuthService.hashPassword("AdminDemo2026!"));
        admin.setSystemAdmin(true);
        dao.save(admin);

        service.Login("admin@compraventa.com", "AdminDemo2026!");
        assertTrue(SessionManager.isActive());
        assertTrue(SessionManager.isAdmin());
        assertEquals("Administrador Demo", SessionManager.getFullName());

        service.logout();
        assertFalse(SessionManager.isActive());

        assertThrows(AuthException.class, () -> service.Login("admin@compraventa.com", "malaClave"));

        admin.setActive(false);
        assertThrows(AuthException.class, () -> service.Login("admin@compraventa.com", "AdminDemo2026!"));
    }

    @Test
    void registerEmployeeRequiresAdminSession() {
        InMemoryEmployeeDao dao = new InMemoryEmployeeDao();
        AuthService service = new AuthService(dao);

        SessionManager.startSession("emp-1", "Empleado Normal", RolUser.Empleado);
        assertThrows(AuthException.class,
                () -> service.registerEmployee("nuevo@compraventa.com", "Clave123", "Nuevo User", RolUser.Admin));
    }

    private static class InMemoryEmployeeDao extends EmployeeDao {
        private final Map<String, Employee> store = new HashMap<>();

        @Override
        public Optional<Employee> findByEmail(String email) {
            return store.values().stream()
                    .filter(e -> e.getEmail().equalsIgnoreCase(email.trim()))
                    .findFirst();
        }

        @Override
        public boolean existsByEmail(String email) {
            return findByEmail(email).isPresent();
        }

        @Override
        public Employee save(Employee employee) {
            store.put(employee.getId(), employee);
            return employee;
        }
    }
}
