package com.chat.servidor;

import com.chat.common.Peticion;
import com.chat.common.Protocolo;
import com.chat.servidor.bd.GrupoDAO;
import com.chat.servidor.bd.UsuarioDAO;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * EQUIPO 3 - Grupos.
 *
 * Este archivo lo compartimos los del equipo 3. Cada quien llena SU seccion:
 *
 *   1. Creacion de grupos e invitaciones .... GRUPO_CREAR, GRUPO_RESPONDER,
 *                                             GRUPO_INVITACIONES                  (LISTO)
 *   2. Administracion de integrantes ........ GRUPO_INTEGRANTES, GRUPO_AGREGAR,
 *                                             GRUPO_SALIR                         (LISTO)
 *   3. Mensajeria grupal e historial ........ GRUPO_MENSAJE, GRUPO_HISTORIAL,
 *                                             GRUPO_LEIDO, GRUPO_PENDIENTES       (LISTO)
 *   4. Restricciones y eliminacion automatica  revisarMinimo(...),
 *                                             limpiarGruposIncompletos(...)       (LISTO)
 *
 * Comun para todos (ya funciona): GRUPO_LISTA, validaciones, avisarGrupo(...).
 *
 * Reglas del profe que se cumplen aqui:
 *  - Minimo 3 personas por grupo. Las invitaciones pendientes CUENTAN como personas.
 *  - Si alguien rechaza la invitacion o sale y el grupo queda con menos de 3,
 *    el sistema borra el grupo SIN pedir permiso; solo avisa.
 *  - Solo el que creo el grupo puede agregar personas (por invitacion).
 *  - Cualquier integrante puede salirse. Si el que sale es el creador (admin),
 *    el grupo se borra para todos.
 *  - Quien entra al grupo ve TODO el historial desde su creacion.
 *
 * Igual que ManejadorChats: el servidor valida todo aunque el cliente ya lo
 * haya validado y siempre usa cliente.getUsuario(), nunca el usuario que dice
 * la peticion.
 *
 * Para agregar una accion nueva: ponla en Protocolo (seccion Equipo 3), en
 * atiende(...), en el switch de manejar(...) y, si quieren, en
 * Despachador.describir(...) para que el log la explique bonito.
 */
public class ManejadorGrupos implements ManejadorAccion {

    private static final String ERROR_BD = "No se pudo acceder a la base de datos del servidor";

    /**
     * Las acciones que cambian integrantes (agregar, salir, responder, crear)
     * leen y luego escriben. Con este candado dos al mismo tiempo no pueden
     * dejar el grupo en un estado raro (por ejemplo, que dos salgan a la vez y
     * nadie lo borre). Usenlo tambien en GRUPO_CREAR y GRUPO_RESPONDER.
     */
    private static final Object CANDADO_GRUPOS = new Object();

    private final GrupoDAO grupoDAO;
    private final UsuarioDAO usuarioDAO;

    public ManejadorGrupos() {
        this(new GrupoDAO(), new UsuarioDAO());
    }

    /** Para pruebas: permite usar DAOs falsos. */
    public ManejadorGrupos(GrupoDAO grupoDAO, UsuarioDAO usuarioDAO) {
        this.grupoDAO = grupoDAO;
        this.usuarioDAO = usuarioDAO;
    }

    @Override
    public boolean atiende(String accion) {
        switch (accion) {
            // Comun
            case Protocolo.GRUPO_LISTA:
            // 1. Creacion e invitaciones
            case Protocolo.GRUPO_CREAR:
            case Protocolo.GRUPO_RESPONDER:
            case Protocolo.GRUPO_INVITACIONES:
            // 2. Administracion de integrantes
            case Protocolo.GRUPO_INTEGRANTES:
            case Protocolo.GRUPO_AGREGAR:
            case Protocolo.GRUPO_SALIR:
            // 3. Mensajeria e historial
            case Protocolo.GRUPO_MENSAJE:
            case Protocolo.GRUPO_HISTORIAL:
            case Protocolo.GRUPO_LEIDO:
            case Protocolo.GRUPO_PENDIENTES:
                return true;
            default:
                return false;
        }
    }

