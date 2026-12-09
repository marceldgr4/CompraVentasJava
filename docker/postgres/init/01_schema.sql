-- ============================================================
-- DDL COMPRAVENTA — PostgreSQL 16 Local (Sin dependencias Supabase)
-- Inicialización idempotente y segura para Docker / local
-- ============================================================

-- 1. Extensiones requeridas
CREATE EXTENSION IF NOT EXISTS pg_trgm;
CREATE EXTENSION IF NOT EXISTS pgcrypto;

-- 2. Tipos enumerados (creación idempotente)
DO $$ BEGIN
    CREATE TYPE public.role_user AS ENUM ('Admin', 'Empleado');
EXCEPTION WHEN duplicate_object THEN NULL;
END $$;

DO $$ BEGIN
    CREATE TYPE public.article_category AS ENUM (
        'Electrodomesticos', 'Joyeria', 'Herramientas', 'Tecnologia', 'Otro'
    );
EXCEPTION WHEN duplicate_object THEN NULL;
END $$;

DO $$ BEGIN
    CREATE TYPE public.cliente_status AS ENUM ('Activo', 'Eliminado');
EXCEPTION WHEN duplicate_object THEN NULL;
END $$;

DO $$ BEGIN
    CREATE TYPE public.pawn_status AS ENUM (
        'Activo', 'Vencido', 'Finalizado', 'Perdido', 'Retirado', 'Vendido'
    );
EXCEPTION WHEN duplicate_object THEN NULL;
END $$;

DO $$ BEGIN
    CREATE TYPE public.registration_type AS ENUM ('RAPIDO', 'COMPLETO');
EXCEPTION WHEN duplicate_object THEN NULL;
END $$;

DO $$ BEGIN
    CREATE TYPE public.source_type AS ENUM ('EMPENO', 'COMPRA', 'AJUSTE', 'OTRO');
EXCEPTION WHEN duplicate_object THEN NULL;
END $$;

DO $$ BEGIN
    CREATE TYPE public.item_state AS ENUM ('Nuevo', 'Bueno', 'Regular', 'Dañado');
EXCEPTION WHEN duplicate_object THEN NULL;
END $$;

-- 3. Control de versiones de migraciones
CREATE TABLE IF NOT EXISTS public.schema_migrations (
    version     VARCHAR(100) PRIMARY KEY,
    description VARCHAR(255) NOT NULL,
    applied_at  TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);

-- 4. Tablas maestras
CREATE TABLE IF NOT EXISTS public.employees (
    id              UUID             PRIMARY KEY DEFAULT gen_random_uuid(),
    email           VARCHAR(255)     NOT NULL UNIQUE,
    first_name      VARCHAR(120),
    last_name       VARCHAR(120),
    full_name       VARCHAR(255)     NOT NULL,
    password_hash   VARCHAR(100)     NOT NULL,
    rol             public.role_user NOT NULL DEFAULT 'Empleado',
    active          BOOLEAN          NOT NULL DEFAULT TRUE,
    is_system_admin BOOLEAN          NOT NULL DEFAULT FALSE,
    created_at      TIMESTAMPTZ      NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMPTZ      NOT NULL DEFAULT NOW()
);

CREATE UNIQUE INDEX IF NOT EXISTS ux_employees_email_lower
    ON public.employees (LOWER(email));

CREATE TABLE IF NOT EXISTS public.clientes (
    id                SERIAL                   PRIMARY KEY,
    first_name        VARCHAR(255)             NOT NULL,
    last_name         VARCHAR(255),
    cedula            VARCHAR(50)              UNIQUE
                      CONSTRAINT chk_cedula_numeric CHECK (cedula ~ '^[0-9]+$'),
    email             VARCHAR(255)             UNIQUE,
    phone             VARCHAR(50)
                      CONSTRAINT chk_phone_format CHECK (phone ~ '^[+]?[0-9]{7,15}$'),
    address           TEXT,
    city              VARCHAR(100),
    registration_type public.registration_type NOT NULL DEFAULT 'COMPLETO',
    status            public.cliente_status    NOT NULL DEFAULT 'Activo',
    created_at        TIMESTAMPTZ              NOT NULL DEFAULT NOW(),
    updated_at        TIMESTAMPTZ              NOT NULL DEFAULT NOW()
);

