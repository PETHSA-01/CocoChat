package com.chat.servidor;

import com.chat.common.Peticion;
import com.chat.common.Protocolo;
import com.chat.common.Usuario;
import com.chat.servidor.bd.ChatDAO;
import com.chat.servidor.bd.UsuarioDAO;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * EQUIPO 2 - Chats temporales, amistades y chats persistentes entre amigos.
 *
 * Reglas del profe que se cumplen aqui:
 *  - Chat TEMPORAL: solo con usuarios conectados. No se guarda en la base de
 *    datos; si cualquiera de los dos sale del sistema, el chat se borra para
 *    ambos (los clientes lo borran al recibir EVENTO|ESTADO|usuario|0).
 *  - Chat de AMIGOS: se guarda en la BD y se puede enviar aunque el amigo este
 *    desconectado; al conectarse ve sus mensajes pendientes.
 *  - Amistad por invitacion: se puede aceptar, rechazar, cancelar y eliminar.
 *    Al eliminar la amistad se borra todo el historial.
 *  - Si la misma persona esta en las dos listas, el campo "tipo" del mensaje
 *    (TEMPORAL o AMIGO) dice de cual chat viene, y solo AMIGO se guarda.
 *
 * Toda peticion se valida aqui aunque el cliente ya la haya validado: el
 * servidor nunca confia en el cliente.
 */
public class ManejadorChats implements ManejadorAccion {

    private static final String ERROR_BD = "No se pudo acceder a la base de datos del servidor";

    /**
     * Las operaciones de amistad leen y luego escriben la tabla. Con este candado
     * dos solicitudes cruzadas al mismo tiempo (ana->beto y beto->ana) no pueden
     * crear dos filas.
     */
    private static final Object CANDADO_AMISTAD = new Object();

    private final ChatDAO chatDAO;
    private final UsuarioDAO usuarioDAO;

    public ManejadorChats() {
        this(new ChatDAO(), new UsuarioDAO());
    }

    /** Para pruebas: permite usar DAOs falsos sin MySQL. */
    public ManejadorChats(ChatDAO chatDAO, UsuarioDAO usuarioDAO) {
        this.chatDAO = chatDAO;
        this.usuarioDAO = usuarioDAO;
    }

    @Override
    public boolean atiende(String accion) {
        switch (accion) {
            case Protocolo.MENSAJE:
            case Protocolo.AMISTAD_SOLICITAR:
            case Protocolo.AMISTAD_RESPONDER:
            case Protocolo.AMISTAD_CANCELAR:
            case Protocolo.AMISTAD_ELIMINAR:
            case Protocolo.HISTORIAL_AMIGO:
            case Protocolo.AMIGO_LEIDO:
            case Protocolo.AMIGOS_LISTA:
            case Protocolo.AMISTAD_SOLICITUDES:
            case Protocolo.AMISTAD_ENVIADAS:
            case Protocolo.PENDIENTES_AMIGO:
                return true;
            default:
                return false;
        }
    }