    @Override
    public void manejar(Peticion p, ManejadorCliente cliente) {
        try {
            switch (p.getAccion()) {
                // ---------- Comun ----------
                case Protocolo.GRUPO_LISTA:
                    manejarLista(p, cliente);
                    break;

                // ---------- 1. Creacion e invitaciones ----------
                case Protocolo.GRUPO_CREAR:
                    synchronized (CANDADO_GRUPOS) {
                        manejarCrear(p, cliente);
                    }
                    break;
                case Protocolo.GRUPO_RESPONDER:
                    synchronized (CANDADO_GRUPOS) {
                        manejarResponder(p, cliente);
                    }
                    break;
                case Protocolo.GRUPO_INVITACIONES:
                    manejarInvitaciones(p, cliente);
                    break;

                // ---------- 2. Administracion de integrantes ----------
                case Protocolo.GRUPO_INTEGRANTES:
                    manejarIntegrantes(p, cliente);
                    break;
                case Protocolo.GRUPO_AGREGAR:
                    synchronized (CANDADO_GRUPOS) {
                        manejarAgregar(p, cliente);
                    }
                    break;
                case Protocolo.GRUPO_SALIR:
                    synchronized (CANDADO_GRUPOS) {
                        manejarSalir(p, cliente);
                    }
                    break;

                // ---------- 3. Mensajeria e historial ----------
                case Protocolo.GRUPO_MENSAJE:
                    // Con candado: asi un mensaje no se cruza con la eliminacion del grupo
                    // (o se guarda antes de borrarlo, o recibe "El grupo ya no existe").
                    synchronized (CANDADO_GRUPOS) {
                        manejarMensaje(p, cliente);
                    }
                    break;
                case Protocolo.GRUPO_HISTORIAL:
                    manejarHistorial(p, cliente);
                    break;
                case Protocolo.GRUPO_LEIDO:
                    manejarLeido(p, cliente);
                    break;
                case Protocolo.GRUPO_PENDIENTES:
                    manejarPendientes(p, cliente);
                    break;

                default:
                    break;
            }
        } catch (SQLException e) {
            cliente.getLog().registrar("Error de base de datos en " + p.getAccion() + ": " + e.getMessage());
            error(cliente, p.getAccion(), ERROR_BD, campo(p, 1));
        }
    }

    // =====================================================================
    //  COMUN: GRUPO_LISTA|usuario -> OK|GRUPO_LISTA|id|nombre|rol|id|nombre|rol...
    // =====================================================================

    private void manejarLista(Peticion p, ManejadorCliente cliente) throws SQLException {
        if (!p.tieneCampos(1) || !p.getCampo(0).equals(cliente.getUsuario())) {
            error(cliente, p.getAccion(), "Usuario invalido", "");
            return;
        }
        List<GrupoDAO.GrupoInfo> grupos = grupoDAO.listarGruposDe(cliente.getUsuario());
        String[] datos = new String[grupos.size() * 3];
        int i = 0;
        for (GrupoDAO.GrupoInfo g : grupos) {
            datos[i++] = String.valueOf(g.id);
            datos[i++] = g.nombre;
            datos[i++] = g.rol;
        }
        cliente.enviar(Protocolo.ok(Protocolo.GRUPO_LISTA, datos));
    }

    // =====================================================================
    //  1. CREACION DE GRUPOS E INVITACIONES
    // =====================================================================

