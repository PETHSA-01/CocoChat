package com.chat.servidor.bd;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * EQUIPO 2 - Todo el SQL de amistades y de mensajes persistentes entre amigos.
 *
 * Tabla amistades:
 *   usuario1 = quien envio la solicitud, usuario2 = quien la recibio.
 *   estado   = 'PENDIENTE' (esperando respuesta) o 'ACEPTADA' (ya son amigos).
 *   Rechazar, cancelar o eliminar la amistad BORRA la fila (asi se puede volver
 *   a invitar y empezar desde cero, como pidio el profe).
 *
 * Tabla mensajes_amigos:
 *   entregado = 0 mientras el receptor no ha abierto el chat (mensaje pendiente),
 *               1 cuando ya lo vio.
 *
 * Los chats TEMPORALES no se guardan aqui: solo viven en memoria de los clientes.
 * Usa ConexionBD.obtener() igual que UsuarioDAO.
 */
public class ChatDAO {

    public static final String ACEPTADA = "ACEPTADA";
    public static final String PENDIENTE = "PENDIENTE";

    public static final String SQL_CREAR_TABLA_AMISTADES =
            "CREATE TABLE IF NOT EXISTS amistades ("
            + " id INT AUTO_INCREMENT PRIMARY KEY,"
            + " usuario1 VARCHAR(20) NOT NULL,"
            + " usuario2 VARCHAR(20) NOT NULL,"
            + " estado VARCHAR(20) NOT NULL DEFAULT 'PENDIENTE',"
            + " fecha TIMESTAMP DEFAULT CURRENT_TIMESTAMP,"
            + " UNIQUE KEY uk_par (usuario1, usuario2),"
            + " FOREIGN KEY (usuario1) REFERENCES usuarios(usuario) ON DELETE CASCADE,"
            + " FOREIGN KEY (usuario2) REFERENCES usuarios(usuario) ON DELETE CASCADE"
            + ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4";

    public static final String SQL_CREAR_TABLA_MENSAJES =
            "CREATE TABLE IF NOT EXISTS mensajes_amigos ("
            + " id INT AUTO_INCREMENT PRIMARY KEY,"
            + " emisor VARCHAR(20) NOT NULL,"
            + " receptor VARCHAR(20) NOT NULL,"
            + " contenido TEXT NOT NULL,"
            + " entregado TINYINT(1) NOT NULL DEFAULT 0,"
            + " fecha TIMESTAMP DEFAULT CURRENT_TIMESTAMP,"
            + " FOREIGN KEY (emisor) REFERENCES usuarios(usuario) ON DELETE CASCADE,"
            + " FOREIGN KEY (receptor) REFERENCES usuarios(usuario) ON DELETE CASCADE"
            + ") ENGINE=InnoDB DEFAULT CHARSET=utf8mb4";

    /** Un mensaje guardado entre dos amigos. */
    public static class MensajeGuardado {
        public final String emisor;
        public final String contenido;
        public final String fecha;

        public MensajeGuardado(String emisor, String contenido, String fecha) {
            this.emisor = emisor;
            this.contenido = contenido;
            this.fecha = fecha;
        }
    }

    // =====================================================================
    //  Consultas de la relacion
    // =====================================================================

    /** true si los dos ya son amigos (ACEPTADA, sin importar quien invito). */
    public boolean sonAmigos(String usuarioA, String usuarioB) throws SQLException {
        return ACEPTADA.equals(estadoRelacion(usuarioA, usuarioB));
    }