    @Override
    public void manejar(Peticion p, ManejadorCliente cliente) {
        try {
            switch (p.getAccion()) {
                case Protocolo.MENSAJE:
                    manejarMensaje(p, cliente);
                    break;
                case Protocolo.AMISTAD_SOLICITAR:
                    synchronized (CANDADO_AMISTAD) {
                        manejarSolicitar(p, cliente);
                    }
                    break;
                case Protocolo.AMISTAD_RESPONDER:
                    synchronized (CANDADO_AMISTAD) {
                        manejarResponder(p, cliente);
                    }
                    break;
                case Protocolo.AMISTAD_CANCELAR:
                    synchronized (CANDADO_AMISTAD) {
                        manejarCancelar(p, cliente);
                    }
                    break;
                case Protocolo.AMISTAD_ELIMINAR:
                    synchronized (CANDADO_AMISTAD) {
                        manejarEliminar(p, cliente);
                    }
                    break;
                case Protocolo.HISTORIAL_AMIGO:
                    manejarHistorial(p, cliente);
                    break;
                case Protocolo.AMIGO_LEIDO:
                    manejarLeido(p, cliente);
                    break;
                case Protocolo.AMIGOS_LISTA:
                    manejarListarAmigos(p, cliente);
                    break;
                case Protocolo.AMISTAD_SOLICITUDES:
                    manejarListaSimple(p, cliente, chatDAO.listarSolicitudesRecibidas(cliente.getUsuario()));
                    break;
                case Protocolo.AMISTAD_ENVIADAS:
                    manejarListaSimple(p, cliente, chatDAO.listarSolicitudesEnviadas(cliente.getUsuario()));
                    break;
                case Protocolo.PENDIENTES_AMIGO:
                    manejarPendientes(p, cliente);
                    break;
                default:
                    break;
            }
        } catch (SQLException e) {
            cliente.getLog().registrar("Error de base de datos en " + p.getAccion() + ": " + e.getMessage());
            if (Protocolo.MENSAJE.equals(p.getAccion())) {
                errorMensaje(cliente, ERROR_BD, campo(p, 1), campo(p, 2));
            } else {
                cliente.enviar(Protocolo.error(p.getAccion(), ERROR_BD));
            }
        }
    }

    // =====================================================================
    //  MENSAJE|origen|destino|tipo|texto
    // =====================================================================

    private void manejarMensaje(Peticion p, ManejadorCliente cliente) throws SQLException {
        String destino = campo(p, 1);
        String tipo = campo(p, 2);
        if (!p.tieneCampos(4)) {
            errorMensaje(cliente, "Faltan datos del mensaje", destino, tipo);
            return;
        }
        String yo = cliente.getUsuario();
        String origen = p.getCampo(0);
        String texto = p.getCampo(3);

        if (!origen.equals(yo)) {
            errorMensaje(cliente, "No puedes enviar mensajes en nombre de otro usuario", destino, tipo);
            return;
        }
        if (!Protocolo.TEMPORAL.equals(tipo) && !Protocolo.AMIGO.equals(tipo)) {
            errorMensaje(cliente, "Tipo de chat invalido: " + tipo, destino, tipo);
            return;
        }
        if (!Protocolo.esNombreValido(destino)) {
            errorMensaje(cliente, "El usuario destino no es valido", destino, tipo);
            return;
        }
        if (origen.equals(destino)) {
            errorMensaje(cliente, "No puedes enviarte mensajes a ti mismo", destino, tipo);
            return;
        }
        if (texto.trim().isEmpty()) {
            errorMensaje(cliente, "El mensaje no puede estar vacio", destino, tipo);
            return;
        }
        if (texto.length() > Protocolo.MAX_MENSAJE) {
            errorMensaje(cliente, "El mensaje es demasiado largo (maximo "
                    + Protocolo.MAX_MENSAJE + " caracteres)", destino, tipo);
            return;
        }
        if (!usuarioDAO.existe(destino)) {
            errorMensaje(cliente, "El usuario " + destino + " no existe", destino, tipo);
            return;
        }

        String paquete = Protocolo.armar(Protocolo.MENSAJE, origen, destino, tipo, texto);

        if (Protocolo.TEMPORAL.equals(tipo)) {
            // Chat temporal: nunca se guarda. Si el destino no esta, no se puede.
            if (!cliente.getClientes().enviarA(destino, paquete)) {
                errorMensaje(cliente, destino + " esta desconectado. El chat temporal ya no existe.",
                        destino, tipo);
                return;
            }
            cliente.getLog().registrar("Reenvie mensaje TEMPORAL de " + origen + " a " + destino + ": " + texto);
            cliente.enviar(Protocolo.ok(Protocolo.MENSAJE, destino, tipo, texto));
            return;
        }

        // Chat de amigos: primero se guarda (asi no se pierde), luego se entrega si esta conectado.
        if (!chatDAO.sonAmigos(origen, destino)) {
            errorMensaje(cliente, destino + " ya no esta en tu lista de amigos", destino, tipo);
            return;
        }
        chatDAO.guardarMensajeAmigo(origen, destino, texto);
        boolean entregado = cliente.getClientes().enviarA(destino, paquete);
        cliente.getLog().registrar("Guarde mensaje AMIGO de " + origen + " a " + destino + ": " + texto
                + (entregado ? " (entregado en vivo)" : " (pendiente: " + destino + " desconectado)"));
        cliente.enviar(Protocolo.ok(Protocolo.MENSAJE, destino, tipo, texto));
    }