    /**
     * GRUPO_CREAR|usuario|nombre|ana,beto  -> OK|GRUPO_CREAR|id|nombre
     *
     * Regla del profe: minimo 3 personas y las invitaciones CUENTAN como persona,
     * asi que el creador + 2 invitados ya forman el grupo. El creador queda como
     * ADMIN (integrante) y cada invitado como PENDIENTE hasta que responda.
     */
    private void manejarCrear(Peticion p, ManejadorCliente cliente) throws SQLException {
        final String accion = Protocolo.GRUPO_CREAR;
        if (!p.tieneCampos(3)) {
            error(cliente, accion, "Faltan datos para crear el grupo", "");
            return;
        }
        String yo = cliente.getUsuario();
        if (!p.getCampo(0).equals(yo)) {
            error(cliente, accion, "No puedes hacer esto en nombre de otro usuario", "");
            return;
        }
        String nombre = p.getCampo(1).trim();
        if (nombre.isEmpty()) {
            error(cliente, accion, "Escribe un nombre para el grupo", "");
            return;
        }
        if (nombre.length() > GrupoDAO.MAX_NOMBRE) {
            error(cliente, accion, "El nombre del grupo puede tener maximo "
                    + GrupoDAO.MAX_NOMBRE + " caracteres", "");
            return;
        }

        // Invitados: sin repetir y sin contarme a mi
        List<String> invitados = new ArrayList<>();
        for (String trozo : p.getCampo(2).split(",")) {
            String invitado = trozo.trim();
            if (invitado.isEmpty() || invitados.contains(invitado)) continue;
            if (invitado.equals(yo)) {
                error(cliente, accion, "No puedes invitarte a ti mismo", "");
                return;
            }
            if (!Protocolo.esNombreValido(invitado)) {
                error(cliente, accion, "El nombre de usuario " + invitado + " no es valido", "");
                return;
            }
            if (!usuarioDAO.existe(invitado)) {
                error(cliente, accion, "El usuario " + invitado + " no existe", "");
                return;
            }
            invitados.add(invitado);
        }
        int minimoInvitados = Protocolo.MIN_INTEGRANTES_GRUPO - 1;
        if (invitados.size() < minimoInvitados) {
            error(cliente, accion, "Un grupo necesita minimo " + Protocolo.MIN_INTEGRANTES_GRUPO
                    + " personas: tu y al menos " + minimoInvitados + " invitados", "");
            return;
        }

        int id = grupoDAO.crearGrupo(nombre, yo, invitados);
        cliente.getLog().registrar(yo + " creo el grupo \"" + nombre + "\" (id " + id
                + ") e invito a: " + String.join(", ", invitados));
        cliente.enviar(Protocolo.ok(accion, String.valueOf(id), nombre));

        // A cada invitado conectado le llega su invitacion en vivo; los
        // desconectados la ven al entrar (GRUPO_INVITACIONES).
        for (String invitado : invitados) {
            cliente.getClientes().enviarA(invitado,
                    Protocolo.evento(Protocolo.GRUPO_INVITACION, String.valueOf(id), nombre, yo));
        }
    }

    /**
     * GRUPO_RESPONDER|usuario|id|ACEPTA o RECHAZA
     *   -> OK|GRUPO_RESPONDER|id|nombre|decision|1 (se elimino) o 0 (sigue)
     *
     * ACEPTA: pasa a integrante y vera TODO el historial desde la creacion.
     * RECHAZA: se borra su invitacion; si el grupo queda con menos de 3
     * personas (contando pendientes) se elimina solo y se avisa a todos.
     */
    private void manejarResponder(Peticion p, ManejadorCliente cliente) throws SQLException {
        final String accion = Protocolo.GRUPO_RESPONDER;
        Integer id = validarGrupo(p, cliente, accion, 3);
        if (id == null) return;
        String yo = cliente.getUsuario();
        String decision = p.getCampo(2).trim();

        if (!Protocolo.ACEPTA.equals(decision) && !Protocolo.RECHAZA.equals(decision)) {
            error(cliente, accion, "La respuesta debe ser ACEPTA o RECHAZA", id);
            return;
        }
        if (!grupoDAO.tieneInvitacion(id, yo)) {
            error(cliente, accion, grupoDAO.esIntegrante(id, yo)
                    ? "Ya eres integrante de este grupo"
                    : "No tienes una invitacion pendiente a este grupo", id);
            return;
        }
        String nombre = grupoDAO.nombreGrupo(id);

        if (Protocolo.ACEPTA.equals(decision)) {
            grupoDAO.aceptarInvitacion(id, yo);
            cliente.getLog().registrar(yo + " acepto la invitacion al grupo \"" + nombre + "\" (id " + id + ")");
            cliente.enviar(Protocolo.ok(accion, String.valueOf(id), nombre, decision, "0"));
            avisarGrupo(id, Protocolo.evento(Protocolo.GRUPO_INTEGRANTE, String.valueOf(id), yo,
                    Protocolo.ENTRO), yo, cliente.getClientes());
            return;
        }

        grupoDAO.borrarInvitacion(id, yo);
        cliente.getLog().registrar(yo + " rechazo la invitacion al grupo \"" + nombre + "\" (id " + id + ")");
        boolean eliminado = revisarMinimo(id, nombre, yo + " rechazo la invitacion", cliente);
        cliente.enviar(Protocolo.ok(accion, String.valueOf(id), nombre, decision, eliminado ? "1" : "0"));
        if (!eliminado) {
            avisarGrupo(id, Protocolo.evento(Protocolo.GRUPO_INTEGRANTE, String.valueOf(id), yo,
                    Protocolo.RECHAZO), yo, cliente.getClientes());
        }
    }

