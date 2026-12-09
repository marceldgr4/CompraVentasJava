package com.app;

import com.app.Infrastructure.security.SessionManager;
import com.app.Model.Dao.EmployeeDao;
import com.app.Model.Enum.RolUser;
import com.app.Model.domain.Employee;
import com.app.Service.EmployeeService;
import com.app.Service.exceptions.ServiceException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class EmployeeServiceTest {

    @AfterEach
    void cleanupSession() {
        SessionManager.endSession();
    }

    @Test
    void systemAdminCannotBeDeletedDisabledOrDowngraded() {
        InMemoryEmployeeDao dao = new InMemoryEmployeeDao();
        Employee sysAdmin = new Employee("00000000-0000-0000-0000-000000000001", "admin@compraventa.com", "Administrador Demo", RolUser.Admin, true);
        sysAdmin.setSystemAdmin(true);
        dao.save(sysAdmin);

        SessionManager.startSession("other-admin", "Otro Admin", RolUser.Admin);
        EmployeeService service = new EmployeeService(dao);

        assertThrows(ServiceException.class, () -> service.delete(sysAdmin.getId()));
        assertThrows(ServiceException.class, () -> service.setActive(sysAdmin.getId(), false));

        Employee downgraded = new Employee(sysAdmin.getId(), sysAdmin.getEmail(), "Admin", RolUser.Empleado, true);
        assertThrows(ServiceException.class, () -> service.update(downgraded));

        Employee deactivated = new Employee(sysAdmin.getId(), sysAdmin.getEmail(), "Admin", RolUser.Admin, false);
        assertThrows(ServiceException.class, () -> service.update(deactivated));
    }

    @Test
    void nonAdminCannotManageEmployeesButCanUpdateOwnName() throws Exception {
        InMemoryEmployeeDao dao = new InMemoryEmployeeDao();
        Employee emp = new Employee("emp-1", "emp@compraventa.com", "Juan Perez", RolUser.Empleado, true);
        dao.save(emp);

        SessionManager.startSession("emp-1", "Juan Perez", RolUser.Empleado);
        EmployeeService service = new EmployeeService(dao);

        assertThrows(ServiceException.class, service::findAll);
        assertThrows(ServiceException.class, () -> service.delete("emp-1"));

        service.updateOwnName("emp-1", "Juan Carlos Perez");
        assertEquals("Juan Carlos Perez", emp.getFullName());
    }

    private static class InMemoryEmployeeDao extends EmployeeDao {
        private final Map<String, Employee> store = new HashMap<>();

        @Override
        public Optional<Employee> findById(String id) {
            return Optional.ofNullable(store.get(id));
        }

        @Override
        public Employee save(Employee employee) {
            store.put(employee.getId(), employee);
            return employee;
        }

        @Override
        public boolean updateOwnName(String id, String fullName) {
            Employee e = store.get(id);
            if (e == null) return false;
            e.setFullName(fullName);
            return true;
        }
    }
}
