package com.app.Infrastructure.DataBase;

import com.app.Infrastructure.logging.LoggerFactory;
import org.mindrot.jbcrypt.BCrypt;
import org.slf4j.Logger;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

/**
 * Ejecutor de migraciones versionadas e idempotentes sobre PostgreSQL local.
 * Registra cada migración aplicada en {@code public.schema_migrations} para
 * garantizar que no se sobrescriban datos existentes en reinicios posteriores.
 */
public class DatabaseMigrator {

    private static final Logger log = LoggerFactory.getLogger(DatabaseMigrator.class);

    private DatabaseMigrator() {
    }

    public static void verifyAndMigrate(Connection con) throws SQLException {
        log.info("Verificando migraciones de esquema en PostgreSQL local...");
        boolean prevAutoCommit = con.getAutoCommit();
        try {
            con.setAutoCommit(false);

            ensureMigrationTable(con);

            applyIfPending(con, "002_legacy_profile_to_employee_id",
                    "Normaliza columnas profile_id a employee_id y actualiza register_sale",
                    DatabaseMigrator::migrateLegacyColumnsAndSaleSp);

            applyIfPending(con, "003_local_auth_and_system_admin",
                    "Agrega soporte de autenticación BCrypt local y protección de admin demo",
                    DatabaseMigrator::migrateLocalAuthAndDemoAdmin);

            con.commit();
            log.info("Verificación y migración de esquema completada.");
        } catch (SQLException e) {
            try {
                con.rollback();
            } catch (SQLException rb) {
                log.error("Error al revertir transacción de migración", rb);
            }
            log.error("Error crítico durante la migración de base de datos", e);
            throw e;
        } finally {
            try {
                con.setAutoCommit(prevAutoCommit);
            } catch (SQLException ignored) {
            }
        }
    }

    private static void ensureMigrationTable(Connection con) throws SQLException {
        String sql = """
                CREATE TABLE IF NOT EXISTS public.schema_migrations (
                    version     VARCHAR(100) PRIMARY KEY,
                    description VARCHAR(255) NOT NULL,
                    applied_at  TIMESTAMPTZ  NOT NULL DEFAULT NOW()
                )
                """;
        try (Statement st = con.createStatement()) {
            st.execute(sql);
        }
    }

    @FunctionalInterface
    private interface MigrationStep {
        void apply(Connection con) throws SQLException;
    }

    private static void applyIfPending(Connection con, String version, String description, MigrationStep step)
            throws SQLException {
        if (isApplied(con, version)) {
            return;
        }
        log.info("Aplicando migración {}: {}", version, description);
        step.apply(con);
        recordMigration(con, version, description);
    }

    private static boolean isApplied(Connection con, String version) throws SQLException {
        String sql = "SELECT 1 FROM public.schema_migrations WHERE version = ?";
        try (PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, version);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    private static void recordMigration(Connection con, String version, String description) throws SQLException {
        String sql = "INSERT INTO public.schema_migrations (version, description) VALUES (?, ?) ON CONFLICT (version) DO NOTHING";
        try (PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, version);
            ps.setString(2, description);
            ps.executeUpdate();
        }
    }

    private static void migrateLegacyColumnsAndSaleSp(Connection con) throws SQLException {
        try (Statement st = con.createStatement()) {
            if (hasColumn(con, "purchases", "profile_id")) {
                st.executeUpdate("ALTER TABLE public.purchases RENAME COLUMN profile_id TO employee_id");
            }
            if (hasColumn(con, "sales", "profile_id")) {
                st.executeUpdate("ALTER TABLE public.sales RENAME COLUMN profile_id TO employee_id");
            }
            if (hasColumn(con, "pawns", "profile_id")) {
                st.executeUpdate("ALTER TABLE public.pawns RENAME COLUMN profile_id TO employee_id");
            }
            if (hasColumn(con, "pawn_payments", "created_by_profile_id")) {
                st.executeUpdate("ALTER TABLE public.pawn_payments RENAME COLUMN created_by_profile_id TO created_by_employee_id");
            }
            if (hasColumn(con, "audit_log", "profile_id")) {
                st.executeUpdate("ALTER TABLE public.audit_log RENAME COLUMN profile_id TO employee_id");
            }

            st.execute("""
                    CREATE OR REPLACE FUNCTION public.register_sale(
                        p_employee_id UUID,
                        p_cliente_id  INTEGER,
                        p_items       JSONB,
                        p_nombre_anon TEXT DEFAULT NULL
                    )
                    RETURNS INTEGER
                    LANGUAGE plpgsql AS $$
                    DECLARE
                        v_sale_id INTEGER;
                        v_item    JSONB;
                        v_stock   INTEGER;
                    BEGIN
                        IF p_items IS NULL OR jsonb_array_length(p_items) = 0 THEN
                            RAISE EXCEPTION 'No se puede registrar una venta vacía'
                                USING ERRCODE = 'CV003';
                        END IF;

                        INSERT INTO public.sales (employee_id, cliente_id, cliente_nombre_anon)
                        VALUES (p_employee_id, p_cliente_id, p_nombre_anon)
                        RETURNING id INTO v_sale_id;

                        FOR v_item IN SELECT * FROM jsonb_array_elements(p_items) LOOP
                            SELECT amount INTO v_stock
                            FROM public.articles
                            WHERE id = (v_item->>'article_id')::INTEGER
                            FOR UPDATE;

                            IF v_stock IS NULL THEN
                                RAISE EXCEPTION 'Artículo ID % no existe', (v_item->>'article_id')
                                    USING ERRCODE = 'CV002';
                            END IF;

                            IF v_stock < (v_item->>'amount')::INTEGER THEN
                                RAISE EXCEPTION 'Stock insuficiente para artículo ID %. Disponible: %, Solicitado: %',
                                    (v_item->>'article_id'), v_stock, (v_item->>'amount')::INTEGER
                                    USING ERRCODE = 'CV001';
                            END IF;

                            INSERT INTO public.sales_details (sale_id, article_id, amount, unit_price)
                            VALUES (
                                v_sale_id,
                                (v_item->>'article_id')::INTEGER,
                                (v_item->>'amount')::INTEGER,
                                (v_item->>'unit_price')::NUMERIC
                            );

                            UPDATE public.articles
                            SET amount = amount - (v_item->>'amount')::INTEGER
                            WHERE id = (v_item->>'article_id')::INTEGER;
                        END LOOP;

                        RETURN v_sale_id;
                    END;
                    $$;
                    """);
        }
    }