    /** GRUPO_INVITACIONES|usuario -> OK|GRUPO_INVITACIONES|id|nombre|invitadoPor|... */
    private void manejarInvitaciones(Peticion p, ManejadorCliente cliente) throws SQLException {
        if (!p.tieneCampos(1) || !p.getCampo(0).equals(cliente.getUsuario())) {
            error(cliente, p.getAccion(), "Usuario invalido", "");
            return;
        }
        List<GrupoDAO.Invitacion> lista = grupoDAO.listarInvitaciones(cliente.getUsuario());
        String[] datos = new String[lista.size() * 3];
        int i = 0;
        for (GrupoDAO.Invitacion inv : lista) {
            datos[i++] = String.valueOf(inv.grupoId);
            datos[i++] = inv.nombreGrupo;
            datos[i++] = inv.invitadoPor == null ? "" : inv.invitadoPor;
        }
        cliente.enviar(Protocolo.ok(Protocolo.GRUPO_INVITACIONES, datos));
    }

    // =====================================================================
    //  2. ADMINISTRACION DE INTEGRANTES
    // =====================================================================

    /**
     * GRUPO_INTEGRANTES|usuario|id
     *   -> OK|GRUPO_INTEGRANTES|id|nombre|ana:ADMIN:1,beto:MIEMBRO:0|carla:1,dani:0
     * Solo un integrante del grupo puede ver quienes estan.
     */
    private void manejarIntegrantes(Peticion p, ManejadorCliente cliente) throws SQLException {
        final String accion = Protocolo.GRUPO_INTEGRANTES;
        Integer id = validarGrupo(p, cliente, accion, 2);
        if (id == null) return;
        String yo = cliente.getUsuario();

        if (!grupoDAO.esIntegrante(id, yo)) {
            error(cliente, accion, "No eres integrante de este grupo", id);
            return;
        }

        ClientesConectados conectados = cliente.getClientes();
        StringBuilder integrantes = new StringBuilder();
        for (Map.Entry<String, String> e : grupoDAO.listarIntegrantes(id).entrySet()) {
            if (integrantes.length() > 0) integrantes.append(',');
            integrantes.append(e.getKey()).append(':').append(e.getValue()).append(':')
                    .append(conectados.estaConectado(e.getKey()) ? Protocolo.CONECTADO : Protocolo.DESCONECTADO);
        }
        StringBuilder pendientes = new StringBuilder();
        for (String invitado : grupoDAO.listarInvitadosPendientes(id)) {
            if (pendientes.length() > 0) pendientes.append(',');
            pendientes.append(invitado).append(':')
                    .append(conectados.estaConectado(invitado) ? Protocolo.CONECTADO : Protocolo.DESCONECTADO);
        }
        cliente.enviar(Protocolo.ok(accion, String.valueOf(id), grupoDAO.nombreGrupo(id),
                integrantes.toString(), pendientes.toString()));
    }

    /**
     * GRUPO_AGREGAR|usuario|id|invitado  -> OK|GRUPO_AGREGAR|id|invitado
     *
     * Regla del profe: solo el que creo el grupo agrega gente. Se agrega por
     * INVITACION: el invitado queda PENDIENTE (y ya cuenta para el minimo de 3).
     * Cuando acepte (GRUPO_RESPONDER) vera todo el historial desde la creacion.
     */
    private void manejarAgregar(Peticion p, ManejadorCliente cliente) throws SQLException {
        final String accion = Protocolo.GRUPO_AGREGAR;
        Integer id = validarGrupo(p, cliente, accion, 3);
        if (id == null) return;
        String yo = cliente.getUsuario();
        String invitado = p.getCampo(2);

        if (!Protocolo.esNombreValido(invitado)) {
            error(cliente, accion, "El nombre de usuario no es valido", id);
            return;
        }
        if (invitado.equals(yo)) {
            error(cliente, accion, "No puedes agregarte a ti mismo", id);
            return;
        }
        if (!grupoDAO.esIntegrante(id, yo)) {
            error(cliente, accion, "No eres integrante de este grupo", id);
            return;
        }
        if (!grupoDAO.esAdmin(id, yo)) {
            error(cliente, accion, "Solo el creador del grupo puede agregar integrantes", id);
            return;
        }
        if (!usuarioDAO.existe(invitado)) {
            error(cliente, accion, "El usuario " + invitado + " no existe", id);
            return;
        }
        if (grupoDAO.esIntegrante(id, invitado)) {
            error(cliente, accion, invitado + " ya es integrante del grupo", id);
            return;
        }
        if (!grupoDAO.invitar(id, invitado, yo)) {
            // INSERT IGNORE no hizo nada: ya tenia una invitacion pendiente
            error(cliente, accion, invitado + " ya tiene una invitacion pendiente a este grupo", id);
            return;
        }

        String nombre = grupoDAO.nombreGrupo(id);
        cliente.getLog().registrar(yo + " invito a " + invitado + " al grupo \"" + nombre + "\" (id " + id + ")");
        cliente.enviar(Protocolo.ok(accion, String.valueOf(id), invitado));

        // Al invitado (si esta conectado) le llega su invitacion en vivo.
        cliente.getClientes().enviarA(invitado,
                Protocolo.evento(Protocolo.GRUPO_INVITACION, String.valueOf(id), nombre, yo));
        // A los demas integrantes, para que su lista de integrantes se actualice.
        avisarGrupo(id, Protocolo.evento(Protocolo.GRUPO_INTEGRANTE, String.valueOf(id), invitado,
                Protocolo.INVITADO), yo, cliente.getClientes());
    }

