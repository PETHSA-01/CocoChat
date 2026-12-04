-- CocoChat - Datos de prueba (opcional). Correr DESPUES de bd/cocochat.sql
-- Usuarios: ana, beto, carla, dani  (contrasena 1234, respuesta "rosa")
-- Se puede correr varias veces: INSERT IGNORE no duplica usuarios.
USE cocochat;

INSERT IGNORE INTO usuarios (usuario, contrasena, correo, pregunta, respuesta) VALUES
    ('ana',   '1234', 'ana@mail.com',   'Mi color favorito', 'rosa'),
    ('beto',  '1234', 'beto@mail.com',  'Mi color favorito', 'rosa'),
    ('carla', '1234', 'carla@mail.com', 'Mi color favorito', 'rosa'),
    ('dani',  '1234', 'dani@mail.com',  'Mi color favorito', 'rosa');

-- Equipo 2: ana y beto ya son amigos, con un mensaje
INSERT IGNORE INTO amistades (usuario1, usuario2, estado) VALUES ('ana', 'beto', 'ACEPTADA');

-- Equipo 3: un grupo "Equipo 3" de ana (admin) con beto; carla invitada sin responder
INSERT INTO grupos (nombre, creador)
SELECT 'Equipo 3', 'ana' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM grupos WHERE nombre = 'Equipo 3' AND creador = 'ana');

SET @g := (SELECT MIN(id) FROM grupos WHERE nombre = 'Equipo 3' AND creador = 'ana');

INSERT IGNORE INTO grupo_miembros (grupo_id, usuario, rol, estado, invitado_por) VALUES
    (@g, 'ana',   'ADMIN',   'ACEPTADA',  NULL),
    (@g, 'beto',  'MIEMBRO', 'ACEPTADA',  'ana'),
    (@g, 'carla', 'MIEMBRO', 'PENDIENTE', 'ana');

-- Mensajes solo la primera vez (si el grupo aun no tiene)
INSERT INTO mensajes_amigos (emisor, receptor, contenido, entregado)
SELECT 'beto', 'ana', 'Hola ana', 1 FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM mensajes_amigos WHERE emisor = 'beto' AND receptor = 'ana');

INSERT INTO mensajes_grupo (grupo_id, emisor, contenido)
SELECT @g, 'ana', 'Bienvenidos al grupo' FROM DUAL
WHERE NOT EXISTS (SELECT 1 FROM mensajes_grupo WHERE grupo_id = @g);