    /** ERROR|MENSAJE|motivo|destino|tipo  -> el cliente sabe exactamente que chat avisar. */
    private static void errorMensaje(ManejadorCliente cliente, String motivo, String destino, String tipo) {
        cliente.enviar(Protocolo.armar(Protocolo.ERROR, Protocolo.MENSAJE, motivo,
                destino == null ? "" : destino, tipo == null ? "" : tipo));
    }

    // =====================================================================
    //  AMISTAD_SOLICITAR|usuario|destino
    // =====================================================================

    private void manejarSolicitar(Peticion p, ManejadorCliente cliente) throws SQLException {
        final String accion = Protocolo.AMISTAD_SOLICITAR;
        if (!validarPar(p, cliente, accion)) return;
        String yo = cliente.getUsuario();
        String destino = p.getCampo(1);

        if (yo.equals(destino)) {
            cliente.enviar(Protocolo.error(accion, "No puedes enviarte una solicitud a ti mismo"));
            return;
        }
        if (!usuarioDAO.existe(destino)) {
            cliente.enviar(Protocolo.error(accion, "El usuario " + destino + " no existe"));
            return;
        }
        String estado = chatDAO.estadoRelacion(yo, destino);
        if (ChatDAO.ACEPTADA.equals(estado)) {
            cliente.enviar(Protocolo.error(accion, destino + " ya es tu amigo"));
            return;
        }
        if (ChatDAO.PENDIENTE.equals(estado)) {
            if (chatDAO.haySolicitudPendiente(destino, yo)) {
                cliente.enviar(Protocolo.error(accion, destino
                        + " ya te envio una solicitud. Aceptala en Amigos > Solicitudes"));
            } else {
                cliente.enviar(Protocolo.error(accion, "Ya le enviaste una solicitud a " + destino
                        + ". Espera a que responda"));
            }
            return;
        }

        chatDAO.crearSolicitud(yo, destino);
        cliente.enviar(Protocolo.ok(accion, destino));
        cliente.getClientes().enviarA(destino, Protocolo.evento(Protocolo.AMISTAD_SOLICITUD, yo));
    }

    // =====================================================================
    //  AMISTAD_RESPONDER|usuario|solicitante|ACEPTA o RECHAZA
    // =====================================================================

    private void manejarResponder(Peticion p, ManejadorCliente cliente) throws SQLException {
        final String accion = Protocolo.AMISTAD_RESPONDER;
        if (!p.tieneCampos(3)) {
            cliente.enviar(Protocolo.error(accion, "Faltan datos de la respuesta"));
            return;
        }
        String yo = cliente.getUsuario();
        String solicitante = p.getCampo(1);
        String decision = p.getCampo(2);

        if (!yo.equals(p.getCampo(0))) {
            cliente.enviar(Protocolo.error(accion, "Solo puedes responder tus propias solicitudes"));
            return;
        }
        if (!Protocolo.ACEPTA.equals(decision) && !Protocolo.RECHAZA.equals(decision)) {
            cliente.enviar(Protocolo.error(accion, "Respuesta invalida: " + decision));
            return;
        }
        if (!Protocolo.esNombreValido(solicitante) || yo.equals(solicitante)) {
            cliente.enviar(Protocolo.error(accion, "Usuario invalido"));
            return;
        }

        boolean aceptar = Protocolo.ACEPTA.equals(decision);
        boolean hecho = aceptar
                ? chatDAO.aceptarSolicitud(solicitante, yo)
                : chatDAO.borrarSolicitud(solicitante, yo);
        if (!hecho) {
            cliente.enviar(Protocolo.error(accion, "Ya no hay una solicitud pendiente de " + solicitante
                    + " (pudo haberla cancelado)"));
            return;
        }

        cliente.enviar(Protocolo.ok(accion, solicitante, decision));
        cliente.getClientes().enviarA(solicitante, Protocolo.evento(
                aceptar ? Protocolo.AMISTAD_ACEPTADA : Protocolo.AMISTAD_RECHAZADA, yo));
    }