-- 5. Inventario
CREATE TABLE IF NOT EXISTS public.articles (
    id             SERIAL                  PRIMARY KEY,
    cliente_id     INTEGER                 REFERENCES public.clientes(id) ON DELETE SET NULL,
    name_article   VARCHAR(255)            NOT NULL,
    description    TEXT,
    category       public.article_category NOT NULL DEFAULT 'Otro',
    source_type    public.source_type      NOT NULL DEFAULT 'OTRO',
    item_state     public.item_state       NOT NULL DEFAULT 'Bueno',
    amount         INTEGER                 NOT NULL DEFAULT 0 CHECK (amount >= 0),
    price          NUMERIC(12,2)           NOT NULL CHECK (price >= 0),
    purchase_price NUMERIC(12,2)           CHECK (purchase_price >= 0),
    created_at     TIMESTAMPTZ             NOT NULL DEFAULT NOW(),
    updated_at     TIMESTAMPTZ             NOT NULL DEFAULT NOW()
);

-- 6. Compras a clientes
CREATE TABLE IF NOT EXISTS public.purchases (
    id             SERIAL        PRIMARY KEY,
    employee_id    UUID          NOT NULL REFERENCES public.employees(id),
    cliente_id     INTEGER       NOT NULL REFERENCES public.clientes(id),
    article_id     INTEGER       NOT NULL REFERENCES public.articles(id),
    purchase_price NUMERIC(12,2) NOT NULL CHECK (purchase_price > 0),
    purchase_date  TIMESTAMPTZ   NOT NULL DEFAULT NOW(),
    notes          TEXT
);

-- 7. Empeños y pagos
CREATE TABLE IF NOT EXISTS public.pawns (
    id                  SERIAL             PRIMARY KEY,
    employee_id         UUID               NOT NULL REFERENCES public.employees(id),
    article_id          INTEGER            NOT NULL REFERENCES public.articles(id),
    cliente_id          INTEGER            NOT NULL REFERENCES public.clientes(id),
    amount              INTEGER            NOT NULL CHECK (amount > 0),
    price               NUMERIC(12,2)      NOT NULL CHECK (price > 0),
    weight_grams        NUMERIC(8,2),
    installment_count   INTEGER            NOT NULL DEFAULT 1 CHECK (installment_count >= 1),
    installments_paid   INTEGER            NOT NULL DEFAULT 0 CHECK (installments_paid >= 0),
    installments_missed INTEGER            NOT NULL DEFAULT 0 CHECK (installments_missed >= 0),
    pawn_date           DATE               NOT NULL DEFAULT CURRENT_DATE,
    return_date         DATE               NOT NULL,
    status              public.pawn_status NOT NULL DEFAULT 'Activo',
    notes               TEXT,
    updated_at          TIMESTAMPTZ        NOT NULL DEFAULT NOW(),

    CONSTRAINT chk_return_after_pawn CHECK (return_date > pawn_date),
    CONSTRAINT chk_paid_lte_total    CHECK (installments_paid <= installment_count)
);

CREATE TABLE IF NOT EXISTS public.pawn_payments (
    id                     SERIAL        PRIMARY KEY,
    pawn_id                INTEGER       NOT NULL REFERENCES public.pawns(id) ON DELETE CASCADE,
    amount                 NUMERIC(12,2) NOT NULL CHECK (amount >= 0),
    payment_date           DATE          NOT NULL DEFAULT CURRENT_DATE,
    notes                  VARCHAR(500),
    created_by_employee_id UUID          NOT NULL REFERENCES public.employees(id),
    is_missed              BOOLEAN       NOT NULL DEFAULT FALSE,
    created_at             TIMESTAMPTZ   NOT NULL DEFAULT NOW()
);

