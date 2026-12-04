-- =====================================================================
-- CocoChat - Base de datos completa (equipos 1, 2 y 3)
-- =====================================================================
-- No es obligatorio correrlo: el servidor crea todo solo al arrancar
-- (ConexionBD.inicializar). Sirve para crearla a mano desde phpMyAdmin o
-- MySQL Workbench y como referencia para el diagrama de la documentacion.
--
-- Funciona igual en MySQL 8 (Workbench) y en MariaDB (XAMPP).
-- Las tablas NO llevan COLLATE a proposito: MySQL 8 usa utf8mb4_0900_ai_ci
-- y MariaDB no la conoce. Asi cada servidor usa la suya y las FOREIGN KEY
-- hacia usuarios(usuario) siempre coinciden.
--
-- IMPORTANTE: no compartan entre ustedes un "Data Export" de Workbench
-- (MySQL 8): trae utf8mb4_0900_ai_ci y en XAMPP falla con
-- "Unknown collation". Compartan este script.
--
-- Este script NO borra nada: si las tablas ya existen las deja como estan.
-- Para empezar desde cero, antes corran:  DROP DATABASE IF EXISTS cocochat;
-- Datos de prueba (ana, beto, carla...): bd/datos-prueba.sql
-- =====================================================================

CREATE DATABASE IF NOT EXISTS cocochat CHARACTER SET utf8mb4;
USE cocochat;

-- ===================== EQUIPO 1: usuarios =====================

CREATE TABLE IF NOT EXISTS usuarios (
    id             INT AUTO_INCREMENT PRIMARY KEY,
    usuario        VARCHAR(20)  NOT NULL UNIQUE,   -- 3 a 20: letras, numeros, . y _
    contrasena     VARCHAR(100) NOT NULL,          -- texto visible (requisito de la practica)
    correo         VARCHAR(100) NOT NULL,
    pregunta       VARCHAR(200) NOT NULL,          -- pregunta de seguridad
    respuesta      VARCHAR(200) NOT NULL,          -- respuesta para recuperar credenciales
    fecha_registro TIMESTAMP DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- ===================== EQUIPO 2: amistades y chat de amigos =====================
-- Los chats TEMPORALES no se guardan: viven en memoria y se borran al salir.

-- usuario1 = quien envio la solicitud, usuario2 = quien la recibio.
-- estado: 'PENDIENTE' (esperando respuesta) o 'ACEPTADA' (ya son amigos).
-- Rechazar, cancelar o eliminar la amistad BORRA la fila (se puede volver a invitar).
CREATE TABLE IF NOT EXISTS amistades (
    id             INT AUTO_INCREMENT PRIMARY KEY,
    usuario1       VARCHAR(20) NOT NULL,
    usuario2       VARCHAR(20) NOT NULL,
    estado         VARCHAR(20) NOT NULL DEFAULT 'PENDIENTE',
    fecha          TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    UNIQUE KEY uk_par (usuario1, usuario2),
    FOREIGN KEY (usuario1) REFERENCES usuarios(usuario) ON DELETE CASCADE,
    FOREIGN KEY (usuario2) REFERENCES usuarios(usuario) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Solo mensajes del chat de AMIGOS. Al eliminar la amistad se borran todos.
-- entregado: 0 = pendiente (el receptor aun no abre el chat), 1 = ya lo vio.
CREATE TABLE IF NOT EXISTS mensajes_amigos (
    id             INT AUTO_INCREMENT PRIMARY KEY,
    emisor         VARCHAR(20) NOT NULL,
    receptor       VARCHAR(20) NOT NULL,
    contenido      TEXT NOT NULL,
    entregado      TINYINT(1) NOT NULL DEFAULT 0,
    fecha          TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (emisor) REFERENCES usuarios(usuario) ON DELETE CASCADE,
    FOREIGN KEY (receptor) REFERENCES usuarios(usuario) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- ===================== EQUIPO 3: grupos =====================
-- Codigo Java: src/com/chat/servidor/bd/GrupoDAO.java
-- Explicacion completa: bd/LEEME-GRUPOS.txt

-- Un renglon por grupo. Quien administra lo dice el rol en grupo_miembros.
CREATE TABLE IF NOT EXISTS grupos (
    id             INT AUTO_INCREMENT PRIMARY KEY,
    nombre         VARCHAR(50) NOT NULL,
    creador        VARCHAR(20) NOT NULL,
    fecha          TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (creador) REFERENCES usuarios(usuario) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Integrantes E invitaciones en la misma tabla.
-- estado: 'PENDIENTE' = invitado sin responder, 'ACEPTADA' = integrante.
-- rol:    'ADMIN' o 'MIEMBRO'.
-- Rechazar, salir o ser expulsado BORRA la fila.
-- ultimo_leido: id del ultimo mensaje del grupo que ese integrante ya vio.
CREATE TABLE IF NOT EXISTS grupo_miembros (
    grupo_id       INT NOT NULL,
    usuario        VARCHAR(20) NOT NULL,
    rol            VARCHAR(20) NOT NULL DEFAULT 'MIEMBRO',
    estado         VARCHAR(20) NOT NULL DEFAULT 'PENDIENTE',
    invitado_por   VARCHAR(20) NULL,
    ultimo_leido   INT NOT NULL DEFAULT 0,
    fecha          TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (grupo_id, usuario),
    KEY idx_miembro_usuario (usuario),
    FOREIGN KEY (grupo_id) REFERENCES grupos(id) ON DELETE CASCADE,
    FOREIGN KEY (usuario) REFERENCES usuarios(usuario) ON DELETE CASCADE,
    FOREIGN KEY (invitado_por) REFERENCES usuarios(usuario) ON DELETE SET NULL
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Historial de cada grupo. Al borrar el grupo se borran solos sus mensajes.
CREATE TABLE IF NOT EXISTS mensajes_grupo (
    id             INT AUTO_INCREMENT PRIMARY KEY,
    grupo_id       INT NOT NULL,
    emisor         VARCHAR(20) NOT NULL,
    contenido      TEXT NOT NULL,
    fecha          TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    KEY idx_mensaje_grupo (grupo_id, id),
    FOREIGN KEY (grupo_id) REFERENCES grupos(id) ON DELETE CASCADE,
    FOREIGN KEY (emisor) REFERENCES usuarios(usuario) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
