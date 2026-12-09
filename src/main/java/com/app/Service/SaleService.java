package com.app.Service;

import com.app.Infrastructure.DataBase.ConnectionPool;
import com.app.Infrastructure.security.SessionManager;
import com.app.Model.Dao.SaleDao;
import com.app.Model.domain.Sale;
import com.app.Model.domain.SalesDetail;
import com.app.Service.exceptions.BusinessException;
import com.app.Service.exceptions.ServiceException;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.sql.*;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class SaleService {

    private static final ObjectMapper JSON_MAPPER = new ObjectMapper();
    private final SaleDao saleDao = new SaleDao();

    // ── READ ──────────────────────────────────────────────────────────────────

    public List<Sale> getAllSales() throws ServiceException {
        try {
            return saleDao.findAll();
        } catch (SQLException e) {
            throw new ServiceException("Error al cargar ventas: " + e.getMessage(), e);
        }
    }

    public Sale findById(int id) throws ServiceException {
        try {
            return saleDao.findById(id)
                    .orElseThrow(() -> new ServiceException("Venta " + id + " no encontrada."));
        } catch (SQLException e) {
            throw new ServiceException("Error al buscar venta: " + e.getMessage(), e);
        }
    }

    public List<Sale> findByCliente(int clienteId) throws ServiceException {
        try {
            return saleDao.findClientes(clienteId);
        } catch (SQLException e) {
            throw new ServiceException("Error al buscar ventas del cliente: " + e.getMessage(), e);
        }
    }

    public List<Sale> findByEmployee(String employeeId) throws ServiceException {
        try {
            return saleDao.findByEmployee(employeeId);
        } catch (SQLException e) {
            throw new ServiceException("Error al buscar ventas del empleado: " + e.getMessage(), e);
        }
    }

    public List<Sale> findByDateRange(LocalDate from, LocalDate to) throws ServiceException {
        if (from == null || to == null || from.isAfter(to)) {
            throw new BusinessException("El rango de fechas es inválido: de " + from + " a " + to + ".");
        }
        try {
            return saleDao.findByDateRange(from, to);
        } catch (SQLException e) {
            throw new ServiceException("Error al buscar ventas por fecha: " + e.getMessage(), e);
        }
    }

    // ── CREATE ────────────────────────────────────────────────────────────────

    /**
     * Registra una venta de forma atómica usando {@code register_sale()}.
     */
    public Sale create(Sale sale) throws ServiceException {
        validateSale(sale);

        if (sale.getEmployeeId() == null || sale.getEmployeeId().isEmpty()) {
            sale.setEmployeeId(SessionManager.getEmployeeId());
        }
        if (sale.getSaleDate() == null) {
            sale.setSaleDate(LocalDate.now().atStartOfDay());
        }

        try {
            return saveViaStoredProcedure(sale);
        } catch (SQLException e) {
            String msg = e.getMessage() != null ? e.getMessage() : "";
            if (msg.contains("CV001") || msg.contains("Stock insuficiente") || msg.contains("stock")) {
                throw new BusinessException("Stock insuficiente para uno o más artículos.");
            }
            if (msg.contains("CV002") || msg.contains("no existe")) {
                throw new BusinessException("Uno de los artículos ya no existe en el sistema.");
            }
            throw new ServiceException("Error al guardar la venta: " + msg, e);
        }
    }


    private Sale saveViaStoredProcedure(Sale sale) throws SQLException {
        List<Map<String, Object>> payload = new ArrayList<>();
        for (SalesDetail d : sale.getDetails()) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("article_id", d.getArticleId());
            item.put("amount", d.getAmount());
            item.put("unit_price", d.getUnitPrice());
            payload.add(item);
        }
        String itemsJson;
        try {
            itemsJson = JSON_MAPPER.writeValueAsString(payload);
        } catch (JsonProcessingException e) {
            throw new SQLException("Error al serializar los detalles de venta a JSON", e);
        }

        String sql = "SELECT public.register_sale(?::uuid, ?, ?::jsonb, ?)";
        try (Connection con = ConnectionPool.getConnection();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, sale.getEmployeeId());

            if (sale.getClienteId() > 0) {
                ps.setInt(2, sale.getClienteId());
            } else {
                ps.setNull(2, Types.INTEGER);
            }

            ps.setString(3, itemsJson);
            ps.setString(4, sale.getClienteNombreAnon());

            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) sale.setId(rs.getInt(1));
            }
        }
        return sale;
    }

    // ── DELETE ────────────────────────────────────────────────────────────────

    public void delete(int id) throws ServiceException {
        requireAdmin("eliminar venta");
        try {
            boolean deleted = saleDao.delete(id);
            if (!deleted) throw new ServiceException("Venta " + id + " no encontrada.");
        } catch (SQLException e) {
            throw new ServiceException("Error al eliminar la venta " + id + ": " + e.getMessage(), e);
        }
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private void requireAdmin(String action) throws ServiceException {
        if (!SessionManager.isAdmin()) {
            throw new ServiceException("Solo el administrador puede: " + action + ".");
        }
    }


    private void validateSale(Sale sale) {
        if (sale.getDetails() == null || sale.getDetails().isEmpty()) {
            throw new BusinessException("La venta debe tener al menos un artículo.");
        }
        for (SalesDetail detail : sale.getDetails()) {
            if (detail.getArticleId() <= 0) {
                throw new BusinessException("Cada detalle debe referenciar un artículo válido.");
            }
            if (detail.getAmount() <= 0) {
                throw new BusinessException("La cantidad de cada artículo debe ser mayor a 0.");
            }
            if (detail.getUnitPrice() == null || detail.getUnitPrice().signum() <= 0) {
                throw new BusinessException("El precio de cada artículo debe ser mayor a $0.");
            }
        }
    }
}