-- 8. Ventas
CREATE TABLE IF NOT EXISTS public.sales (
    id                  SERIAL      PRIMARY KEY,
    employee_id         UUID        NOT NULL REFERENCES public.employees(id),
    cliente_id          INTEGER     REFERENCES public.clientes(id),
    cliente_nombre_anon VARCHAR(255),
    sale_date           TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    notes               TEXT
);

CREATE TABLE IF NOT EXISTS public.sales_details (
    id         SERIAL        PRIMARY KEY,
    sale_id    INTEGER       NOT NULL REFERENCES public.sales(id) ON DELETE CASCADE,
    article_id INTEGER       NOT NULL REFERENCES public.articles(id),
    amount     INTEGER       NOT NULL CHECK (amount > 0),
    unit_price NUMERIC(12,2) NOT NULL CHECK (unit_price > 0),

    CONSTRAINT uq_sale_article UNIQUE (sale_id, article_id)
);

-- 9. Auditoría y secuencias
CREATE TABLE IF NOT EXISTS public.audit_log (
    id          BIGSERIAL   PRIMARY KEY,
    table_name  VARCHAR(50) NOT NULL,
    operation   VARCHAR(10) NOT NULL,
    record_id   INTEGER,
    employee_id UUID,
    old_data    JSONB,
    new_data    JSONB,
    changed_at  TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS public.invoice_sequence (
    seq_date    DATE    PRIMARY KEY,
    last_number INTEGER NOT NULL DEFAULT 0
);

-- 10. Funciones y triggers
CREATE OR REPLACE FUNCTION public.set_updated_at()
RETURNS TRIGGER
LANGUAGE plpgsql AS $$
BEGIN
    NEW.updated_at := NOW();
    RETURN NEW;
END;
$$;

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

CREATE OR REPLACE FUNCTION public.fn_audit_trigger()
RETURNS TRIGGER
LANGUAGE plpgsql
SET search_path = public AS $$
DECLARE
    v_emp_txt TEXT;
    v_emp_id  UUID := NULL;
BEGIN
    v_emp_txt := NULLIF(current_setting('app.current_employee_id', true), '');
    IF v_emp_txt IS NOT NULL THEN
        BEGIN
            v_emp_id := v_emp_txt::UUID;
        EXCEPTION WHEN invalid_text_representation THEN
            v_emp_id := NULL;
        END;
    END IF;

    INSERT INTO public.audit_log (table_name, operation, record_id, employee_id, old_data, new_data)
    VALUES (
        TG_TABLE_NAME,
        TG_OP,
        CASE WHEN TG_OP = 'DELETE' THEN OLD.id ELSE NEW.id END,
        v_emp_id,
        CASE WHEN TG_OP IN ('UPDATE', 'DELETE') THEN to_jsonb(OLD) ELSE NULL END,
        CASE WHEN TG_OP IN ('INSERT', 'UPDATE') THEN to_jsonb(NEW) ELSE NULL END
    );
    RETURN NULL;
END;
$$;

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

CREATE OR REPLACE FUNCTION public.next_invoice_number()
RETURNS TEXT
LANGUAGE plpgsql AS $$
DECLARE
    v_today DATE    := CURRENT_DATE;
    v_num   INTEGER;
BEGIN
    INSERT INTO public.invoice_sequence (seq_date, last_number)
    VALUES (v_today, 1)
    ON CONFLICT (seq_date) DO UPDATE
        SET last_number = invoice_sequence.last_number + 1
    RETURNING last_number INTO v_num;

    RETURN 'FACT-' || TO_CHAR(v_today, 'YYYYMMDD') || '-' || LPAD(v_num::TEXT, 4, '0');
END;
$$;

CREATE OR REPLACE FUNCTION public.fn_expire_overdue_pawns()
RETURNS INTEGER
LANGUAGE plpgsql AS $$
DECLARE
    v_count INTEGER;
BEGIN
    UPDATE public.pawns
    SET status = 'Vencido'
    WHERE status = 'Activo'
      AND return_date < CURRENT_DATE;

    GET DIAGNOSTICS v_count = ROW_COUNT;
    RETURN v_count;
END;
$$;

CREATE OR REPLACE FUNCTION public.update_pawn_status_on_payment()
RETURNS TRIGGER
LANGUAGE plpgsql AS $$
BEGIN
    IF NEW.is_missed THEN
        UPDATE public.pawns
        SET installments_missed = installments_missed + 1
        WHERE id = NEW.pawn_id;
    ELSE
        UPDATE public.pawns
        SET installments_paid   = installments_paid + 1,
            installments_missed = 0
        WHERE id = NEW.pawn_id;
    END IF;

    UPDATE public.pawns
    SET status = 'Finalizado'
    WHERE id = NEW.pawn_id
      AND status = 'Activo'
      AND installments_paid >= installment_count;

    RETURN NEW;
END;
$$;

-- Triggers (creación idempotente)
DROP TRIGGER IF EXISTS trg_protect_system_admin ON public.employees;
CREATE TRIGGER trg_protect_system_admin
    BEFORE UPDATE OR DELETE ON public.employees
    FOR EACH ROW EXECUTE FUNCTION public.fn_protect_system_admin();

DROP TRIGGER IF EXISTS trg_employee_upd ON public.employees;
CREATE TRIGGER trg_employee_upd
    BEFORE UPDATE ON public.employees
    FOR EACH ROW EXECUTE FUNCTION public.set_updated_at();

DROP TRIGGER IF EXISTS trg_cliente_upd ON public.clientes;
CREATE TRIGGER trg_cliente_upd
    BEFORE UPDATE ON public.clientes
    FOR EACH ROW EXECUTE FUNCTION public.set_updated_at();

DROP TRIGGER IF EXISTS trg_article_upd ON public.articles;
CREATE TRIGGER trg_article_upd
    BEFORE UPDATE ON public.articles
    FOR EACH ROW EXECUTE FUNCTION public.set_updated_at();

DROP TRIGGER IF EXISTS trg_pawn_upd ON public.pawns;
CREATE TRIGGER trg_pawn_upd
    BEFORE UPDATE ON public.pawns
    FOR EACH ROW EXECUTE FUNCTION public.set_updated_at();

DROP TRIGGER IF EXISTS trg_audit_articles ON public.articles;
CREATE TRIGGER trg_audit_articles
    AFTER INSERT OR UPDATE OR DELETE ON public.articles
    FOR EACH ROW EXECUTE FUNCTION public.fn_audit_trigger();

DROP TRIGGER IF EXISTS trg_audit_pawns ON public.pawns;
CREATE TRIGGER trg_audit_pawns
    AFTER INSERT OR UPDATE OR DELETE ON public.pawns
    FOR EACH ROW EXECUTE FUNCTION public.fn_audit_trigger();

DROP TRIGGER IF EXISTS trg_audit_sales ON public.sales;
CREATE TRIGGER trg_audit_sales
    AFTER INSERT OR UPDATE OR DELETE ON public.sales
    FOR EACH ROW EXECUTE FUNCTION public.fn_audit_trigger();

DROP TRIGGER IF EXISTS trg_audit_purchases ON public.purchases;
CREATE TRIGGER trg_audit_purchases
    AFTER INSERT OR UPDATE OR DELETE ON public.purchases
    FOR EACH ROW EXECUTE FUNCTION public.fn_audit_trigger();

DROP TRIGGER IF EXISTS trg_pawn_payment_after ON public.pawn_payments;
CREATE TRIGGER trg_pawn_payment_after
    AFTER INSERT ON public.pawn_payments
    FOR EACH ROW EXECUTE FUNCTION public.update_pawn_status_on_payment();

-- 11. Índices
CREATE INDEX IF NOT EXISTS idx_art_name_trgm   ON public.articles USING GIN (name_article gin_trgm_ops);
CREATE INDEX IF NOT EXISTS idx_cli_fname_trgm  ON public.clientes USING GIN (first_name  gin_trgm_ops);
CREATE INDEX IF NOT EXISTS idx_cli_lname_trgm  ON public.clientes USING GIN (last_name   gin_trgm_ops);
CREATE INDEX IF NOT EXISTS idx_cli_phone_trgm  ON public.clientes USING GIN (phone       gin_trgm_ops);
CREATE INDEX IF NOT EXISTS idx_cli_cedula_trgm ON public.clientes USING GIN (cedula      gin_trgm_ops);

CREATE INDEX IF NOT EXISTS idx_pawns_status_date     ON public.pawns (status, return_date);
CREATE INDEX IF NOT EXISTS idx_pawns_cliente         ON public.pawns (cliente_id);
CREATE INDEX IF NOT EXISTS idx_pawns_article         ON public.pawns (article_id);
CREATE INDEX IF NOT EXISTS idx_pawns_employee        ON public.pawns (employee_id);

CREATE INDEX IF NOT EXISTS idx_sales_date            ON public.sales (sale_date DESC);
CREATE INDEX IF NOT EXISTS idx_sales_employee        ON public.sales (employee_id);
CREATE INDEX IF NOT EXISTS idx_sales_cliente         ON public.sales (cliente_id);

CREATE INDEX IF NOT EXISTS idx_sales_details_sale    ON public.sales_details (sale_id);
CREATE INDEX IF NOT EXISTS idx_sales_details_article ON public.sales_details (article_id);

CREATE INDEX IF NOT EXISTS idx_purchases_employee    ON public.purchases (employee_id);
CREATE INDEX IF NOT EXISTS idx_purchases_cliente     ON public.purchases (cliente_id);
CREATE INDEX IF NOT EXISTS idx_purchases_date        ON public.purchases (purchase_date DESC);

CREATE INDEX IF NOT EXISTS idx_pawn_payments_pawn    ON public.pawn_payments (pawn_id);
CREATE INDEX IF NOT EXISTS idx_pawn_payments_date    ON public.pawn_payments (payment_date DESC);

CREATE INDEX IF NOT EXISTS idx_articles_available    ON public.articles (id) WHERE amount > 0;
CREATE INDEX IF NOT EXISTS idx_articles_category     ON public.articles (category);
CREATE INDEX IF NOT EXISTS idx_pawns_active          ON public.pawns (id) WHERE status = 'Activo';
CREATE INDEX IF NOT EXISTS idx_pawns_overdue         ON public.pawns (id) WHERE status = 'Vencido';

CREATE INDEX IF NOT EXISTS idx_audit_changed_at      ON public.audit_log (changed_at DESC);
CREATE INDEX IF NOT EXISTS idx_audit_table_op        ON public.audit_log (table_name, operation);
CREATE INDEX IF NOT EXISTS idx_audit_employee        ON public.audit_log (employee_id) WHERE employee_id IS NOT NULL;

-- 12. Vista de Dashboard
CREATE OR REPLACE VIEW public.v_dashboard AS
SELECT
    (SELECT COUNT(*) FROM public.pawns WHERE status = 'Activo') AS active_pawns,
    (SELECT COUNT(*) FROM public.pawns WHERE status = 'Vencido') AS overdue_pawns,
    COALESCE((SELECT SUM(price * amount) FROM public.pawns WHERE status = 'Activo'), 0) AS total_active_pawn_value,
    (SELECT COUNT(*) FROM public.articles WHERE amount > 0) AS total_articles_stock,
    COALESCE((SELECT SUM(price * amount) FROM public.articles WHERE amount > 0), 0) AS total_inventory_value,
    (SELECT COUNT(*) FROM public.clientes WHERE status = 'Activo') AS total_clientes_activos,
    (SELECT COUNT(*) FROM public.clientes WHERE registration_type = 'RAPIDO' AND status = 'Activo') AS incomplete_clients,
    (SELECT COUNT(*) FROM public.purchases WHERE purchase_date::date = CURRENT_DATE) AS purchases_today,
    (SELECT COUNT(*) FROM public.sales WHERE sale_date::date = CURRENT_DATE) AS sales_today;

INSERT INTO public.schema_migrations (version, description)
VALUES ('001_initial_local_schema', 'Esquema base PostgreSQL 16 local sin Supabase')
ON CONFLICT (version) DO NOTHING;
