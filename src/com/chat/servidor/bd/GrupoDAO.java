package com.chat.servidor.bd;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public class GrupoDAO {

    public static final String ADMIN = "ADMIN";
    public static final String MIEMBRO = "MIEMBRO";
    public static final String PENDIENTE = "PENDIENTE";
    public static final String ACEPTADA = "ACEPTADA";

    public static final int MAX_NOMBRE = 50;

    public static final String SQL_CREAR_TABLA_GRUPOS =
            "CREATE TABLE IF NOT EXISTS grupos ("
            + " id INT AUTO_INCREMENT PRIMARY KEY,"
            + " nombre VARCHAR(50) NOT NULL,"
            + " creador VARCHAR(20) NOT NULL,"
            + " fecha TIMESTAMP DEFAULT CURRENT_TIMESTAMP,"
            + " FOREIGN KEY (creador) REFERENCES usuarios(usuario) ON DELETE CASCADE"
            + ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4";

    public static final String SQL_CREAR_TABLA_MIEMBROS =
            "CREATE TABLE IF NOT EXISTS grupo_miembros ("
            + " grupo_id INT NOT NULL,"
            + " usuario VARCHAR(20) NOT NULL,"
            + " rol VARCHAR(20) NOT NULL DEFAULT 'MIEMBRO',"
            + " estado VARCHAR(20) NOT NULL DEFAULT 'PENDIENTE',"
            + " invitado_por VARCHAR(20) NULL,"
            + " ultimo_leido INT NOT NULL DEFAULT 0,"
            + " fecha TIMESTAMP DEFAULT CURRENT_TIMESTAMP,"
            + " PRIMARY KEY (grupo_id, usuario),"
            + " KEY idx_miembro_usuario (usuario),"
            + " FOREIGN KEY (grupo_id) REFERENCES grupos(id) ON DELETE CASCADE,"
            + " FOREIGN KEY (usuario) REFERENCES usuarios(usuario) ON DELETE CASCADE,"
            + " FOREIGN KEY (invitado_por) REFERENCES usuarios(usuario) ON DELETE SET NULL"
            + ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4";

    public static final String SQL_CREAR_TABLA_MENSAJES =
            "CREATE TABLE IF NOT EXISTS mensajes_grupo ("
            + " id INT AUTO_INCREMENT PRIMARY KEY,"
            + " grupo_id INT NOT NULL,"
            + " emisor VARCHAR(20) NOT NULL,"
            + " contenido TEXT NOT NULL,"
            + " fecha TIMESTAMP DEFAULT CURRENT_TIMESTAMP,"
            + " KEY idx_mensaje_grupo (grupo_id, id),"
            + " FOREIGN KEY (grupo_id) REFERENCES grupos(id) ON DELETE CASCADE,"
            + " FOREIGN KEY (emisor) REFERENCES usuarios(usuario) ON DELETE CASCADE"
            + ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4";

    /** Un grupo visto por un usuario: id, nombre y su rol en el. */
    public static class GrupoInfo {
        public final int id;
        public final String nombre;
        public final String rol;

        public GrupoInfo(int id, String nombre, String rol) {
            this.id = id;
            this.nombre = nombre;
            this.rol = rol;
        }
    }

    /** Una invitacion pendiente: a que grupo y quien invito. */
    public static class Invitacion {
        public final int grupoId;
        public final String nombreGrupo;
        public final String invitadoPor;

        public Invitacion(int grupoId, String nombreGrupo, String invitadoPor) {
            this.grupoId = grupoId;
            this.nombreGrupo = nombreGrupo;
            this.invitadoPor = invitadoPor;
        }
    }

    /** Un mensaje guardado en un grupo. */
    public static class MensajeGrupo {
        public final int id;
        public final String emisor;
        public final String contenido;
        public final String fecha;

        public MensajeGrupo(int id, String emisor, String contenido, String fecha) {
            this.id = id;
            this.emisor = emisor;
            this.contenido = contenido;
            this.fecha = fecha;
        }
    }

    //  Crear y eliminar grupos
    public int crearGrupo(String nombre, String creador, List<String> invitados) throws SQLException {
        try (Connection con = ConexionBD.obtener()) {
            con.setAutoCommit(false);
            try {
                int id;
                try (PreparedStatement ps = con.prepareStatement(
                        "INSERT INTO grupos (nombre, creador) VALUES (?, ?)",
                        Statement.RETURN_GENERATED_KEYS)) {
                    ps.setString(1, nombre);
                    ps.setString(2, creador);
                    ps.executeUpdate();
                    try (ResultSet rs = ps.getGeneratedKeys()) {
                        rs.next();
                        id = rs.getInt(1);
                    }
                }
                try (PreparedStatement ps = con.prepareStatement(
                        "INSERT INTO grupo_miembros (grupo_id, usuario, rol, estado) VALUES (?, ?, 'ADMIN', 'ACEPTADA')")) {
                    ps.setInt(1, id);
                    ps.setString(2, creador);
                    ps.executeUpdate();
                }
                if (invitados != null) {
                    try (PreparedStatement ps = con.prepareStatement(
                            "INSERT INTO grupo_miembros (grupo_id, usuario, rol, estado, invitado_por)"
                            + " VALUES (?, ?, 'MIEMBRO', 'PENDIENTE', ?)")) {
                        for (String invitado : invitados) {
                            if (invitado.equals(creador)) continue;
                            ps.setInt(1, id);
                            ps.setString(2, invitado);
                            ps.setString(3, creador);
                            ps.addBatch();
                        }
                        ps.executeBatch();
                    }
                }
                con.commit();
                return id;
            } catch (SQLException e) {
                con.rollback();
                throw e;
            }
        }
    }

    public boolean eliminarGrupo(int grupoId) throws SQLException {
        try (Connection con = ConexionBD.obtener();
             PreparedStatement ps = con.prepareStatement("DELETE FROM grupos WHERE id = ?")) {
            ps.setInt(1, grupoId);
            return ps.executeUpdate() > 0;
        }
    }

    /**
     * Ids de los grupos con menos de "minimo" personas (integrantes + invitaciones
     * pendientes), incluidos los que se quedaron sin nadie. Sirve para limpiar al
     * arrancar el servidor grupos que quedaron incompletos.
     */
    public List<Integer> gruposConMenosDe(int minimo) throws SQLException {
        String sql = "SELECT g.id FROM grupos g LEFT JOIN grupo_miembros m ON m.grupo_id = g.id"
                + " GROUP BY g.id HAVING COUNT(m.usuario) < ? ORDER BY g.id";
        List<Integer> ids = new ArrayList<>();
        try (Connection con = ConexionBD.obtener();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, minimo);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    ids.add(rs.getInt(1));
                }
            }
        }
        return ids;
    }

    public boolean existeGrupo(int grupoId) throws SQLException {
        return existe("SELECT 1 FROM grupos WHERE id = ?", grupoId);
    }

    public String nombreGrupo(int grupoId) throws SQLException {
        try (Connection con = ConexionBD.obtener();
             PreparedStatement ps = con.prepareStatement("SELECT nombre FROM grupos WHERE id = ?")) {
            ps.setInt(1, grupoId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getString("nombre") : null;
            }
        }
    }

    //  Invitaciones
    public boolean invitar(int grupoId, String usuario, String invitadoPor) throws SQLException {
        String sql = "INSERT IGNORE INTO grupo_miembros (grupo_id, usuario, rol, estado, invitado_por)"
                + " VALUES (?, ?, 'MIEMBRO', 'PENDIENTE', ?)";
        try (Connection con = ConexionBD.obtener();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, grupoId);
            ps.setString(2, usuario);
            ps.setString(3, invitadoPor);
            return ps.executeUpdate() > 0;
        }
    }

    public boolean aceptarInvitacion(int grupoId, String usuario) throws SQLException {
        String sql = "UPDATE grupo_miembros SET estado = 'ACEPTADA',"
                + " ultimo_leido = (SELECT COALESCE(MAX(id), 0) FROM mensajes_grupo WHERE grupo_id = ?)"
                + " WHERE grupo_id = ? AND usuario = ? AND estado = 'PENDIENTE'";
        try (Connection con = ConexionBD.obtener();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, grupoId);
            ps.setInt(2, grupoId);
            ps.setString(3, usuario);
            return ps.executeUpdate() > 0;
        }
    }

    public boolean borrarInvitacion(int grupoId, String usuario) throws SQLException {
        String sql = "DELETE FROM grupo_miembros WHERE grupo_id = ? AND usuario = ? AND estado = 'PENDIENTE'";
        try (Connection con = ConexionBD.obtener();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, grupoId);
            ps.setString(2, usuario);
            return ps.executeUpdate() > 0;
        }
    }

    public List<Invitacion> listarInvitaciones(String usuario) throws SQLException {
        String sql = "SELECT g.id, g.nombre, m.invitado_por FROM grupo_miembros m"
                + " JOIN grupos g ON g.id = m.grupo_id"
                + " WHERE m.usuario = ? AND m.estado = 'PENDIENTE' ORDER BY m.fecha, g.id";
        List<Invitacion> lista = new ArrayList<>();
        try (Connection con = ConexionBD.obtener();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, usuario);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    lista.add(new Invitacion(rs.getInt("id"), rs.getString("nombre"), rs.getString("invitado_por")));
                }
            }
        }
        return lista;
    }

    public List<String> listarInvitadosPendientes(int grupoId) throws SQLException {
        return listarNombres("SELECT usuario FROM grupo_miembros"
                + " WHERE grupo_id = ? AND estado = 'PENDIENTE' ORDER BY fecha, usuario", grupoId);
    }

    //  Integrantes
    public boolean esIntegrante(int grupoId, String usuario) throws SQLException {
        return existe("SELECT 1 FROM grupo_miembros WHERE grupo_id = ? AND usuario = ? AND estado = 'ACEPTADA'",
                grupoId, usuario);
    }

    public boolean esAdmin(int grupoId, String usuario) throws SQLException {
        return existe("SELECT 1 FROM grupo_miembros WHERE grupo_id = ? AND usuario = ?"
                + " AND estado = 'ACEPTADA' AND rol = 'ADMIN'", grupoId, usuario);
    }

    public boolean tieneInvitacion(int grupoId, String usuario) throws SQLException {
        return existe("SELECT 1 FROM grupo_miembros WHERE grupo_id = ? AND usuario = ? AND estado = 'PENDIENTE'",
                grupoId, usuario);
    }

    public Map<String, String> listarIntegrantes(int grupoId) throws SQLException {
        String sql = "SELECT usuario, rol FROM grupo_miembros"
                + " WHERE grupo_id = ? AND estado = 'ACEPTADA' ORDER BY fecha, usuario";
        Map<String, String> mapa = new LinkedHashMap<>();
        try (Connection con = ConexionBD.obtener();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, grupoId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    mapa.put(rs.getString("usuario"), rs.getString("rol"));
                }
            }
        }
        return mapa;
    }

    public int contarIntegrantes(int grupoId) throws SQLException {
        return contar("SELECT COUNT(*) FROM grupo_miembros WHERE grupo_id = ? AND estado = 'ACEPTADA'", grupoId);
    }

    public int contarAdmins(int grupoId) throws SQLException {
        return contar("SELECT COUNT(*) FROM grupo_miembros WHERE grupo_id = ?"
                + " AND estado = 'ACEPTADA' AND rol = 'ADMIN'", grupoId);
    }

    public boolean quitarIntegrante(int grupoId, String usuario) throws SQLException {
        String sql = "DELETE FROM grupo_miembros WHERE grupo_id = ? AND usuario = ? AND estado = 'ACEPTADA'";
        try (Connection con = ConexionBD.obtener();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, grupoId);
            ps.setString(2, usuario);
            return ps.executeUpdate() > 0;
        }
    }

    public boolean cambiarRol(int grupoId, String usuario, String rol) throws SQLException {
        if (!ADMIN.equals(rol) && !MIEMBRO.equals(rol)) {
            throw new IllegalArgumentException("Rol invalido: " + rol);
        }
        String sql = "UPDATE grupo_miembros SET rol = ? WHERE grupo_id = ? AND usuario = ? AND estado = 'ACEPTADA'";
        try (Connection con = ConexionBD.obtener();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, rol);
            ps.setInt(2, grupoId);
            ps.setString(3, usuario);
            return ps.executeUpdate() > 0;
        }
    }

    /** Grupos en los que el usuario ya es integrante. */
    public List<GrupoInfo> listarGruposDe(String usuario) throws SQLException {
        String sql = "SELECT g.id, g.nombre, m.rol FROM grupo_miembros m"
                + " JOIN grupos g ON g.id = m.grupo_id"
                + " WHERE m.usuario = ? AND m.estado = 'ACEPTADA' ORDER BY g.nombre, g.id";
        List<GrupoInfo> lista = new ArrayList<>();
        try (Connection con = ConexionBD.obtener();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, usuario);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    lista.add(new GrupoInfo(rs.getInt("id"), rs.getString("nombre"), rs.getString("rol")));
                }
            }
        }
        return lista;
    }

    //  Mensajes e historial
    public int guardarMensaje(int grupoId, String emisor, String contenido) throws SQLException {
        try (Connection con = ConexionBD.obtener();
             PreparedStatement ps = con.prepareStatement(
                     "INSERT INTO mensajes_grupo (grupo_id, emisor, contenido) VALUES (?, ?, ?)",
                     Statement.RETURN_GENERATED_KEYS)) {
            ps.setInt(1, grupoId);
            ps.setString(2, emisor);
            ps.setString(3, contenido);
            ps.executeUpdate();
            try (ResultSet rs = ps.getGeneratedKeys()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }

    public List<MensajeGrupo> historial(int grupoId) throws SQLException {
        String sql = "SELECT id, emisor, contenido, DATE_FORMAT(fecha, '%d/%m %H:%i') AS hora"
                + " FROM mensajes_grupo WHERE grupo_id = ? ORDER BY id";
        List<MensajeGrupo> lista = new ArrayList<>();
        try (Connection con = ConexionBD.obtener();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, grupoId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    lista.add(new MensajeGrupo(rs.getInt("id"), rs.getString("emisor"),
                            rs.getString("contenido"), rs.getString("hora")));
                }
            }
        }
        return lista;
    }

    public boolean marcarLeido(int grupoId, String usuario) throws SQLException {
        String sql = "UPDATE grupo_miembros SET"
                + " ultimo_leido = (SELECT COALESCE(MAX(id), 0) FROM mensajes_grupo WHERE grupo_id = ?)"
                + " WHERE grupo_id = ? AND usuario = ? AND estado = 'ACEPTADA'";
        try (Connection con = ConexionBD.obtener();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, grupoId);
            ps.setInt(2, grupoId);
            ps.setString(3, usuario);
            return ps.executeUpdate() > 0;
        }
    }

    public Map<Integer, Integer> pendientesPorGrupo(String usuario) throws SQLException {
        String sql = "SELECT m.grupo_id, COUNT(*) AS n FROM grupo_miembros gm"
                + " JOIN mensajes_grupo m ON m.grupo_id = gm.grupo_id AND m.id > gm.ultimo_leido"
                + " WHERE gm.usuario = ? AND gm.estado = 'ACEPTADA' AND m.emisor <> ?"
                + " GROUP BY m.grupo_id ORDER BY m.grupo_id";
        Map<Integer, Integer> mapa = new LinkedHashMap<>();
        try (Connection con = ConexionBD.obtener();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, usuario);
            ps.setString(2, usuario);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    mapa.put(rs.getInt("grupo_id"), rs.getInt("n"));
                }
            }
        }
        return mapa;
    }

    //  Auxiliares
    private boolean existe(String sql, int grupoId) throws SQLException {
        try (Connection con = ConexionBD.obtener();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, grupoId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    private boolean existe(String sql, int grupoId, String usuario) throws SQLException {
        try (Connection con = ConexionBD.obtener();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, grupoId);
            ps.setString(2, usuario);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    private int contar(String sql, int grupoId) throws SQLException {
        try (Connection con = ConexionBD.obtener();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, grupoId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getInt(1) : 0;
            }
        }
    }

    private List<String> listarNombres(String sql, int grupoId) throws SQLException {
        List<String> lista = new ArrayList<>();
        try (Connection con = ConexionBD.obtener();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, grupoId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    lista.add(rs.getString(1));
                }
            }
        }
        return lista;
    }
}
