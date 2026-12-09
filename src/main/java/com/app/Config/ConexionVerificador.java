package com.app.Config;

import com.app.Infrastructure.DataBase.ConnectionPool;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;

/**
 * Utilidad de diagnóstico para verificar la conectividad local con PostgreSQL,
 * el esquema de tablas y la disponibilidad del sistema de autenticación local.
 */
public class ConexionVerificador {

    private static final String VERDE    = "\u001B[32m";
    private static final String ROJO     = "\u001B[31m";
    private static final String AZUL     = "\u001B[34m";
    private static final String BOLD     = "\u001B[1m";
    private static final String RESET    = "\u001B[0m";

    public static void main(String[] args) {
        boolean ok = verificarTodo();
        ConnectionPool.close();
        if (!ok) {
            System.exit(1);
        }
    }

    public static boolean verificarTodo() {
        print("");
        print(BOLD + "══════════════════════════════════════════════" + RESET);
        print(BOLD + "  VERIFICACIÓN LOCAL — CompraVenta (Docker)   " + RESET);
        print(BOLD + "══════════════════════════════════════════════" + RESET);
        print("");

        boolean jdbcOk = verificarJDBC();
        boolean tablesOk = jdbcOk && verificarTablas();
        boolean authOk = jdbcOk && verificarAuthLocal();

        print("");
        print(BOLD + "══════════════════════════════════════════════" + RESET);
        print(BOLD + "  RESUMEN" + RESET);
        print(BOLD + "══════════════════════════════════════════════" + RESET);
        estado("Conexión PostgreSQL (JDBC)", jdbcOk);
        estado("Tablas en PostgreSQL", tablesOk);
        estado("Autenticación local y usuario demo", authOk);
        print("");

        boolean allOk = jdbcOk && tablesOk && authOk;
        if (allOk) {
            print(VERDE + BOLD + "  ✔ Todo listo — entorno operativo." + RESET);
        } else {
            print(ROJO + BOLD + "  ✘ Hay problemas. Revisa los detalles arriba." + RESET);
        }
        print("");
        return allOk;
    }

    private static boolean verificarJDBC() {
        print(AZUL + BOLD + "[ 1 ] Conexión JDBC → PostgreSQL local" + RESET);
        try (Connection con = ConnectionPool.getConnection()) {
            DatabaseMetaData meta = con.getMetaData();
            print("      " + VERDE + "✔ Conectado" + RESET);
            print("      Motor  : " + meta.getDatabaseProductName() + " " + meta.getDatabaseProductVersion());
            print("      Usuario: " + meta.getUserName());
            return true;
        } catch (Exception e) {
            print("      " + ROJO + "✘ Falló: " + e.getMessage() + RESET);
            print("      → Verifica que Docker esté activo (`docker compose up -d`) y revisa .env");
            return false;
        }
    }

    private static boolean verificarTablas() {
        print("");
        print(AZUL + BOLD + "[ 2 ] Tablas en el esquema public" + RESET);

        String[] requeridas = {
                "employees", "clientes", "articles", "purchases",
                "pawns", "pawn_payments", "sales", "sales_details",
                "audit_log", "invoice_sequence", "schema_migrations"
        };
        boolean todasOk = true;

        String existsSql = "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = 'public' AND table_name = ?";
        try (Connection con = ConnectionPool.getConnection();
             PreparedStatement psExists = con.prepareStatement(existsSql);
             Statement st = con.createStatement()) {

            for (String tabla : requeridas) {
                psExists.setString(1, tabla);
                try (ResultSet rs = psExists.executeQuery()) {
                    rs.next();
                    boolean existe = rs.getInt(1) > 0;
                    if (existe) {
                        try (ResultSet rc = st.executeQuery("SELECT COUNT(*) FROM public." + tabla)) {
                            rc.next();
                            int filas = rc.getInt(1);
                            print(String.format("      " + VERDE + "✔ %-20s" + RESET + "(%d filas)", tabla, filas));
                        }
                    } else {
                        print(String.format("      " + ROJO + "✘ %-20s NO EXISTE" + RESET, tabla));
                        todasOk = false;
                    }
                }
            }
            return todasOk;
        } catch (Exception e) {
            print("      " + ROJO + "✘ Error: " + e.getMessage() + RESET);
            return false;
        }
    }

    private static boolean verificarAuthLocal() {
        print("");
        print(AZUL + BOLD + "[ 3 ] Autenticación local y usuario demo" + RESET);
        try (Connection con = ConnectionPool.getConnection();
             PreparedStatement ps = con.prepareStatement(
                     "SELECT email, rol, active, is_system_admin FROM public.employees " +
                             "WHERE is_system_admin = TRUE AND active = TRUE LIMIT 1");
             ResultSet rs = ps.executeQuery()) {
            if (rs.next()) {
                print("      " + VERDE + "✔ Administrador del sistema activo: " + rs.getString("email") + RESET);
                return true;
            }
            print("      " + ROJO + "✘ No se encontró un administrador predeterminado activo." + RESET);
            return false;
        } catch (Exception e) {
            print("      " + ROJO + "✘ Error verificando autenticación local: " + e.getMessage() + RESET);
            return false;
        }
    }

    private static void estado(String nombre, boolean ok) {
        System.out.printf("  %s%-42s%s %s%n",
                ok ? VERDE : ROJO,
                (ok ? "✔ " : "✘ ") + nombre,
                RESET,
                ok ? VERDE + "OK" + RESET : ROJO + "FALLO" + RESET);
    }

    private static void print(String s) {
        System.out.println(s);
    }
}
