# CocoChat

Chat cliente-servidor con Sockets, Swing y MySQL. Un solo proyecto NetBeans (Ant) para los 3 equipos.

## Requisitos
- JDK 24 o más nuevo (el proyecto compila con `javac.source=24`).
- MySQL 8 o MariaDB de XAMPP encendido en el puerto 3306.
- Los .jar de `lib/` ya vienen incluidos (FlatLaf y el driver JDBC).

## Primer arranque
1. Encender MySQL.
2. Si tu MySQL tiene contraseña, crea `conexion-local.properties` en la carpeta del proyecto (no se sube a GitHub):
   ```
   usuario=root
   contrasena=tuClave
   ```
3. Ejecutar `com.chat.servidor.ServidorSocket`. Crea la base `cocochat` y **todas** las tablas solo.
4. Opcional: correr `bd/datos-prueba.sql` para tener ana, beto, carla y dani (contraseña 1234).
5. Para ver las pantallas: clic derecho al proyecto → Set Configuration → "Servidor + Interfaces" → Run.

No compartan exportaciones de Workbench: traen `utf8mb4_0900_ai_ci` y en XAMPP fallan. Usen `bd/cocochat.sql`.

## Quién es dueño de qué (propuesta, ajústenla)
| Equipo | Servidor | BD | Cliente | Prueba | Guía |
|---|---|---|---|---|---|
| 1 Auth e infraestructura | `ManejadorAuth`, `ServidorSocket`, `ManejadorCliente`, `Despachador`, `ClientesConectados` | `UsuarioDAO`, `ConexionBD` | `Inicio`, `Registro`, `Recuperar`, `ConexionServidor` | `PruebaAuth`, `PruebaServidor` | `bd/LEEME-AUTH.txt` |
| 2 Chats y amistades | `ManejadorChats` | `ChatDAO` | `Amigos`, `Descubrir`, `VentanaChat`, `ControladorCliente` | `PruebaChats` | `bd/LEEME-CHATS.txt` |
| 3 Grupos | `ManejadorGrupos` | `GrupoDAO` | `Grupo`, `VentanaIntegrantes`, `VentanaChatGrupo` | `PruebaGrupos`, `PruebaGruposMensajes`, `PruebaGruposCrear`, `PruebaGruposBD` | `bd/LEEME-GRUPOS.txt` |

Archivos compartidos (cambiar solo avisando a los demás): `Protocolo.java`, `ServidorSocket.main`, `ConexionBD.inicializar`, `Despachador.describir`, `VentanaBase.java`, `bd/cocochat.sql`.
Cada quien agrega sus líneas en **su sección** de esos archivos para que Git no marque conflictos.

## Ramas
- `main`: estable. Nadie sube directo; solo por Pull Request.
- `equipo-1`, `equipo-2`, `equipo-3`: cada equipo trabaja en la suya.

Antes de abrir un PR: traer lo último de `main` a tu rama (`git pull origin main`), compilar y correr tu prueba y las de los demás.