    /**
     * GRUPO_SALIR|usuario|id  -> OK|GRUPO_SALIR|id|nombre|1 (se elimino) o 0 (sigue)
     *
     * Cualquier integrante puede salir. El grupo se borra solo y se avisa a todos si:
     *  - el que sale es el creador (admin), o
     *  - el grupo queda con menos de 3 personas (contando invitaciones pendientes).
     */
    private void manejarSalir(Peticion p, ManejadorCliente cliente) throws SQLException {
        final String accion = Protocolo.GRUPO_SALIR;
        Integer id = validarGrupo(p, cliente, accion, 2);
        if (id == null) return;
        String yo = cliente.getUsuario();

        String nombre = grupoDAO.nombreGrupo(id);
        boolean eraAdmin = grupoDAO.esAdmin(id, yo);
        if (!grupoDAO.quitarIntegrante(id, yo)) {
            error(cliente, accion, "No eres integrante de este grupo", id);
            return;
        }
        cliente.getLog().registrar(yo + " salio del grupo \"" + nombre + "\" (id " + id + ")");

        boolean eliminado;
        if (eraAdmin) {
            // Regla: si el admin (creador) sale, el grupo se borra.
            eliminarYAvisar(id, nombre, yo + ", el creador del grupo, salio. Sin su creador el grupo se elimino.",
                    cliente);
            eliminado = true;
        } else {
            eliminado = revisarMinimo(id, nombre, yo + " salio del grupo", cliente);
        }
        cliente.enviar(Protocolo.ok(accion, String.valueOf(id), nombre, eliminado ? "1" : "0"));

        if (!eliminado) {
            avisarGrupo(id, Protocolo.evento(Protocolo.GRUPO_INTEGRANTE, String.valueOf(id), yo,
                    Protocolo.SALIO), yo, cliente.getClientes());
        }
    }

    // =====================================================================
    //  3. MENSAJERIA GRUPAL E HISTORIAL
    // =====================================================================

    private void manejarMensaje(Peticion p, ManejadorCliente cliente) throws SQLException {
        final String accion = Protocolo.GRUPO_MENSAJE;
        Integer id = validarGrupo(p, cliente, accion, 3);
        if (id == null) return;
        String yo = cliente.getUsuario();
        String texto = p.getCampo(2);

        if (!grupoDAO.esIntegrante(id, yo)) {
            error(cliente, accion, grupoDAO.tieneInvitacion(id, yo)
                    ? "Primero acepta la invitacion para escribir en este grupo"
                    : "No eres integrante de este grupo", id);
            return;
        }
        if (texto.trim().isEmpty()) {
            error(cliente, accion, "El mensaje no puede estar vacio", id);
            return;
        }
        if (texto.length() > Protocolo.MAX_MENSAJE) {
            error(cliente, accion, "El mensaje es demasiado largo (maximo "
                    + Protocolo.MAX_MENSAJE + " caracteres)", id);
            return;
        }

        grupoDAO.guardarMensaje(id, yo, texto);
        String paquete = Protocolo.armar(Protocolo.GRUPO_MENSAJE, yo, String.valueOf(id), texto);
        List<String> enVivo = new ArrayList<>();
        List<String> pendientes = new ArrayList<>();
        ClientesConectados conectados = cliente.getClientes();
        for (String integrante : grupoDAO.listarIntegrantes(id).keySet()) {
            if (integrante.equals(yo)) continue;
            if (conectados.enviarA(integrante, paquete)) {
                enVivo.add(integrante);
            } else {
                pendientes.add(integrante);
            }
        }
        cliente.getLog().registrar("Guarde mensaje de GRUPO \"" + grupoDAO.nombreGrupo(id) + "\" (id " + id
                + ") de " + yo + ": " + texto
                + " | entregado a: " + (enVivo.isEmpty() ? "nadie" : String.join(", ", enVivo))
                + (pendientes.isEmpty() ? "" : " | pendiente para: " + String.join(", ", pendientes)));
        cliente.enviar(Protocolo.ok(accion, String.valueOf(id), texto));
    }

