-- Create the dedicated database for Auth & User Service
CREATE DATABASE IF NOT EXISTS queueless_auth_db
  CHARACTER SET utf8mb4
  COLLATE utf8mb4_unicode_ci;

-- Recommended: create a dedicated local development user with least privileges
-- Replace 'your_strong_local_password' with a real password before running.
CREATE USER IF NOT EXISTS 'queueless_auth_user'@'localhost'
  IDENTIFIED BY 'your_strong_local_password';

GRANT ALL PRIVILEGES ON queueless_auth_db.* TO 'queueless_auth_user'@'localhost';
FLUSH PRIVILEGES;
