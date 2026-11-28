-- CocoChat - Base de datos del servidor (equipo 1: usuarios)
-- No es obligatorio correrlo: el servidor crea todo solo al arrancar
-- (ConexionBD.inicializar). Sirve para crearla a mano desde phpMyAdmin
-- y como referencia para el diagrama de la documentacion.

CREATE DATABASE IF NOT EXISTS cocochat CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci;
USE cocochat;

CREATE TABLE IF NOT EXISTS usuarios (
    id             INT AUTO_INCREMENT PRIMARY KEY,
    usuario        VARCHAR(20)  NOT NULL UNIQUE,   -- 3 a 20: letras, numeros, . y _
    contrasena     VARCHAR(100) NOT NULL,          -- texto visible (requisito de la practica)
    correo         VARCHAR(100) NOT NULL,
    pregunta       VARCHAR(200) NOT NULL,          -- pregunta de seguridad
    respuesta      VARCHAR(200) NOT NULL,          -- respuesta para recuperar credenciales
    fecha_registro TIMESTAMP DEFAULT CURRENT_TIMESTAMP
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Equipos 2 y 3: sus tablas (mensajes, amistades, grupos...) pueden hacer
-- referencia a usuarios(usuario) o usuarios(id) con FOREIGN KEY.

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