    private void manejarHistorial(Peticion p, ManejadorCliente cliente) throws SQLException {
        final String accion = Protocolo.GRUPO_HISTORIAL;
        Integer id = validarGrupo(p, cliente, accion, 2);
        if (id == null) return;
        String yo = cliente.getUsuario();

        if (!grupoDAO.esIntegrante(id, yo)) {
            error(cliente, accion, "No eres integrante de este grupo", id);
            return;
        }
        List<GrupoDAO.MensajeGrupo> historial = grupoDAO.historial(id);
        grupoDAO.marcarLeido(id, yo);

        String[] datos = new String[1 + historial.size() * 3];
        datos[0] = String.valueOf(id);
        int i = 1;
        for (GrupoDAO.MensajeGrupo m : historial) {
            datos[i++] = m.emisor;
            datos[i++] = m.contenido;
            datos[i++] = m.fecha == null ? "" : m.fecha;
        }
        cliente.enviar(Protocolo.ok(accion, datos));
    }

    /** GRUPO_LEIDO|usuario|id -> OK|GRUPO_LEIDO|id */
    private void manejarLeido(Peticion p, ManejadorCliente cliente) throws SQLException {
        final String accion = Protocolo.GRUPO_LEIDO;
        Integer id = validarGrupo(p, cliente, accion, 2);
        if (id == null) return;
        if (!grupoDAO.marcarLeido(id, cliente.getUsuario())) {
            error(cliente, accion, "No eres integrante de este grupo", id);
            return;
        }
        cliente.enviar(Protocolo.ok(accion, String.valueOf(id)));
    }

