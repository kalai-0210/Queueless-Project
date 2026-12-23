CREATE DATABASE IF NOT EXISTS queueless_appointment_db
CHARACTER SET utf8mb4
COLLATE utf8mb4_unicode_ci;

GRANT ALL PRIVILEGES ON queueless_appointment_db.* 
TO 'queueless_app'@'%';

FLUSH PRIVILEGES;
