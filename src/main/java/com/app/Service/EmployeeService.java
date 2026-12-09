package com.app.Service;

import com.app.Infrastructure.security.SessionManager;
import com.app.Model.Dao.EmployeeDao;
import com.app.Model.Enum.RolUser;
import com.app.Model.domain.Employee;
import com.app.Service.exceptions.ServiceException;

import java.sql.SQLException;
import java.util.List;

public class EmployeeService {

    private final EmployeeDao employeeDAO;

    public EmployeeService() {
        this(new EmployeeDao());
    }

    public EmployeeService(EmployeeDao employeeDAO) {
        this.employeeDAO = employeeDAO;
    }

    public Employee findById(String id) throws ServiceException {
        if (!SessionManager.isActive()) {
            throw new ServiceException("No hay una sesión activa.");
        }
        if (!SessionManager.isAdmin() && !SessionManager.getEmployeeId().equals(id)) {
            throw new ServiceException("No tienes permisos para consultar otros empleados.");
        }
        try {
            return employeeDAO.findById(id)
                    .orElseThrow(() -> new ServiceException("No se encontró el empleado con ID: " + id));
        } catch (SQLException e) {
            throw new ServiceException("Error al buscar empleado: " + e.getMessage());
        }
    }

    public List<Employee> findAll() throws ServiceException {
        requireAdmin("listar empleados");
        try {
            return employeeDAO.findAll();
        } catch (SQLException e) {
            throw new ServiceException("Error al listar los empleados: " + e.getMessage());
        }
    }

    public void setActive(String id, boolean active) throws ServiceException {
        requireAdmin("cambiar el estado de cuentas");
        try {
            Employee target = employeeDAO.findById(id)
                    .orElseThrow(() -> new ServiceException("No se encontró el empleado con ID: " + id));

            if (!active && target.isSystemAdmin()) {
                throw new ServiceException("La cuenta administradora predeterminada del sistema no puede desactivarse.");
            }
            if (!active && id.equals(SessionManager.getEmployeeId())) {
                throw new ServiceException("No puedes desactivar tu propia cuenta activa.");
            }

            employeeDAO.updateActive(id, active);
        } catch (SQLException e) {
            throw new ServiceException("Error al actualizar el estado: " + e.getMessage());
        }
    }

    public void create(Employee employee) throws ServiceException {
        requireAdmin("crear empleados");
        try {
            employeeDAO.save(employee);
        } catch (SQLException e) {
            throw new ServiceException("Error al crear el empleado: " + e.getMessage());
        }
    }

    public void update(Employee employee) throws ServiceException {
        requireAdmin("editar empleados");
        try {
            Employee existing = employeeDAO.findById(employee.getId())
                    .orElseThrow(() -> new ServiceException("No se encontró el empleado a actualizar."));

            if (existing.isSystemAdmin()) {
                if (employee.getRol() != RolUser.Admin) {
                    throw new ServiceException("No se puede cambiar el rol del administrador predeterminado del sistema.");
                }
                if (!employee.isActive()) {
                    throw new ServiceException("No se puede desactivar al administrador predeterminado del sistema.");
                }
            }

            boolean updated = employeeDAO.update(employee);
            if (!updated) {
                throw new ServiceException("No se pudo actualizar el empleado. Posiblemente no existe.");
            }
        } catch (SQLException e) {
            throw new ServiceException("Error al actualizar el empleado: " + e.getMessage());
        }
    }

    /**
     * Permite a cualquier usuario autenticado actualizar su propio nombre público.
     */
    public void updateOwnName(String employeeId, String newFullName) throws ServiceException {
        if (!SessionManager.isActive() || !SessionManager.getEmployeeId().equals(employeeId)) {
            throw new ServiceException("Solo puedes actualizar tu propio perfil.");
        }
        if (newFullName == null || newFullName.isBlank()) {
            throw new ServiceException("El nombre completo es obligatorio.");
        }
        try {
            boolean updated = employeeDAO.updateOwnName(employeeId, newFullName.trim());
            if (!updated) {
                throw new ServiceException("No se encontró el perfil actual.");
            }
        } catch (SQLException e) {
            throw new ServiceException("Error al actualizar tu nombre: " + e.getMessage());
        }
    }

    public void delete(String id) throws ServiceException {
        requireAdmin("eliminar empleados");
        try {
            Employee target = employeeDAO.findById(id)
                    .orElseThrow(() -> new ServiceException("No se encontró el empleado con ID: " + id));

            if (target.isSystemAdmin()) {
                throw new ServiceException("La cuenta administradora predeterminada del sistema no puede eliminarse.");
            }
            if (id.equals(SessionManager.getEmployeeId())) {
                throw new ServiceException("No puedes eliminar tu propia cuenta activa.");
            }

            boolean deleted = employeeDAO.delete(id);
            if (!deleted) {
                throw new ServiceException("No se pudo eliminar el empleado.");
            }
        } catch (SQLException e) {
            if ("23503".equals(e.getSQLState())) {
                throw new ServiceException(
                        "No se puede eliminar este empleado porque tiene operaciones registradas. Puedes desactivar su cuenta.");
            }
            throw new ServiceException("Error al eliminar el empleado: " + e.getMessage());
        }
    }

    private void requireAdmin(String action) throws ServiceException {
        if (!SessionManager.isAdmin()) {
            throw new ServiceException("Solo el administrador puede: " + action + ".");
        }
    }
}