    /** GRUPO_PENDIENTES|usuario -> OK|GRUPO_PENDIENTES|id:n,id:n  (sin leer, sin contar los mios) */
    private void manejarPendientes(Peticion p, ManejadorCliente cliente) throws SQLException {
        final String accion = Protocolo.GRUPO_PENDIENTES;
        if (!p.tieneCampos(1) || !p.getCampo(0).equals(cliente.getUsuario())) {
            error(cliente, accion, "Usuario invalido", "");
            return;
        }
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<Integer, Integer> e : grupoDAO.pendientesPorGrupo(cliente.getUsuario()).entrySet()) {
            if (sb.length() > 0) sb.append(',');
            sb.append(e.getKey()).append(':').append(e.getValue());
        }
        cliente.enviar(Protocolo.ok(accion, sb.toString()));
    }

    // =====================================================================
    //  4. RESTRICCIONES Y ELIMINACION AUTOMATICA
    // =====================================================================

    /**
     * Regla del profe: si el grupo tiene menos de 3 personas (integrantes +
     * invitaciones pendientes), el sistema lo borra SIN pedir permiso y solo avisa.
     *
     * Llamenlo DESPUES de quitar a alguien (salir, rechazar invitacion...).
     * Avisa con EVENTO|GRUPO_ELIMINADO|id|nombre|motivo a todos los que quedaban
     * (integrantes e invitados), menos al que provoco la accion: a ese se le
     * dice en su OK.
     *
     * @return true si el grupo se elimino
     */
    boolean revisarMinimo(int id, String nombre, String causa, ManejadorCliente cliente) throws SQLException {
        List<String> afectados = new ArrayList<>(grupoDAO.listarIntegrantes(id).keySet());
        afectados.addAll(grupoDAO.listarInvitadosPendientes(id));

        if (afectados.size() >= Protocolo.MIN_INTEGRANTES_GRUPO) {
            return false;
        }
        eliminarYAvisar(id, nombre, causa + " y el grupo quedo con " + afectados.size()
                + (afectados.size() == 1 ? " persona" : " personas") + ". Un grupo necesita minimo "
                + Protocolo.MIN_INTEGRANTES_GRUPO + ", asi que se elimino.", cliente);
        return true;
    }

    /**
     * Borra el grupo y avisa con EVENTO|GRUPO_ELIMINADO|id|nombre|motivo a todos los
     * que quedaban (integrantes e invitados), menos al que provoco la accion.
     */
    void eliminarYAvisar(int id, String nombre, String motivo, ManejadorCliente cliente) throws SQLException {
        List<String> afectados = new ArrayList<>(grupoDAO.listarIntegrantes(id).keySet());
        afectados.addAll(grupoDAO.listarInvitadosPendientes(id));

        grupoDAO.eliminarGrupo(id); // ON DELETE CASCADE borra integrantes, invitaciones y mensajes
        cliente.getLog().registrar("Elimine automaticamente el grupo \"" + nombre + "\" (id " + id + "): " + motivo);

        String aviso = Protocolo.evento(Protocolo.GRUPO_ELIMINADO, String.valueOf(id), nombre, motivo);
        for (String u : afectados) {
            if (!u.equals(cliente.getUsuario())) {
                cliente.getClientes().enviarA(u, aviso);
            }
        }
    }

    public int limpiarGruposIncompletos(RegistroLog log) {
        int eliminados = 0;
        try {
            synchronized (CANDADO_GRUPOS) {
                for (int id : grupoDAO.gruposConMenosDe(Protocolo.MIN_INTEGRANTES_GRUPO)) {
                    String nombre = grupoDAO.nombreGrupo(id);
                    if (grupoDAO.eliminarGrupo(id)) {
                        eliminados++;
                        log.registrar("Elimine automaticamente el grupo \"" + nombre + "\" (id " + id
                                + ") al arrancar: tenia menos de " + Protocolo.MIN_INTEGRANTES_GRUPO + " personas.");
                    }
                }
            }
        } catch (SQLException e) {
            log.registrar("No se pudieron revisar los grupos incompletos: " + e.getMessage());
        }
        return eliminados;
    }

    // =====================================================================
    //  Auxiliares (para todo el equipo 3)
    // =====================================================================

    /**
     * Manda una cadena a todos los INTEGRANTES conectados del grupo, menos a
     * "excepto" (puede ser null). Los invitados pendientes no la reciben.
     */
    void avisarGrupo(int id, String cadena, String excepto, ClientesConectados conectados) throws SQLException {
        for (String integrante : grupoDAO.listarIntegrantes(id).keySet()) {
            if (!integrante.equals(excepto)) {
                conectados.enviarA(integrante, cadena);
            }
        }
    }

    /**
     * Revisa lo comun de ACCION|usuario|id|... :
     *  - trae al menos "minimoCampos" campos
     *  - el usuario es quien tiene la sesion
     *  - el id es un numero y el grupo existe
     * Si algo falla responde el ERROR y devuelve null.
     */
    private Integer validarGrupo(Peticion p, ManejadorCliente cliente, String accion, int minimoCampos)
            throws SQLException {
        if (!p.tieneCampos(minimoCampos)) {
            error(cliente, accion, "Faltan datos", campo(p, 1));
            return null;
        }
        if (!p.getCampo(0).equals(cliente.getUsuario())) {
            error(cliente, accion, "No puedes hacer esto en nombre de otro usuario", campo(p, 1));
            return null;
        }
        int id;
        try {
            id = Integer.parseInt(p.getCampo(1).trim());
        } catch (NumberFormatException e) {
            error(cliente, accion, "El id del grupo no es valido", p.getCampo(1));
            return null;
        }
        if (!grupoDAO.existeGrupo(id)) {
            error(cliente, accion, "El grupo ya no existe", id);
            return null;
        }
        return id;
    }

    /** ERROR|ACCION|motivo|id  (con el id el cliente sabe que ventana avisar) */
    private static void error(ManejadorCliente cliente, String accion, String motivo, Object id) {
        cliente.enviar(Protocolo.armar(Protocolo.ERROR, accion, motivo, id == null ? "" : String.valueOf(id)));
    }

    private static String campo(Peticion p, int i) {
        return i < p.cantidadCampos() ? p.getCampo(i) : "";
    }
}
