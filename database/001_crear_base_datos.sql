-- Crea la base de datos del ERP Escolar (idempotente).
-- Las tablas las crea Flyway al arrancar el backend (backend/src/main/resources/db/migration).
CREATE DATABASE IF NOT EXISTS premium_erp_colegio
  CHARACTER SET utf8mb4
  COLLATE utf8mb4_unicode_ci;
