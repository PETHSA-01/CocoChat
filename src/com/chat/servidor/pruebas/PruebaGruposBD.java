package com.chat.servidor.pruebas;

import com.chat.servidor.bd.ConexionBD;
import com.chat.servidor.bd.GrupoDAO;
import com.chat.servidor.bd.UsuarioDAO;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * EQUIPO 3 - Prueba automatica de la base de datos de grupos (GrupoDAO).
 *
 * Revisa que las tablas existan y que GrupoDAO haga bien lo basico: crear,
 * invitar, aceptar, rechazar, roles, mensajes, pendientes y borrado en cascada.
 * NO prueba reglas del profe (eso va en ManejadorGrupos cuando lo hagan).
 *
 * Necesita MySQL encendido. Usa usuarios pgrp_... y los borra al empezar y al terminar.
 * Ejecutar: clic derecho en este archivo -> Run File.
 */
public class PruebaGruposBD {

    static final String ANA = "pgrp_ana";
    static final String BETO = "pgrp_beto";
    static final String CARL = "pgrp_carl";

    private static int fallos;
    private static int total;

    public static void main(String[] args) throws Exception {
        if (!ConexionBD.inicializar(m -> System.out.println("    [bd] " + m))) {
            System.out.println("No hay base de datos: enciende MySQL y vuelve a intentar.");
            return;
        }
        limpiar();
        UsuarioDAO usuarios = new UsuarioDAO();
        for (String u : new String[]{ANA, BETO, CARL}) {
            usuarios.registrar(u, "1234", u + "@mail.com", "Color", "rosa");
        }
        GrupoDAO dao = new GrupoDAO();

        System.out.println("\n--- Crear e invitar ---");
        int g = dao.crearGrupo("Prueba ñ|acentos é", ANA, Arrays.asList(BETO, CARL, ANA));
        revisar("se creo el grupo", dao.existeGrupo(g));
        revisar("nombre intacto", "Prueba ñ|acentos é".equals(dao.nombreGrupo(g)));
        revisar("el creador es ADMIN", dao.esAdmin(g, ANA));
        revisar("solo el creador es integrante", dao.contarIntegrantes(g) == 1);
        revisar("beto y carl invitados", dao.listarInvitadosPendientes(g).size() == 2);
        revisar("beto tiene la invitacion", dao.tieneInvitacion(g, BETO));
        revisar("beto ve su invitacion", dao.listarInvitaciones(BETO).size() == 1
                && ANA.equals(dao.listarInvitaciones(BETO).get(0).invitadoPor));
        revisar("no se repite invitacion", !dao.invitar(g, BETO, ANA));
        revisar("pendiente no es integrante", !dao.esIntegrante(g, BETO));

        System.out.println("\n--- Responder ---");
        dao.guardarMensaje(g, ANA, "mensaje de antes");
        revisar("beto acepta", dao.aceptarInvitacion(g, BETO));
        revisar("beto ya es integrante", dao.esIntegrante(g, BETO));
        revisar("beto no trae pendientes de antes de entrar", !dao.pendientesPorGrupo(BETO).containsKey(g));
        revisar("no se acepta dos veces", !dao.aceptarInvitacion(g, BETO));
        revisar("carl rechaza", dao.borrarInvitacion(g, CARL));
        revisar("carl ya no tiene invitacion", !dao.tieneInvitacion(g, CARL));
        revisar("ahora son 2 integrantes", dao.contarIntegrantes(g) == 2);

        System.out.println("\n--- Roles ---");
        revisar("beto es MIEMBRO", GrupoDAO.MIEMBRO.equals(dao.listarIntegrantes(g).get(BETO)));
        revisar("beto sube a ADMIN", dao.cambiarRol(g, BETO, GrupoDAO.ADMIN) && dao.contarAdmins(g) == 2);
        revisar("beto baja a MIEMBRO", dao.cambiarRol(g, BETO, GrupoDAO.MIEMBRO) && dao.contarAdmins(g) == 1);
        boolean rolInvalido = false;
        try {
            dao.cambiarRol(g, BETO, "JEFE");
        } catch (IllegalArgumentException e) {
            rolInvalido = true;
        }
        revisar("rol invalido se rechaza", rolInvalido);
        List<GrupoDAO.GrupoInfo> deBeto = dao.listarGruposDe(BETO);
        revisar("beto ve el grupo en su lista", deBeto.size() == 1 && deBeto.get(0).id == g);

        System.out.println("\n--- Mensajes ---");
        dao.guardarMensaje(g, ANA, "hola | con \\ y ñ");
        dao.guardarMensaje(g, ANA, "segundo");
        dao.guardarMensaje(g, BETO, "respuesta de beto");
        Map<Integer, Integer> pend = dao.pendientesPorGrupo(BETO);
        revisar("beto tiene 2 pendientes (no cuenta los suyos)", Integer.valueOf(2).equals(pend.get(g)));
        List<GrupoDAO.MensajeGrupo> hist = dao.historial(g);
        revisar("historial completo y en orden", hist.size() == 4
                && "mensaje de antes".equals(hist.get(0).contenido)
                && "respuesta de beto".equals(hist.get(3).contenido));
        revisar("caracteres especiales intactos", "hola | con \\ y ñ".equals(hist.get(1).contenido));
        revisar("beto marca leido", dao.marcarLeido(g, BETO) && !dao.pendientesPorGrupo(BETO).containsKey(g));

        System.out.println("\n--- Salir y eliminar ---");
        revisar("beto sale", dao.quitarIntegrante(g, BETO) && !dao.esIntegrante(g, BETO));
        revisar("queda 1 integrante", dao.contarIntegrantes(g) == 1);
        dao.invitar(g, CARL, ANA);
        revisar("eliminar grupo", dao.eliminarGrupo(g) && !dao.existeGrupo(g));
        revisar("se borraron integrantes, invitaciones y mensajes",
                contarFilas("SELECT COUNT(*) FROM grupo_miembros WHERE grupo_id = " + g) == 0
                && contarFilas("SELECT COUNT(*) FROM mensajes_grupo WHERE grupo_id = " + g) == 0);
        revisar("carl ya no ve la invitacion", dao.listarInvitaciones(CARL).isEmpty());

        limpiar();
        System.out.println();
        System.out.println(fallos == 0 ? "TODO BIEN: " + total + " pruebas" : "FALLARON " + fallos + " de " + total);
    }

    private static void revisar(String nombre, boolean ok) {
        total++;
        if (!ok) fallos++;
        System.out.println((ok ? "  OK    " : "  FALLO ") + total + ". " + nombre);
    }

    /** Borra los usuarios de prueba; por ON DELETE CASCADE se va todo lo suyo. */
    private static void limpiar() throws SQLException {
        try (Connection con = ConexionBD.obtener();
             PreparedStatement ps = con.prepareStatement("DELETE FROM usuarios WHERE usuario LIKE 'pgrp\\_%'")) {
            ps.executeUpdate();
        }
    }

    private static int contarFilas(String sql) throws SQLException {
        try (Connection con = ConexionBD.obtener();
             java.sql.Statement st = con.createStatement();
             java.sql.ResultSet rs = st.executeQuery(sql)) {
            return rs.next() ? rs.getInt(1) : -1;
        }
    }
}
