-- ============================================================
-- SEED IDEMPOTENTE — Usuario Administrador Predeterminado (Demo)
-- ============================================================
-- Credenciales de demostración local (NO usar en producción):
--   Correo    : admin@compraventa.com
--   Contraseña: AdminDemo2026!
--
-- Este script es idempotente: si el usuario ya existe (por ejemplo,
-- tras reiniciar Docker o si el usuario cambió su contraseña/nombre),
-- NO se sobrescribe ni se duplican registros.
-- ============================================================

INSERT INTO public.employees (
    id,
    email,
    first_name,
    last_name,
    full_name,
    password_hash,
    rol,
    active,
    is_system_admin
)
SELECT
    '00000000-0000-0000-0000-000000000001'::uuid,
    'admin@compraventa.com',
    'Administrador',
    'Demo',
    'Administrador Demo',
    crypt('AdminDemo2026!', gen_salt('bf', 12)),
    'Admin'::public.role_user,
    TRUE,
    TRUE
WHERE NOT EXISTS (
    SELECT 1
    FROM public.employees
    WHERE LOWER(email) = LOWER('admin@compraventa.com')
       OR is_system_admin = TRUE
);
