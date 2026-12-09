package com.app.Model.Dao;

import com.app.Infrastructure.DataBase.ConnectionPool;
import com.app.Model.Enum.RolUser;
import com.app.Model.domain.Employee;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public class EmployeeDao extends BaseDao<Employee> {

    private static final String SELECT_COLS =
            "id, email, first_name, last_name, full_name, password_hash, rol, active, is_system_admin";

    public Optional<Employee> findById(String id) throws SQLException {
        String sql = "SELECT " + SELECT_COLS + " FROM public.employees WHERE id = ?::uuid";
        return executeSingle(sql, ps -> ps.setString(1, id), EmployeeDao::mapRow);
    }

    public Optional<Employee> findByEmail(String email) throws SQLException {
        String sql = "SELECT " + SELECT_COLS + " FROM public.employees WHERE LOWER(email) = LOWER(?) LIMIT 1";
        return executeSingle(sql, ps -> ps.setString(1, email.trim()), EmployeeDao::mapRow);
    }

    public boolean existsByEmail(String email) throws SQLException {
        String sql = "SELECT 1 FROM public.employees WHERE LOWER(email) = LOWER(?) LIMIT 1";
        try (Connection con = ConnectionPool.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, email.trim());
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    public List<Employee> findAll() throws SQLException {
        String sql = "SELECT " + SELECT_COLS + " FROM public.employees ORDER BY is_system_admin DESC, full_name ASC";
        return executeList(sql, null, EmployeeDao::mapRow);
    }

    public boolean updateActive(String id, boolean active) throws SQLException {
        String sql = "UPDATE public.employees SET active = ?, updated_at = NOW() WHERE id = ?::uuid";
        return executeUpdate(sql, ps -> {
            ps.setBoolean(1, active);
            ps.setString(2, id);
        });
    }

    public Employee save(Employee employee) throws SQLException {
        if (employee.getId() == null || employee.getId().isBlank()) {
            employee.setId(UUID.randomUUID().toString());
        }
        String sql = """
                INSERT INTO public.employees (
                    id, email, first_name, last_name, full_name, password_hash, rol, active, is_system_admin
                )
                VALUES (?::uuid, LOWER(?), ?, ?, ?, ?, ?::role_user, ?, ?)
                RETURNING id, created_at, updated_at
                """;
        executeInsert(sql, ps -> {
            ps.setString(1, employee.getId());
            ps.setString(2, employee.getEmail().trim());
            ps.setString(3, employee.getFirstName());
            ps.setString(4, employee.getLastName());
            ps.setString(5, employee.getFullName().trim());
            ps.setString(6, employee.getPasswordHash());
            ps.setString(7, (employee.getRol() != null ? employee.getRol() : RolUser.Empleado).name());
            ps.setBoolean(8, employee.isActive());
            ps.setBoolean(9, employee.isSystemAdmin());
        }, rs -> {
            try {
                employee.setId(rs.getString("id"));
            } catch (SQLException e) {
                throw new RuntimeException(e);
            }
        });
        return employee;
    }

    public boolean update(Employee employee) throws SQLException {
        String sql = """
                UPDATE public.employees
                SET full_name = ?,
                    first_name = COALESCE(?, first_name),
                    last_name = COALESCE(?, last_name),
                    rol = ?::role_user,
                    active = ?,
                    updated_at = NOW()
                WHERE id = ?::uuid
                """;
        return executeUpdate(sql, ps -> {
            ps.setString(1, employee.getFullName().trim());
            ps.setString(2, employee.getFirstName());
            ps.setString(3, employee.getLastName());
            ps.setString(4, employee.getRol().name());
            ps.setBoolean(5, employee.isActive());
            ps.setString(6, employee.getId());
        });
    }

    public boolean updateOwnName(String id, String fullName) throws SQLException {
        String sql = "UPDATE public.employees SET full_name = ?, updated_at = NOW() WHERE id = ?::uuid";
        return executeUpdate(sql, ps -> {
            ps.setString(1, fullName.trim());
            ps.setString(2, id);
        });
    }

    public boolean updatePassword(String id, String passwordHash) throws SQLException {
        String sql = "UPDATE public.employees SET password_hash = ?, updated_at = NOW() WHERE id = ?::uuid";
        return executeUpdate(sql, ps -> {
            ps.setString(1, passwordHash);
            ps.setString(2, id);
        });
    }

    public boolean delete(String id) throws SQLException {
        String sql = "DELETE FROM public.employees WHERE id = ?::uuid";
        return executeUpdate(sql, ps -> ps.setString(1, id));
    }

    private static Employee mapRow(ResultSet rs) throws SQLException {
        Employee emp = new Employee(
                rs.getString("id"),
                rs.getString("email"),
                rs.getString("full_name"),
                safeEnum(RolUser.class, rs.getString("rol"), RolUser.Empleado),
                rs.getBoolean("active")
        );
        emp.setFirstName(rs.getString("first_name"));
        emp.setLastName(rs.getString("last_name"));
        emp.setPasswordHash(rs.getString("password_hash"));
        emp.setSystemAdmin(rs.getBoolean("is_system_admin"));
        return emp;
    }
}