    // =====================================================================
    //  AMISTAD_CANCELAR|usuario|destino   (retirar una solicitud que yo envie)
    // =====================================================================

    private void manejarCancelar(Peticion p, ManejadorCliente cliente) throws SQLException {
        final String accion = Protocolo.AMISTAD_CANCELAR;
        if (!validarPar(p, cliente, accion)) return;
        String yo = cliente.getUsuario();
        String destino = p.getCampo(1);

        if (!chatDAO.borrarSolicitud(yo, destino)) {
            cliente.enviar(Protocolo.error(accion, "No tienes una solicitud pendiente con " + destino
                    + " (pudo haberla respondido)"));
            return;
        }
        cliente.enviar(Protocolo.ok(accion, destino));
        cliente.getClientes().enviarA(destino, Protocolo.evento(Protocolo.AMISTAD_CANCELADA, yo));
    }

    // =====================================================================
    //  AMISTAD_ELIMINAR|usuario|amigo
    // =====================================================================

    private void manejarEliminar(Peticion p, ManejadorCliente cliente) throws SQLException {
        final String accion = Protocolo.AMISTAD_ELIMINAR;
        if (!validarPar(p, cliente, accion)) return;
        String yo = cliente.getUsuario();
        String amigo = p.getCampo(1);

        if (!chatDAO.eliminarAmistadYHistorial(yo, amigo)) {
            cliente.enviar(Protocolo.error(accion, amigo + " no esta en tu lista de amigos"));
            return;
        }
        cliente.getLog().registrar(yo + " elimino la amistad con " + amigo + ". Se borro su historial.");
        cliente.enviar(Protocolo.ok(accion, amigo));
        cliente.getClientes().enviarA(amigo, Protocolo.evento(Protocolo.AMISTAD_ELIMINADA, yo));
    }

    // =====================================================================
    //  HISTORIAL_AMIGO|usuario|amigo
    // =====================================================================

    private void manejarHistorial(Peticion p, ManejadorCliente cliente) throws SQLException {
        final String accion = Protocolo.HISTORIAL_AMIGO;
        if (!p.tieneCampos(2)) {
            cliente.enviar(Protocolo.armar(Protocolo.ERROR, accion, "Faltan datos", campo(p, 1)));
            return;
        }
        String yo = cliente.getUsuario();
        String amigo = p.getCampo(1);
        if (!yo.equals(p.getCampo(0))) {
            cliente.enviar(Protocolo.armar(Protocolo.ERROR, accion, "Usuario invalido", amigo));
            return;
        }
        if (!chatDAO.sonAmigos(yo, amigo)) {
            cliente.enviar(Protocolo.armar(Protocolo.ERROR, accion, amigo + " no es tu amigo", amigo));
            return;
        }

        List<ChatDAO.MensajeGuardado> historial = chatDAO.obtenerHistorialYMarcarLeidos(yo, amigo);
        String[] datos = new String[1 + historial.size() * 3];
        datos[0] = amigo;
        int i = 1;
        for (ChatDAO.MensajeGuardado m : historial) {
            datos[i++] = m.emisor;
            datos[i++] = m.contenido;
            datos[i++] = m.fecha == null ? "" : m.fecha;
        }
        cliente.enviar(Protocolo.ok(accion, datos));
    }