    private static void migrateLocalAuthAndDemoAdmin(Connection con) throws SQLException {
        try (Statement st = con.createStatement()) {
            st.execute("ALTER TABLE public.employees ADD COLUMN IF NOT EXISTS first_name VARCHAR(120)");
            st.execute("ALTER TABLE public.employees ADD COLUMN IF NOT EXISTS last_name VARCHAR(120)");
            st.execute("ALTER TABLE public.employees ADD COLUMN IF NOT EXISTS password_hash VARCHAR(100)");
            st.execute("ALTER TABLE public.employees ADD COLUMN IF NOT EXISTS is_system_admin BOOLEAN NOT NULL DEFAULT FALSE");
            st.execute("ALTER TABLE public.employees ALTER COLUMN id SET DEFAULT gen_random_uuid()");

            st.execute("CREATE UNIQUE INDEX IF NOT EXISTS ux_employees_email_lower ON public.employees (LOWER(email))");

            st.execute("""
                    CREATE OR REPLACE FUNCTION public.fn_protect_system_admin()
                    RETURNS TRIGGER
                    LANGUAGE plpgsql AS $$
                    BEGIN
                        IF TG_OP = 'DELETE' THEN
                            IF OLD.is_system_admin THEN
                                RAISE EXCEPTION 'La cuenta administradora predeterminada del sistema no puede eliminarse.'
                                    USING ERRCODE = 'CV403';
                            END IF;
                            RETURN OLD;
                        END IF;

                        IF TG_OP = 'UPDATE' AND OLD.is_system_admin THEN
                            IF NEW.rol IS DISTINCT FROM 'Admin'::public.role_user THEN
                                RAISE EXCEPTION 'No se puede degradar el rol de la cuenta administradora del sistema.'
                                    USING ERRCODE = 'CV403';
                            END IF;
                            IF NEW.active IS DISTINCT FROM TRUE THEN
                                RAISE EXCEPTION 'No se puede desactivar la cuenta administradora del sistema.'
                                    USING ERRCODE = 'CV403';
                            END IF;
                            IF NEW.is_system_admin IS DISTINCT FROM TRUE THEN
                                RAISE EXCEPTION 'No se puede revocar la protección de la cuenta administradora del sistema.'
                                    USING ERRCODE = 'CV403';
                            END IF;
                        END IF;

                        RETURN NEW;
                    END;
                    $$;
                    """);

            st.execute("DROP TRIGGER IF EXISTS trg_protect_system_admin ON public.employees");
            st.execute("""
                    CREATE TRIGGER trg_protect_system_admin
                        BEFORE UPDATE OR DELETE ON public.employees
                        FOR EACH ROW EXECUTE FUNCTION public.fn_protect_system_admin()
                    """);
        }

        // Inserción idempotente del administrador de demostración si no existe ninguno
        String demoHash = BCrypt.hashpw("AdminDemo2026!", BCrypt.gensalt(12));
        String insertDemoSql = """
                INSERT INTO public.employees (
                    id, email, first_name, last_name, full_name, password_hash, rol, active, is_system_admin
                )
                SELECT
                    '00000000-0000-0000-0000-000000000001'::uuid,
                    'admin@compraventa.com',
                    'Administrador',
                    'Demo',
                    'Administrador Demo',
                    ?,
                    'Admin'::public.role_user,
                    TRUE,
                    TRUE
                WHERE NOT EXISTS (
                    SELECT 1 FROM public.employees
                    WHERE LOWER(email) = LOWER('admin@compraventa.com')
                       OR is_system_admin = TRUE
                )
                """;
        try (PreparedStatement ps = con.prepareStatement(insertDemoSql)) {
            ps.setString(1, demoHash);
            ps.executeUpdate();
        }
    }

    private static boolean hasColumn(Connection con, String tableName, String columnName) throws SQLException {
        String sql = "SELECT 1 FROM information_schema.columns WHERE table_schema = 'public' AND table_name = ? AND column_name = ?";
        try (PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, tableName);
            ps.setString(2, columnName);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }
}