    /**
     * Estado entre dos usuarios en cualquier direccion:
     * null (no hay nada), "PENDIENTE" o "ACEPTADA".
     */
    public String estadoRelacion(String usuarioA, String usuarioB) throws SQLException {
        String sql = "SELECT estado FROM amistades "
                + "WHERE (usuario1 = ? AND usuario2 = ?) OR (usuario1 = ? AND usuario2 = ?)";
        try (Connection con = ConexionBD.obtener();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, usuarioA);
            ps.setString(2, usuarioB);
            ps.setString(3, usuarioB);
            ps.setString(4, usuarioA);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? rs.getString("estado") : null;
            }
        }
    }

    /** true si "de" le envio a "para" una solicitud que sigue PENDIENTE (con direccion). */
    public boolean haySolicitudPendiente(String de, String para) throws SQLException {
        String sql = "SELECT 1 FROM amistades WHERE usuario1 = ? AND usuario2 = ? AND estado = 'PENDIENTE'";
        try (Connection con = ConexionBD.obtener();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, de);
            ps.setString(2, para);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    // =====================================================================
    //  Solicitudes
    // =====================================================================

    /** Crea una solicitud de amistad pendiente de origen -> destino. */
    public boolean crearSolicitud(String origen, String destino) throws SQLException {
        String sql = "INSERT INTO amistades (usuario1, usuario2, estado) VALUES (?, ?, 'PENDIENTE')";
        try (Connection con = ConexionBD.obtener();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, origen);
            ps.setString(2, destino);
            return ps.executeUpdate() > 0;
        }
    }

    /** Acepta la solicitud que envio solicitante -> receptor. */
    public boolean aceptarSolicitud(String solicitante, String receptor) throws SQLException {
        String sql = "UPDATE amistades SET estado = 'ACEPTADA' "
                + "WHERE usuario1 = ? AND usuario2 = ? AND estado = 'PENDIENTE'";
        try (Connection con = ConexionBD.obtener();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, solicitante);
            ps.setString(2, receptor);
            return ps.executeUpdate() > 0;
        }
    }

    /**
     * Borra una solicitud pendiente de solicitante -> receptor.
     * Sirve para RECHAZAR (lo hace el receptor) y para CANCELAR (lo hace el solicitante).
     */
    public boolean borrarSolicitud(String solicitante, String receptor) throws SQLException {
        String sql = "DELETE FROM amistades "
                + "WHERE usuario1 = ? AND usuario2 = ? AND estado = 'PENDIENTE'";
        try (Connection con = ConexionBD.obtener();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, solicitante);
            ps.setString(2, receptor);
            return ps.executeUpdate() > 0;
        }
    }

    /** Usuarios que le enviaron solicitud a este usuario (pendientes). */
    public List<String> listarSolicitudesRecibidas(String receptor) throws SQLException {
        return listarUna("SELECT usuario1 AS nombre FROM amistades "
                + "WHERE usuario2 = ? AND estado = 'PENDIENTE' ORDER BY fecha, id", receptor);
    }

    /** Usuarios a los que este usuario les envio solicitud y no han respondido. */
    public List<String> listarSolicitudesEnviadas(String solicitante) throws SQLException {
        return listarUna("SELECT usuario2 AS nombre FROM amistades "
                + "WHERE usuario1 = ? AND estado = 'PENDIENTE' ORDER BY fecha, id", solicitante);
    }

    // =====================================================================
    //  Amigos
    // =====================================================================

    /**
     * Elimina la amistad (solo si estaba ACEPTADA) y borra todo su historial
     * en una sola transaccion. Devuelve false si no eran amigos.
     */
    public boolean eliminarAmistadYHistorial(String usuarioA, String usuarioB) throws SQLException {
        try (Connection con = ConexionBD.obtener()) {
            con.setAutoCommit(false);
            try {
                int filasAmistad;
                String sqlAmistad = "DELETE FROM amistades "
                        + "WHERE ((usuario1 = ? AND usuario2 = ?) OR (usuario1 = ? AND usuario2 = ?)) "
                        + "AND estado = 'ACEPTADA'";
                try (PreparedStatement ps = con.prepareStatement(sqlAmistad)) {
                    ps.setString(1, usuarioA);
                    ps.setString(2, usuarioB);
                    ps.setString(3, usuarioB);
                    ps.setString(4, usuarioA);
                    filasAmistad = ps.executeUpdate();
                }
                if (filasAmistad == 0) {
                    con.rollback();
                    return false;
                }

                String sqlMensajes = "DELETE FROM mensajes_amigos "
                        + "WHERE (emisor = ? AND receptor = ?) OR (emisor = ? AND receptor = ?)";
                try (PreparedStatement ps = con.prepareStatement(sqlMensajes)) {
                    ps.setString(1, usuarioA);
                    ps.setString(2, usuarioB);
                    ps.setString(3, usuarioB);
                    ps.setString(4, usuarioA);
                    ps.executeUpdate();
                }

                con.commit();
                return true;
            } catch (SQLException e) {
                con.rollback();
                throw e;
            } finally {
                con.setAutoCommit(true);
            }
        }
    }

    /** Nombres de todos los amigos aceptados de un usuario. */
    public List<String> listarAmigos(String usuario) throws SQLException {
        List<String> amigos = new ArrayList<>();
        String sql = "SELECT CASE WHEN usuario1 = ? THEN usuario2 ELSE usuario1 END AS amigo "
                + "FROM amistades "
                + "WHERE (usuario1 = ? OR usuario2 = ?) AND estado = 'ACEPTADA' "
                + "ORDER BY amigo";
        try (Connection con = ConexionBD.obtener();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, usuario);
            ps.setString(2, usuario);
            ps.setString(3, usuario);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    amigos.add(rs.getString("amigo"));
                }
            }
        }
        return amigos;
    }

    // =====================================================================
    //  Mensajes persistentes
    // =====================================================================

    /** Guarda un mensaje entre amigos como pendiente (entregado = 0). */
    public void guardarMensajeAmigo(String emisor, String receptor, String contenido) throws SQLException {
        String sql = "INSERT INTO mensajes_amigos (emisor, receptor, contenido, entregado) VALUES (?, ?, ?, 0)";
        try (Connection con = ConexionBD.obtener();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, emisor);
            ps.setString(2, receptor);
            ps.setString(3, contenido);
            ps.executeUpdate();
        }
    }

    /**
     * Todo el historial entre usuario y amigo en orden cronologico
     * y marca como leidos los mensajes que el amigo le envio al usuario.
     */
    public List<MensajeGuardado> obtenerHistorialYMarcarLeidos(String usuario, String amigo) throws SQLException {
        List<MensajeGuardado> historial = new ArrayList<>();
        String sqlSelect = "SELECT emisor, contenido, DATE_FORMAT(fecha, '%d/%m %H:%i') AS hora "
                + "FROM mensajes_amigos "
                + "WHERE (emisor = ? AND receptor = ?) OR (emisor = ? AND receptor = ?) "
                + "ORDER BY id ASC";
        try (Connection con = ConexionBD.obtener();
             PreparedStatement ps = con.prepareStatement(sqlSelect)) {
            ps.setString(1, usuario);
            ps.setString(2, amigo);
            ps.setString(3, amigo);
            ps.setString(4, usuario);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    historial.add(new MensajeGuardado(
                            rs.getString("emisor"),
                            rs.getString("contenido"),
                            rs.getString("hora")));
                }
            }
        }
        marcarLeidos(usuario, amigo);
        return historial;
    }

    /** Marca como leidos los mensajes que "amigo" le envio a "usuario". */
    public int marcarLeidos(String usuario, String amigo) throws SQLException {
        String sql = "UPDATE mensajes_amigos SET entregado = 1 "
                + "WHERE emisor = ? AND receptor = ? AND entregado = 0";
        try (Connection con = ConexionBD.obtener();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, amigo);
            ps.setString(2, usuario);
            return ps.executeUpdate();
        }
    }

    /** Cuantos mensajes sin leer tiene este receptor de cada amigo. */
    public Map<String, Integer> contarPendientesPorAmigo(String receptor) throws SQLException {
        Map<String, Integer> mapa = new LinkedHashMap<>();
        String sql = "SELECT emisor, COUNT(*) AS total "
                + "FROM mensajes_amigos "
                + "WHERE receptor = ? AND entregado = 0 "
                + "GROUP BY emisor ORDER BY emisor";
        try (Connection con = ConexionBD.obtener();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, receptor);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    mapa.put(rs.getString("emisor"), rs.getInt("total"));
                }
            }
        }
        return mapa;
    }

    // ---------------- auxiliar ----------------

    private List<String> listarUna(String sql, String parametro) throws SQLException {
        List<String> lista = new ArrayList<>();
        try (Connection con = ConexionBD.obtener();
             PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setString(1, parametro);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    lista.add(rs.getString("nombre"));
                }
            }
        }
        return lista;
    }
}