    // =====================================================================
    //  AMIGO_LEIDO|usuario|amigo  (el chat estaba abierto cuando llego el mensaje)
    // =====================================================================

    private void manejarLeido(Peticion p, ManejadorCliente cliente) throws SQLException {
        final String accion = Protocolo.AMIGO_LEIDO;
        if (!validarPar(p, cliente, accion)) return;
        chatDAO.marcarLeidos(cliente.getUsuario(), p.getCampo(1));
        cliente.enviar(Protocolo.ok(accion, p.getCampo(1)));
    }

    // =====================================================================
    //  Listas
    // =====================================================================

    /** AMIGOS_LISTA|usuario -> OK|AMIGOS_LISTA|ana:1,beto:0 */
    private void manejarListarAmigos(Peticion p, ManejadorCliente cliente) throws SQLException {
        if (!validarSolo(p, cliente)) return;
        String yo = cliente.getUsuario();
        ClientesConectados conectados = cliente.getClientes();
        List<Usuario> lista = new ArrayList<>();
        for (String nombre : chatDAO.listarAmigos(yo)) {
            lista.add(new Usuario(nombre, conectados.estaConectado(nombre)));
        }
        cliente.enviar(Protocolo.ok(Protocolo.AMIGOS_LISTA, Protocolo.armarListaUsuarios(lista)));
    }

    /** AMISTAD_SOLICITUDES / AMISTAD_ENVIADAS -> OK|ACCION|ana|beto... */
    private void manejarListaSimple(Peticion p, ManejadorCliente cliente, List<String> nombres) {
        if (!validarSolo(p, cliente)) return;
        cliente.enviar(Protocolo.ok(p.getAccion(), nombres.toArray(new String[0])));
    }

    /** PENDIENTES_AMIGO|usuario -> OK|PENDIENTES_AMIGO|ana:2,beto:1 */
    private void manejarPendientes(Peticion p, ManejadorCliente cliente) throws SQLException {
        if (!validarSolo(p, cliente)) return;
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, Integer> e : chatDAO.contarPendientesPorAmigo(cliente.getUsuario()).entrySet()) {
            if (sb.length() > 0) sb.append(',');
            sb.append(e.getKey()).append(':').append(e.getValue());
        }
        cliente.enviar(Protocolo.ok(Protocolo.PENDIENTES_AMIGO, sb.toString()));
    }

    // =====================================================================
    //  Validaciones comunes
    // =====================================================================

    /** Peticiones ACCION|usuario : el usuario debe ser quien tiene la sesion. */
    private static boolean validarSolo(Peticion p, ManejadorCliente cliente) {
        if (!p.tieneCampos(1) || !p.getCampo(0).equals(cliente.getUsuario())) {
            cliente.enviar(Protocolo.error(p.getAccion(), "Usuario invalido"));
            return false;
        }
        return true;
    }

    /** Peticiones ACCION|usuario|otro : sesion propia y "otro" con nombre valido y distinto. */
    private static boolean validarPar(Peticion p, ManejadorCliente cliente, String accion) {
        if (!p.tieneCampos(2)) {
            cliente.enviar(Protocolo.error(accion, "Faltan datos"));
            return false;
        }
        if (!p.getCampo(0).equals(cliente.getUsuario())) {
            cliente.enviar(Protocolo.error(accion, "No puedes hacer esto en nombre de otro usuario"));
            return false;
        }
        String otro = p.getCampo(1);
        if (!Protocolo.esNombreValido(otro)) {
            cliente.enviar(Protocolo.error(accion, "El nombre de usuario no es valido"));
            return false;
        }
        if (otro.equals(cliente.getUsuario())) {
            cliente.enviar(Protocolo.error(accion, "No puedes hacer esto contigo mismo"));
            return false;
        }
        return true;
    }

    private static String campo(Peticion p, int i) {
        return i < p.cantidadCampos() ? p.getCampo(i) : "";
    }
}
