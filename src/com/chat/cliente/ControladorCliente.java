package com.chat.cliente;

import com.chat.common.Peticion;
import com.chat.common.Protocolo;
import com.chat.common.Usuario;
import java.io.IOException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.swing.SwingUtilities;

/**
 * Controlador compartido del cliente: mantiene UNA sola ConexionServidor,
 * guarda las listas de usuarios, amigos, solicitudes y chats temporales, y
 * reenvia cada respuesta/evento a la ventana activa en el hilo de Swing.
 *
 * EQUIPO 2:
 *  - Los chats TEMPORALES solo viven aqui, en memoria. Se borran cuando el otro
 *    usuario sale (EVENTO|ESTADO|x|0) o cuando yo cierro sesion.
 *  - Los chats de AMIGOS se piden al servidor (HISTORIAL_AMIGO) cada vez que se
 *    abren, porque viven en la base de datos.
 */
public class ControladorCliente implements ConexionServidor.Escucha {

    /** Interfaz que implementan las pantallas para recibir avisos del servidor. */
    public interface ObservadorVista {
        default void alLoginExitoso(String usuario) {}
        default void alErrorLogin(String motivo, int intentosRestantes) {}
        default void alRegistroExitoso(String usuario) {}
        default void alErrorRegistro(String motivo) {}
        default void alPreguntaRecuperacion(String pregunta) {}
        default void alContrasenaRecuperada(String contrasena) {}
        default void alErrorRecuperacion(String motivo) {}
        default void alActualizarListas() {}
        default void alNotificacion(String titulo, String mensaje, boolean esError) {}
        /** Se perdio la conexion con el servidor estando dentro del sistema. */
        default void alSesionPerdida(String motivo) {
            alNotificacion("Conexion perdida", motivo, true);
        }
    }

    /** Interfaz para que una ventana de chat reciba mensajes y cambios en vivo. */
    public interface ObservadorChat {
        void alAgregarLinea(String linea);
        void alCambiarEstado(boolean enLinea);
        void alChatTemporalCerrado(String motivo);
        void alAmistadEliminada(String motivo);
        void alErrorMensaje(String motivo);
        void alCargarHistorial(List<String> lineas);
        /** Cerre sesion o se cayo el servidor: la ventana debe cerrarse. motivo puede ser null. */
        default void alSesionTerminada(String motivo) {}
        /** Ya habia una ventana de este chat: se trae al frente en lugar de abrir otra. */
        default void alTraerAlFrente() {}
    }

    // =====================================================================
    //  EQUIPO 3 - Grupos
    // =====================================================================

    /** Un grupo en el que soy integrante (de GRUPO_LISTA). */
    public record GrupoResumen(int id, String nombre, String rol) {
        public boolean soyAdmin() { return "ADMIN".equals(rol); }
    }

    /** Una invitacion pendiente a un grupo (de GRUPO_INVITACIONES o EVENTO|GRUPO_INVITACION). */
    public record InvitacionGrupo(int id, String nombre, String invitadoPor) {
    }

    /** Un integrante aceptado de un grupo (de GRUPO_INTEGRANTES). */
    public record Integrante(String nombre, String rol, boolean conectado) {
        public boolean esAdmin() { return "ADMIN".equals(rol); }
    }

    /** Para la ventana de Integrantes de UN grupo. */
    public interface ObservadorIntegrantes {
        /** Llego la lista actualizada de integrantes e invitados pendientes. */
        void alCargarIntegrantes(String nombreGrupo, List<Integrante> integrantes, List<Usuario> pendientes);
        /** El servidor rechazo algo (agregar, salir...). La ventana sigue abierta. */
        void alErrorGrupo(String motivo);
        /** Ya no estoy en el grupo (sali, se elimino o cerre sesion): la ventana debe cerrarse. */
        void alCerrarGrupo(String motivo);
        default void alTraerAlFrente() {}
    }

    /** Para la ventana de chat de UN grupo (mensajeria grupal e historial). */
    public interface ObservadorChatGrupo {
        /** Llego un mensaje nuevo (mio confirmado o de otro integrante). */
        void alAgregarLinea(String linea);
        /** Llego el historial completo del grupo. */
        void alCargarHistorial(List<String> lineas);
        /** El servidor no acepto el mensaje. La ventana sigue abierta. */
        void alErrorMensaje(String motivo);
        /** Ya no estoy en el grupo (sali, se elimino o cerre sesion): cerrar. motivo puede ser null. */
        void alCerrarGrupo(String motivo);
        default void alTraerAlFrente() {}
    }

    private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("dd/MM HH:mm");

    private static final ControladorCliente INSTANCIA = new ControladorCliente();

    public static ControladorCliente getInstancia() {
        return INSTANCIA;
    }

    private final ConexionServidor conexion = new ConexionServidor();
    private String host = "localhost";
    private int puerto = 5000;

    private String usuarioActual;
    private ObservadorVista observadorVista;
    private boolean avisoInicialMostrado;

    private final List<Usuario> todosUsuarios = new ArrayList<>();
    private final List<Usuario> amigos = new ArrayList<>();
    private final List<String> solicitudesRecibidas = new ArrayList<>();
    private final List<String> solicitudesEnviadas = new ArrayList<>();
    private final Map<String, Integer> pendientesPorAmigo = new LinkedHashMap<>();
    private final Map<String, Integer> noLeidosTemporal = new HashMap<>();

    // Solo vive en memoria mientras dure la sesion y ambos sigan conectados
    private final Map<String, List<String>> chatsTemporales = new HashMap<>();
    private final Map<String, ObservadorChat> chatsAbiertos = new HashMap<>();

    // Equipo 3
    private final List<GrupoResumen> grupos = new ArrayList<>();
    private final Map<Integer, ObservadorIntegrantes> ventanasIntegrantes = new HashMap<>();
    private final Map<Integer, ObservadorChatGrupo> chatsGrupo = new HashMap<>();
    private final Map<Integer, Integer> pendientesPorGrupo = new LinkedHashMap<>();
    private final List<InvitacionGrupo> invitacionesGrupo = new ArrayList<>();
    private boolean avisoGruposMostrado;

    private ControladorCliente() {
        conexion.setEscucha(this);
    }

    public String getHost() {
        return host;
    }

    public int getPuerto() {
        return puerto;
    }

    public void setServidor(String host, int puerto) {
        if (host != null && !host.trim().isEmpty()) {
            this.host = host.trim();
        }
        if (puerto > 0) {
            this.puerto = puerto;
        }
    }

    public String getUsuarioActual() {
        return usuarioActual;
    }

    public void setObservadorVista(ObservadorVista observador) {
        this.observadorVista = observador;
    }

    // =====================================================================
    //  Ventanas de chat abiertas
    // =====================================================================

    public synchronized void registrarChat(String tipo, String otroUsuario, ObservadorChat chat) {
        chatsAbiertos.put(claveChat(tipo, otroUsuario), chat);
        if (Protocolo.TEMPORAL.equals(tipo)) {
            noLeidosTemporal.remove(otroUsuario);
        }
    }

    /** Solo lo quita si sigue siendo esa misma ventana. */
    public synchronized void quitarChat(String tipo, String otroUsuario, ObservadorChat chat) {
        chatsAbiertos.remove(claveChat(tipo, otroUsuario), chat);
    }

    /** La ventana de ese chat si ya esta abierta, o null. */
    public synchronized ObservadorChat getChatAbierto(String tipo, String otroUsuario) {
        return chatsAbiertos.get(claveChat(tipo, otroUsuario));
    }

    private static String claveChat(String tipo, String usuario) {
        return tipo + ":" + usuario;
    }

    // =====================================================================
    //  Conexion
    // =====================================================================

    public void asegurarConexion() throws IOException {
        if (!conexion.estaConectado()) {
            conexion.setEscucha(this);
            conexion.conectar(host, puerto);
        }
    }

    public boolean estaConectado() {
        return conexion.estaConectado();
    }

    /**
     * Envia sin tronar la interfaz: si no hay conexion avisa al usuario y
     * devuelve false en lugar de lanzar una excepcion.
     */
    private boolean enviarSeguro(String accion, String... campos) {
        try {
            conexion.enviar(accion, campos);
            return true;
        } catch (RuntimeException e) {
            if (observadorVista != null) {
                observadorVista.alNotificacion("Sin conexion",
                        "No hay conexion con el servidor. Vuelve a iniciar sesion.", true);
            }
            return false;
        }
    }

    // =====================================================================
    //  Acciones hacia el servidor - Equipo 1
    // =====================================================================

    public void login(String usuario, String contrasena) throws IOException {
        asegurarConexion();
        conexion.enviar(Protocolo.LOGIN, usuario, contrasena);
    }

    public void registrar(String usuario, String contrasena, String correo,
                          String pregunta, String respuesta) throws IOException {
        asegurarConexion();
        conexion.enviar(Protocolo.REGISTRO, usuario, contrasena, correo, pregunta, respuesta);
    }

    public void pedirPreguntaRecuperacion(String usuario) throws IOException {
        asegurarConexion();
        conexion.enviar(Protocolo.RECUPERAR, usuario);
    }

    public void validarRespuestaRecuperacion(String usuario, String respuesta) throws IOException {
        asegurarConexion();
        conexion.enviar(Protocolo.RECUPERAR, usuario, respuesta);
    }

    public void pedirListasIniciales() {
        String yo = usuarioActual;
        if (yo == null || !conexion.estaConectado()) {
            return;
        }
        enviarSeguro(Protocolo.USUARIOS, yo);
        enviarSeguro(Protocolo.AMIGOS_LISTA, yo);
        enviarSeguro(Protocolo.AMISTAD_SOLICITUDES, yo);
        enviarSeguro(Protocolo.AMISTAD_ENVIADAS, yo);
        enviarSeguro(Protocolo.PENDIENTES_AMIGO, yo);
        enviarSeguro(Protocolo.GRUPO_LISTA, yo);   // equipo 3
        enviarSeguro(Protocolo.GRUPO_PENDIENTES, yo);   // equipo 3
        enviarSeguro(Protocolo.GRUPO_INVITACIONES, yo); // equipo 3
    }

    // =====================================================================
    //  Acciones hacia el servidor - Equipo 2
    // =====================================================================

    /** Devuelve false si no se pudo mandar (sin sesion o sin conexion). */
    public boolean enviarMensaje(String destino, String tipo, String texto) {
        if (usuarioActual == null) return false;
        return enviarSeguro(Protocolo.MENSAJE, usuarioActual, destino, tipo, texto);
    }

    public void solicitarAmistad(String destino) {
        if (usuarioActual == null) return;
        enviarSeguro(Protocolo.AMISTAD_SOLICITAR, usuarioActual, destino);
    }

    public void responderAmistad(String solicitante, boolean aceptar) {
        if (usuarioActual == null) return;
        enviarSeguro(Protocolo.AMISTAD_RESPONDER, usuarioActual, solicitante,
                aceptar ? Protocolo.ACEPTA : Protocolo.RECHAZA);
    }

    public void cancelarSolicitud(String destino) {
        if (usuarioActual == null) return;
        enviarSeguro(Protocolo.AMISTAD_CANCELAR, usuarioActual, destino);
    }

    public void eliminarAmistad(String amigo) {
        if (usuarioActual == null) return;
        enviarSeguro(Protocolo.AMISTAD_ELIMINAR, usuarioActual, amigo);
    }

    public void pedirHistorialAmigo(String amigo) {
        if (usuarioActual == null) return;
        enviarSeguro(Protocolo.HISTORIAL_AMIGO, usuarioActual, amigo);
    }

    private void refrescarAmistades() {
        String yo = usuarioActual;
        if (yo == null || !conexion.estaConectado()) return;
        enviarSeguro(Protocolo.AMIGOS_LISTA, yo);
        enviarSeguro(Protocolo.AMISTAD_SOLICITUDES, yo);
        enviarSeguro(Protocolo.AMISTAD_ENVIADAS, yo);
    }

    // =====================================================================
    //  Acciones hacia el servidor - Equipo 3 (administracion de integrantes)
    // =====================================================================

    public void pedirGrupos() {
        if (usuarioActual == null) return;
        enviarSeguro(Protocolo.GRUPO_LISTA, usuarioActual);
    }

    /** Crea un grupo: yo + los invitados (minimo 2 para llegar a 3 personas). */
    public void crearGrupo(String nombre, List<String> invitados) {
        if (usuarioActual == null) return;
        enviarSeguro(Protocolo.GRUPO_CREAR, usuarioActual, nombre, String.join(",", invitados));
    }

    public void responderInvitacionGrupo(int grupoId, boolean aceptar) {
        if (usuarioActual == null) return;
        enviarSeguro(Protocolo.GRUPO_RESPONDER, usuarioActual, String.valueOf(grupoId),
                aceptar ? Protocolo.ACEPTA : Protocolo.RECHAZA);
    }

    public void pedirInvitacionesGrupo() {
        if (usuarioActual == null) return;
        enviarSeguro(Protocolo.GRUPO_INVITACIONES, usuarioActual);
    }

    public synchronized List<InvitacionGrupo> getInvitacionesGrupo() {
        return new ArrayList<>(invitacionesGrupo);
    }

    public synchronized boolean hayInvitacionGrupo(int grupoId) {
        for (InvitacionGrupo inv : invitacionesGrupo) if (inv.id() == grupoId) return true;
        return false;
    }

    public void pedirIntegrantes(int grupoId) {
        if (usuarioActual == null) return;
        enviarSeguro(Protocolo.GRUPO_INTEGRANTES, usuarioActual, String.valueOf(grupoId));
    }

    /** Solo el creador puede; el servidor lo valida de todos modos. */
    public void agregarAGrupo(int grupoId, String usuario) {
        if (usuarioActual == null) return;
        enviarSeguro(Protocolo.GRUPO_AGREGAR, usuarioActual, String.valueOf(grupoId), usuario);
    }

    public void salirDeGrupo(int grupoId) {
        if (usuarioActual == null) return;
        enviarSeguro(Protocolo.GRUPO_SALIR, usuarioActual, String.valueOf(grupoId));
    }

    public synchronized List<GrupoResumen> getGrupos() {
        return new ArrayList<>(grupos);
    }

    /** El grupo si sigo siendo integrante, o null. */
    public synchronized GrupoResumen getGrupo(int grupoId) {
        for (GrupoResumen g : grupos) if (g.id() == grupoId) return g;
        return null;
    }

    public synchronized void registrarVentanaIntegrantes(int grupoId, ObservadorIntegrantes v) {
        ventanasIntegrantes.put(grupoId, v);
    }

    /** Solo la quita si sigue siendo esa misma ventana. */
    public synchronized void quitarVentanaIntegrantes(int grupoId, ObservadorIntegrantes v) {
        ventanasIntegrantes.remove(grupoId, v);
    }

    public synchronized ObservadorIntegrantes getVentanaIntegrantes(int grupoId) {
        return ventanasIntegrantes.get(grupoId);
    }

    // ---------------- Equipo 3: mensajeria grupal e historial ----------------

    /** Devuelve false si no se pudo mandar (sin sesion o sin conexion). */
    public boolean enviarMensajeGrupo(int grupoId, String texto) {
        if (usuarioActual == null) return false;
        return enviarSeguro(Protocolo.GRUPO_MENSAJE, usuarioActual, String.valueOf(grupoId), texto);
    }

    public void pedirHistorialGrupo(int grupoId) {
        if (usuarioActual == null) return;
        enviarSeguro(Protocolo.GRUPO_HISTORIAL, usuarioActual, String.valueOf(grupoId));
    }

    public synchronized void registrarChatGrupo(int grupoId, ObservadorChatGrupo chat) {
        chatsGrupo.put(grupoId, chat);
    }

    /** Solo la quita si sigue siendo esa misma ventana. */
    public synchronized void quitarChatGrupo(int grupoId, ObservadorChatGrupo chat) {
        chatsGrupo.remove(grupoId, chat);
    }

    public synchronized ObservadorChatGrupo getChatGrupo(int grupoId) {
        return chatsGrupo.get(grupoId);
    }

    /** Mensajes sin leer de ese grupo (para la card de la seccion Grupos). */
    public synchronized int getPendientesGrupo(int grupoId) {
        return pendientesPorGrupo.getOrDefault(grupoId, 0);
    }

    private synchronized List<ObservadorChatGrupo> chatsGrupoAbiertos() {
        return new ArrayList<>(chatsGrupo.values());
    }

    /**
     * Cierra las ventanas (chat e integrantes) de un grupo en el que ya no estoy.
     * El motivo se muestra una sola vez. Devuelve true si habia alguna ventana.
     */
    private boolean cerrarVentanasDeGrupo(int grupoId, String motivo) {
        ObservadorChatGrupo chat;
        ObservadorIntegrantes integrantes;
        synchronized (this) {
            chat = chatsGrupo.get(grupoId);
            integrantes = ventanasIntegrantes.get(grupoId);
            pendientesPorGrupo.remove(grupoId);
        }
        boolean mostrado = false;
        if (chat != null) {
            chat.alCerrarGrupo(motivo);
            mostrado = true;
        }
        if (integrantes != null) {
            integrantes.alCerrarGrupo(mostrado ? null : motivo);
            mostrado = true;
        }
        return mostrado;
    }

    private synchronized List<ObservadorIntegrantes> ventanasIntegrantesAbiertas() {
        return new ArrayList<>(ventanasIntegrantes.values());
    }

    private static int idGrupo(String texto) {
        try {
            return Integer.parseInt(texto.trim());
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /** Cerrar sesion: se borran TODOS los chats temporales y se cierran las ventanas de chat. */
    public void logout() {
        List<ObservadorChat> abiertos;
        String yo;
        synchronized (this) {
            abiertos = new ArrayList<>(chatsAbiertos.values());
            yo = usuarioActual;
        }
        for (ObservadorChat c : abiertos) {
            c.alSesionTerminada(null);
        }
        for (ObservadorIntegrantes v : ventanasIntegrantesAbiertas()) {
            v.alCerrarGrupo(null);
        }
        for (ObservadorChatGrupo c : chatsGrupoAbiertos()) {
            c.alCerrarGrupo(null);
        }
        if (yo != null && conexion.estaConectado()) {
            try {
                conexion.enviar(Protocolo.LOGOUT, yo);
            } catch (RuntimeException ignorada) {
                // ya no habia conexion: no hay a quien avisar
            }
        }
        limpiarSesionLocal();
        conexion.cerrar();
    }

    private synchronized void limpiarSesionLocal() {
        usuarioActual = null;
        avisoInicialMostrado = false;
        todosUsuarios.clear();
        amigos.clear();
        solicitudesRecibidas.clear();
        solicitudesEnviadas.clear();
        pendientesPorAmigo.clear();
        noLeidosTemporal.clear();
        chatsTemporales.clear();
        chatsAbiertos.clear();
        grupos.clear();
        ventanasIntegrantes.clear();
        chatsGrupo.clear();
        pendientesPorGrupo.clear();
        invitacionesGrupo.clear();
        avisoGruposMostrado = false;
    }

    // =====================================================================
    //  Consultas seguras para las interfaces
    // =====================================================================

    public synchronized List<Usuario> getTodosUsuarios() {
        return new ArrayList<>(todosUsuarios);
    }

    public synchronized List<Usuario> getAmigos() {
        return new ArrayList<>(amigos);
    }

    public synchronized List<String> getSolicitudesPendientes() {
        return new ArrayList<>(solicitudesRecibidas);
    }

    public synchronized List<String> getSolicitudesEnviadas() {
        return new ArrayList<>(solicitudesEnviadas);
    }

    public synchronized boolean haySolicitudEnviada(String nombre) {
        return solicitudesEnviadas.contains(nombre);
    }

    public synchronized boolean haySolicitudRecibida(String nombre) {
        return solicitudesRecibidas.contains(nombre);
    }

    public synchronized Map<String, Integer> getPendientesPorAmigo() {
        return new LinkedHashMap<>(pendientesPorAmigo);
    }

    public synchronized int getTotalPendientesAmigos() {
        int total = 0;
        for (int n : pendientesPorAmigo.values()) total += n;
        return total;
    }

    public synchronized int getNoLeidosTemporal(String nombre) {
        return noLeidosTemporal.getOrDefault(nombre, 0);
    }

    public synchronized boolean esAmigo(String nombre) {
        for (Usuario u : amigos) {
            if (u.getNombre().equals(nombre)) return true;
        }
        return false;
    }

    public synchronized boolean estaEnLinea(String nombre) {
        for (Usuario u : todosUsuarios) {
            if (u.getNombre().equals(nombre)) return u.isConectado();
        }
        for (Usuario u : amigos) {
            if (u.getNombre().equals(nombre)) return u.isConectado();
        }
        return false;
    }

    public synchronized List<String> getHistorialTemporal(String usuario) {
        List<String> lista = chatsTemporales.get(usuario);
        return lista == null ? Collections.emptyList() : new ArrayList<>(lista);
    }

    private static String ahora() {
        return "[" + LocalDateTime.now().format(HORA) + "] ";
    }

    // =====================================================================
    //  Recepcion desde el servidor
    // =====================================================================

    @Override
    public void alRecibir(Peticion p) {
        SwingUtilities.invokeLater(() -> procesarEnSwing(p));
    }

    @Override
    public void alDesconectar() {
        SwingUtilities.invokeLater(() -> {
            boolean teniaSesion;
            List<ObservadorChat> abiertos;
            synchronized (this) {
                teniaSesion = usuarioActual != null;
                abiertos = new ArrayList<>(chatsAbiertos.values());
            }
            for (ObservadorIntegrantes v : ventanasIntegrantesAbiertas()) {
                v.alCerrarGrupo(null);
            }
            for (ObservadorChatGrupo c : chatsGrupoAbiertos()) {
                c.alCerrarGrupo(null);
            }
            limpiarSesionLocal();
            String motivo = "Se perdio la conexion con el servidor. Los chats temporales se eliminaron.";
            for (ObservadorChat c : abiertos) {
                c.alSesionTerminada(motivo);
            }
            if (teniaSesion && observadorVista != null) {
                observadorVista.alSesionPerdida(motivo);
            }
        });
    }

    private void procesarEnSwing(Peticion p) {
        switch (p.getAccion()) {
            case Protocolo.OK:
                manejarOk(p);
                break;
            case Protocolo.ERROR:
                manejarError(p);
                break;
            case Protocolo.EVENTO:
                manejarEvento(p);
                break;
            case Protocolo.MENSAJE:
                manejarMensajeEntrante(p);
                break;
            case Protocolo.GRUPO_MENSAJE:   // equipo 3
                manejarMensajeGrupoEntrante(p);
                break;
            default:
                break;
        }
    }

    private static String campo(Peticion p, int i) {
        return i < p.cantidadCampos() ? p.getCampo(i) : "";
    }

    private void avisar(String titulo, String mensaje, boolean esError) {
        if (observadorVista != null) observadorVista.alNotificacion(titulo, mensaje, esError);
    }

    private void actualizarVista() {
        if (observadorVista != null) observadorVista.alActualizarListas();
    }

    private static List<String> camposDesde(Peticion p, int desde) {
        List<String> lista = new ArrayList<>();
        for (int i = desde; i < p.cantidadCampos(); i++) {
            String s = p.getCampo(i);
            if (!s.isEmpty()) lista.add(s);
        }
        return lista;
    }

    private void manejarOk(Peticion p) {
        if (p.cantidadCampos() < 1) return;
        String subAccion = p.getCampo(0);

        switch (subAccion) {
            case Protocolo.LOGIN: {
                String user = campo(p, 1);
                synchronized (this) {
                    usuarioActual = user;
                    avisoInicialMostrado = false;
                    chatsTemporales.clear();
                }
                pedirListasIniciales();
                if (observadorVista != null) observadorVista.alLoginExitoso(user);
                break;
            }
            case Protocolo.REGISTRO:
                if (observadorVista != null) observadorVista.alRegistroExitoso(campo(p, 1));
                break;
            case Protocolo.RECUPERAR: {
                String tipo = campo(p, 1);
                String valor = campo(p, 2);
                if (observadorVista == null) break;
                if ("PREGUNTA".equals(tipo)) {
                    observadorVista.alPreguntaRecuperacion(valor);
                } else if ("CONTRASENA".equals(tipo)) {
                    observadorVista.alContrasenaRecuperada(valor);
                }
                break;
            }
            case Protocolo.USUARIOS: {
                synchronized (this) {
                    todosUsuarios.clear();
                    todosUsuarios.addAll(Protocolo.leerListaUsuarios(campo(p, 1)));
                }
                actualizarVista();
                break;
            }
            case Protocolo.AMIGOS_LISTA: {
                synchronized (this) {
                    amigos.clear();
                    amigos.addAll(Protocolo.leerListaUsuarios(campo(p, 1)));
                }
                actualizarVista();
                break;
            }
            case Protocolo.AMISTAD_SOLICITUDES: {
                synchronized (this) {
                    solicitudesRecibidas.clear();
                    solicitudesRecibidas.addAll(camposDesde(p, 1));
                }
                actualizarVista();
                break;
            }
            case Protocolo.AMISTAD_ENVIADAS: {
                synchronized (this) {
                    solicitudesEnviadas.clear();
                    solicitudesEnviadas.addAll(camposDesde(p, 1));
                }
                actualizarVista();
                break;
            }
            case Protocolo.PENDIENTES_AMIGO: {
                String texto = campo(p, 1);
                boolean mostrarAviso;
                synchronized (this) {
                    pendientesPorAmigo.clear();
                    if (!texto.isEmpty()) {
                        for (String par : texto.split(",")) {
                            String[] datos = par.split(":");
                            if (datos.length == 2) {
                                try {
                                    pendientesPorAmigo.put(datos[0], Integer.parseInt(datos[1]));
                                } catch (NumberFormatException ignorada) {
                                    // dato corrupto: se ignora ese amigo
                                }
                            }
                        }
                    }
                    mostrarAviso = !avisoInicialMostrado;
                    avisoInicialMostrado = true;
                }
                actualizarVista();
                if (mostrarAviso) mostrarAvisoInicial();
                break;
            }
            case Protocolo.AMISTAD_SOLICITAR: {
                String destino = campo(p, 1);
                synchronized (this) {
                    if (!solicitudesEnviadas.contains(destino)) solicitudesEnviadas.add(destino);
                }
                actualizarVista();
                avisar("Solicitud enviada", "Se envio la solicitud de amistad a " + destino + ".", false);
                break;
            }
            case Protocolo.AMISTAD_RESPONDER: {
                String solicitante = campo(p, 1);
                boolean acepto = Protocolo.ACEPTA.equals(campo(p, 2));
                synchronized (this) {
                    solicitudesRecibidas.remove(solicitante);
                }
                if (acepto) enviarSeguro(Protocolo.AMIGOS_LISTA, usuarioActual);
                actualizarVista();
                avisar(acepto ? "Nuevo amigo" : "Solicitud rechazada",
                        acepto ? "Ahora " + solicitante + " es tu amigo. Ya pueden chatear aunque no esten conectados."
                               : "Rechazaste la solicitud de " + solicitante + ".", false);
                break;
            }
            case Protocolo.AMISTAD_CANCELAR: {
                String destino = campo(p, 1);
                synchronized (this) {
                    solicitudesEnviadas.remove(destino);
                }
                actualizarVista();
                avisar("Solicitud cancelada", "Cancelaste tu solicitud de amistad a " + destino + ".", false);
                break;
            }
            case Protocolo.AMISTAD_ELIMINAR: {
                String exAmigo = campo(p, 1);
                ObservadorChat chat;
                synchronized (this) {
                    amigos.removeIf(u -> u.getNombre().equals(exAmigo));
                    pendientesPorAmigo.remove(exAmigo);
                    chat = chatsAbiertos.get(claveChat(Protocolo.AMIGO, exAmigo));
                }
                if (chat != null) {
                    chat.alAmistadEliminada("Dejaste de ser amigo de " + exAmigo + ". Se borro el historial.");
                }
                actualizarVista();
                avisar("Amigo eliminado", "Eliminaste a " + exAmigo + " y se borro todo su historial.", false);
                break;
            }
            case Protocolo.MENSAJE: {
                // Confirmacion de MI mensaje: OK|MENSAJE|destino|tipo|texto
                String destino = campo(p, 1);
                String tipo = campo(p, 2);
                String linea = ahora() + "Tú: " + campo(p, 3);
                ObservadorChat chat;
                synchronized (this) {
                    if (Protocolo.TEMPORAL.equals(tipo)) {
                        chatsTemporales.computeIfAbsent(destino, k -> new ArrayList<>()).add(linea);
                    }
                    chat = chatsAbiertos.get(claveChat(tipo, destino));
                }
                if (chat != null) chat.alAgregarLinea(linea);
                break;
            }
            case Protocolo.HISTORIAL_AMIGO: {
                String amigo = campo(p, 1);
                List<String> lineas = new ArrayList<>();
                for (int i = 2; i + 2 < p.cantidadCampos(); i += 3) {
                    String emisor = p.getCampo(i);
                    String contenido = p.getCampo(i + 1);
                    String hora = p.getCampo(i + 2);
                    String autor = emisor.equals(usuarioActual) ? "Tú" : emisor;
                    lineas.add((hora.isEmpty() ? "" : "[" + hora + "] ") + autor + ": " + contenido);
                }
                ObservadorChat chat;
                synchronized (this) {
                    pendientesPorAmigo.remove(amigo);
                    chat = chatsAbiertos.get(claveChat(Protocolo.AMIGO, amigo));
                }
                if (chat != null) chat.alCargarHistorial(lineas);
                actualizarVista();
                break;
            }
            // ---------------- Equipo 3 ----------------
            case Protocolo.GRUPO_LISTA: {
                // OK|GRUPO_LISTA|id|nombre|rol|id|nombre|rol...
                List<Integer> yaNoEstoy = new ArrayList<>();
                synchronized (this) {
                    grupos.clear();
                    for (int i = 1; i + 2 < p.cantidadCampos(); i += 3) {
                        int id = idGrupo(p.getCampo(i));
                        if (id > 0) grupos.add(new GrupoResumen(id, p.getCampo(i + 1), p.getCampo(i + 2)));
                    }
                    for (Integer id : chatsGrupo.keySet()) {
                        if (getGrupo(id) == null) yaNoEstoy.add(id);
                    }
                    pendientesPorGrupo.keySet().removeIf(id -> getGrupo(id) == null);
                }
                for (int id : yaNoEstoy) {
                    cerrarVentanasDeGrupo(id, "Ya no eres integrante de este grupo.");
                }
                actualizarVista();
                break;
            }
            case Protocolo.GRUPO_INTEGRANTES: {
                // OK|GRUPO_INTEGRANTES|id|nombre|ana:ADMIN:1,beto:MIEMBRO:0|carla:1
                int id = idGrupo(campo(p, 1));
                ObservadorIntegrantes v = getVentanaIntegrantes(id);
                if (v == null) break;
                List<Integrante> integrantes = new ArrayList<>();
                String lista = campo(p, 3);
                if (!lista.isEmpty()) {
                    for (String trozo : lista.split(",")) {
                        String[] d = trozo.split(":");
                        if (d.length == 3) {
                            integrantes.add(new Integrante(d[0], d[1], Protocolo.CONECTADO.equals(d[2])));
                        }
                    }
                }
                v.alCargarIntegrantes(campo(p, 2), integrantes, Protocolo.leerListaUsuarios(campo(p, 4)));
                break;
            }
            case Protocolo.GRUPO_CREAR: {
                // OK|GRUPO_CREAR|id|nombre
                pedirGrupos();
                avisar("Grupo creado", "Se creó el grupo \"" + campo(p, 2) + "\". Ya puedes escribir en él;"
                        + " los invitados lo verán completo cuando acepten.", false);
                break;
            }
            case Protocolo.GRUPO_RESPONDER: {
                // OK|GRUPO_RESPONDER|id|nombre|ACEPTA o RECHAZA|1 o 0
                int id = idGrupo(campo(p, 1));
                String nombre = campo(p, 2);
                synchronized (this) {
                    invitacionesGrupo.removeIf(inv -> inv.id() == id);
                }
                pedirGrupos();
                if (Protocolo.ACEPTA.equals(campo(p, 3))) {
                    enviarSeguro(Protocolo.GRUPO_PENDIENTES, usuarioActual);
                    avisar("Te uniste al grupo", "Ya eres integrante de \"" + nombre + "\"."
                            + " Abre su chat para ver todo el historial.", false);
                } else {
                    avisar("Invitación rechazada", "1".equals(campo(p, 4))
                            ? "Rechazaste la invitación a \"" + nombre + "\". El grupo quedó con menos de "
                              + Protocolo.MIN_INTEGRANTES_GRUPO + " personas y se eliminó."
                            : "Rechazaste la invitación a \"" + nombre + "\".", false);
                }
                actualizarVista();
                break;
            }
            case Protocolo.GRUPO_INVITACIONES: {
                // OK|GRUPO_INVITACIONES|id|nombre|invitadoPor|...
                synchronized (this) {
                    invitacionesGrupo.clear();
                    for (int i = 1; i + 1 < p.cantidadCampos(); i += 3) {
                        int id = idGrupo(p.getCampo(i));
                        if (id > 0) invitacionesGrupo.add(new InvitacionGrupo(id, p.getCampo(i + 1), campo(p, i + 2)));
                    }
                }
                actualizarVista();
                break;
            }
            case Protocolo.GRUPO_AGREGAR: {
                // OK|GRUPO_AGREGAR|id|invitado
                int id = idGrupo(campo(p, 1));
                String invitado = campo(p, 2);
                ObservadorIntegrantes v = getVentanaIntegrantes(id);
                if (v != null) pedirIntegrantes(id);
                avisar("Invitación enviada", "Se invitó a " + invitado + " al grupo. "
                        + "Aparecerá como integrante cuando acepte la invitación.", false);
                break;
            }
            case Protocolo.GRUPO_MENSAJE: {
                // Confirmacion de MI mensaje: OK|GRUPO_MENSAJE|id|texto
                ObservadorChatGrupo chat = getChatGrupo(idGrupo(campo(p, 1)));
                if (chat != null) chat.alAgregarLinea(ahora() + "Tú: " + campo(p, 2));
                break;
            }
            case Protocolo.GRUPO_HISTORIAL: {
                // OK|GRUPO_HISTORIAL|id|emisor|texto|hora|...
                int id = idGrupo(campo(p, 1));
                List<String> lineas = new ArrayList<>();
                for (int i = 2; i + 2 < p.cantidadCampos(); i += 3) {
                    String emisor = p.getCampo(i);
                    String hora = p.getCampo(i + 2);
                    String autor = emisor.equals(usuarioActual) ? "Tú" : emisor;
                    lineas.add((hora.isEmpty() ? "" : "[" + hora + "] ") + autor + ": " + p.getCampo(i + 1));
                }
                ObservadorChatGrupo chat;
                synchronized (this) {
                    pendientesPorGrupo.remove(id);
                    chat = chatsGrupo.get(id);
                }
                if (chat != null) chat.alCargarHistorial(lineas);
                actualizarVista();
                break;
            }
            case Protocolo.GRUPO_PENDIENTES: {
                // OK|GRUPO_PENDIENTES|id:n,id:n  -> se avisa una sola vez al entrar
                String texto = campo(p, 1);
                boolean mostrar;
                synchronized (this) {
                    pendientesPorGrupo.clear();
                    if (!texto.isEmpty()) {
                        for (String par : texto.split(",")) {
                            String[] d = par.split(":");
                            if (d.length == 2) {
                                int id = idGrupo(d[0]);
                                try {
                                    if (id > 0) pendientesPorGrupo.put(id, Integer.parseInt(d[1]));
                                } catch (NumberFormatException ignorada) {
                                    // dato corrupto: se ignora ese grupo
                                }
                            }
                        }
                    }
                    mostrar = !avisoGruposMostrado && !pendientesPorGrupo.isEmpty();
                    avisoGruposMostrado = true;
                }
                actualizarVista();
                if (mostrar) mostrarAvisoGrupos();
                break;
            }
            case Protocolo.GRUPO_LEIDO:
                break;
            case Protocolo.GRUPO_SALIR: {
                // OK|GRUPO_SALIR|id|nombre|1 (se elimino) o 0
                int id = idGrupo(campo(p, 1));
                String nombre = campo(p, 2);
                boolean eliminado = "1".equals(campo(p, 3));
                synchronized (this) {
                    grupos.removeIf(g -> g.id() == id);
                }
                cerrarVentanasDeGrupo(id, null);
                actualizarVista();
                avisar("Saliste del grupo", eliminado
                        ? "Saliste de \"" + nombre + "\" y el grupo se eliminó para todos."
                        : "Saliste del grupo \"" + nombre + "\".", false);
                break;
            }
            default:
                break;
        }
    }

    /** Al entrar: avisa una sola vez de mensajes pendientes y solicitudes sin responder. */
    private void mostrarAvisoInicial() {
        Map<String, Integer> pendientes = getPendientesPorAmigo();
        List<String> solicitudes = getSolicitudesPendientes();
        if (pendientes.isEmpty() && solicitudes.isEmpty()) return;

        StringBuilder sb = new StringBuilder();
        if (!pendientes.isEmpty()) {
            sb.append("Mientras no estabas, tus amigos te escribieron:\n");
            for (Map.Entry<String, Integer> e : pendientes.entrySet()) {
                sb.append("   • ").append(e.getKey()).append(": ").append(e.getValue())
                  .append(e.getValue() == 1 ? " mensaje\n" : " mensajes\n");
            }
        }
        if (!solicitudes.isEmpty()) {
            if (sb.length() > 0) sb.append('\n');
            sb.append("Tienes ").append(solicitudes.size())
              .append(solicitudes.size() == 1 ? " solicitud" : " solicitudes")
              .append(" de amistad: ").append(String.join(", ", solicitudes)).append('\n');
        }
        sb.append("\nRevisalos en la seccion Amigos.");
        avisar("Bienvenido de nuevo", sb.toString(), false);
    }

    private void manejarError(Peticion p) {
        if (p.cantidadCampos() < 2) return;
        String subAccion = p.getCampo(0);
        String motivo = p.getCampo(1);

        switch (subAccion) {
            case Protocolo.LOGIN: {
                int restantes = -1;
                try {
                    restantes = Integer.parseInt(campo(p, 2));
                } catch (NumberFormatException ignorada) {
                    // el error no trae intentos restantes
                }
                if (observadorVista != null) observadorVista.alErrorLogin(motivo, restantes);
                break;
            }
            case Protocolo.REGISTRO:
                if (observadorVista != null) observadorVista.alErrorRegistro(motivo);
                break;
            case Protocolo.RECUPERAR:
                if (observadorVista != null) observadorVista.alErrorRecuperacion(motivo);
                break;
            case Protocolo.MENSAJE: {
                // ERROR|MENSAJE|motivo|destino|tipo : solo se avisa en ESE chat
                ObservadorChat chat = getChatAbierto(campo(p, 3), campo(p, 2));
                if (chat != null) {
                    chat.alErrorMensaje(motivo);
                } else {
                    avisar("No se envio el mensaje", motivo, true);
                }
                if (Protocolo.AMIGO.equals(campo(p, 3))) refrescarAmistades();
                break;
            }
            case Protocolo.HISTORIAL_AMIGO: {
                ObservadorChat chat = getChatAbierto(Protocolo.AMIGO, campo(p, 2));
                if (chat != null) {
                    chat.alAmistadEliminada(motivo);
                } else {
                    avisar("Historial", motivo, true);
                }
                refrescarAmistades();
                break;
            }
            case Protocolo.AMISTAD_SOLICITAR:
            case Protocolo.AMISTAD_RESPONDER:
            case Protocolo.AMISTAD_CANCELAR:
            case Protocolo.AMISTAD_ELIMINAR:
                // La lista que ve el usuario pudo estar vieja: se vuelve a pedir.
                refrescarAmistades();
                avisar("Amigos", motivo, true);
                break;
            // ---------------- Equipo 3 ----------------
            case Protocolo.GRUPO_MENSAJE: {
                // ERROR|GRUPO_MENSAJE|motivo|id : solo se avisa en ESE chat
                ObservadorChatGrupo chat = getChatGrupo(idGrupo(campo(p, 2)));
                if (chat != null) {
                    chat.alErrorMensaje(motivo);
                } else {
                    avisar("No se envió el mensaje", motivo, true);
                }
                pedirGrupos(); // si ya no estoy en el grupo, GRUPO_LISTA cierra la ventana
                break;
            }
            case Protocolo.GRUPO_HISTORIAL: {
                // ERROR|GRUPO_HISTORIAL|motivo|id : si no puedo ver el historial, ya no estoy
                int id = idGrupo(campo(p, 2));
                if (!cerrarVentanasDeGrupo(id, motivo)) avisar("Grupos", motivo, true);
                pedirGrupos();
                break;
            }
            case Protocolo.GRUPO_LEIDO:
            case Protocolo.GRUPO_PENDIENTES:
            case Protocolo.GRUPO_INVITACIONES:
                break; // no afecta lo que ve el usuario
            case Protocolo.GRUPO_CREAR:
                avisar("No se creó el grupo", motivo, true);
                break;
            case Protocolo.GRUPO_RESPONDER: {
                // ERROR|GRUPO_RESPONDER|motivo|id : la invitacion ya no existe (o el grupo se borro)
                int id = idGrupo(campo(p, 2));
                synchronized (this) {
                    invitacionesGrupo.removeIf(inv -> inv.id() == id);
                }
                pedirInvitacionesGrupo();
                pedirGrupos();
                avisar("Invitación a grupo", motivo, true);
                actualizarVista();
                break;
            }
            case Protocolo.GRUPO_INTEGRANTES:
            case Protocolo.GRUPO_AGREGAR:
            case Protocolo.GRUPO_SALIR: {
                // ERROR|ACCION|motivo|id
                int id = idGrupo(campo(p, 2));
                ObservadorIntegrantes v = getVentanaIntegrantes(id);
                pedirGrupos(); // la lista que veo pudo estar vieja (p. ej. el grupo ya no existe)
                if (v != null) {
                    if (Protocolo.GRUPO_AGREGAR.equals(subAccion)) {
                        v.alErrorGrupo(motivo);
                    } else {
                        // si no puedo ver integrantes o salir, ya no estoy en ese grupo
                        v.alCerrarGrupo(motivo);
                    }
                } else {
                    avisar("Grupos", motivo, true);
                }
                break;
            }
            default:
                avisar("Aviso", motivo, true);
                break;
        }
    }

    private void manejarEvento(Peticion p) {
        if (p.cantidadCampos() < 2) return;
        String tipo = p.getCampo(0);
        String quien = p.getCampo(1);

        switch (tipo) {
            case Protocolo.ESTADO: {
                if (p.cantidadCampos() < 3) return;
                boolean enLinea = Protocolo.CONECTADO.equals(p.getCampo(2));
                ObservadorChat chatTemp;
                ObservadorChat chatAmigo;
                boolean habiaChatTemporal;

                synchronized (this) {
                    boolean encontrado = false;
                    for (Usuario u : todosUsuarios) {
                        if (u.getNombre().equals(quien)) {
                            u.setConectado(enLinea);
                            encontrado = true;
                            break;
                        }
                    }
                    if (!encontrado && !quien.equals(usuarioActual)) {
                        todosUsuarios.add(new Usuario(quien, enLinea));
                    }
                    for (Usuario a : amigos) {
                        if (a.getNombre().equals(quien)) {
                            a.setConectado(enLinea);
                            break;
                        }
                    }
                    habiaChatTemporal = chatsTemporales.containsKey(quien);
                    if (!enLinea) {
                        // Regla del profe: si uno sale del sistema, el chat temporal se elimina.
                        chatsTemporales.remove(quien);
                        noLeidosTemporal.remove(quien);
                    }
                    chatTemp = chatsAbiertos.get(claveChat(Protocolo.TEMPORAL, quien));
                    chatAmigo = chatsAbiertos.get(claveChat(Protocolo.AMIGO, quien));
                }

                if (chatAmigo != null) chatAmigo.alCambiarEstado(enLinea);
                if (chatTemp != null) {
                    chatTemp.alCambiarEstado(enLinea);
                    if (!enLinea) {
                        chatTemp.alChatTemporalCerrado(quien + " salio del sistema. El chat temporal se elimino.");
                    }
                } else if (!enLinea && habiaChatTemporal) {
                    avisar("Chat temporal eliminado",
                            quien + " salio del sistema. Su chat temporal se elimino.", false);
                }
                // Equipo 3: las ventanas de integrantes muestran quien esta conectado
                List<Integer> gruposAbiertos;
                synchronized (this) {
                    gruposAbiertos = new ArrayList<>(ventanasIntegrantes.keySet());
                }
                for (Integer idGrupo : gruposAbiertos) pedirIntegrantes(idGrupo);
                actualizarVista();
                break;
            }
            // ---------------- Equipo 3 ----------------
            case Protocolo.GRUPO_INVITACION: {
                // EVENTO|GRUPO_INVITACION|id|nombre|quienInvita
                int id = idGrupo(quien);
                synchronized (this) {
                    if (id > 0 && !hayInvitacionGrupo(id)) {
                        invitacionesGrupo.add(new InvitacionGrupo(id, campo(p, 2), campo(p, 3)));
                    }
                }
                avisar("Invitación a un grupo", campo(p, 3) + " te invitó al grupo \""
                        + campo(p, 2) + "\".\nRespóndele en Grupos > Invitaciones.", false);
                actualizarVista();
                break;
            }
            case Protocolo.GRUPO_INTEGRANTE: {
                // EVENTO|GRUPO_INTEGRANTE|id|usuario|INVITADO, ENTRO, RECHAZO o SALIO
                int id = idGrupo(quien);
                if (getVentanaIntegrantes(id) != null) pedirIntegrantes(id);
                break;
            }
            case Protocolo.GRUPO_ELIMINADO: {
                // EVENTO|GRUPO_ELIMINADO|id|nombre|motivo
                int id = idGrupo(quien);
                String nombre = campo(p, 2);
                String motivo = campo(p, 3);
                synchronized (this) {
                    grupos.removeIf(g -> g.id() == id);
                    invitacionesGrupo.removeIf(inv -> inv.id() == id);
                }
                String texto = "El grupo \"" + nombre + "\" se eliminó automáticamente.\n" + motivo;
                // Se cierran su chat y su ventana de integrantes; si no habia ninguna, aviso general.
                if (!cerrarVentanasDeGrupo(id, texto)) {
                    avisar("Grupo eliminado", texto, true);
                }
                actualizarVista();
                break;
            }
            case Protocolo.AMISTAD_SOLICITUD: {
                synchronized (this) {
                    if (!solicitudesRecibidas.contains(quien)) solicitudesRecibidas.add(quien);
                }
                actualizarVista();
                avisar("Nueva solicitud de amistad",
                        quien + " quiere ser tu amigo. Respondele en Amigos > Solicitudes.", false);
                break;
            }
            case Protocolo.AMISTAD_ACEPTADA: {
                synchronized (this) {
                    solicitudesEnviadas.remove(quien);
                }
                enviarSeguro(Protocolo.AMIGOS_LISTA, usuarioActual);
                actualizarVista();
                avisar("Solicitud aceptada", quien + " acepto tu solicitud. Ya es tu amigo.", false);
                break;
            }
            case Protocolo.AMISTAD_RECHAZADA: {
                synchronized (this) {
                    solicitudesEnviadas.remove(quien);
                }
                actualizarVista();
                avisar("Solicitud rechazada", quien + " rechazo tu solicitud de amistad.", false);
                break;
            }
            case Protocolo.AMISTAD_CANCELADA: {
                synchronized (this) {
                    solicitudesRecibidas.remove(quien);
                }
                actualizarVista();
                break;
            }
            case Protocolo.AMISTAD_ELIMINADA: {
                ObservadorChat chat;
                synchronized (this) {
                    amigos.removeIf(u -> u.getNombre().equals(quien));
                    pendientesPorAmigo.remove(quien);
                    chat = chatsAbiertos.get(claveChat(Protocolo.AMIGO, quien));
                }
                if (chat != null) {
                    chat.alAmistadEliminada(quien + " dejo de ser tu amigo. Se borro todo el historial.");
                }
                actualizarVista();
                avisar("Amistad eliminada", quien + " te elimino de sus amigos. Se borro su historial.", true);
                break;
            }
            default:
                break;
        }
    }

    /** MENSAJE|origen|destino|tipo|texto que me llega de otro usuario. */
    private void manejarMensajeEntrante(Peticion p) {
        if (!p.tieneCampos(4)) return;
        String origen = p.getCampo(0);
        String tipo = p.getCampo(2);
        String texto = p.getCampo(3);
        String linea = ahora() + origen + ": " + texto;

        if (Protocolo.TEMPORAL.equals(tipo)) {
            ObservadorChat chat;
            int noLeidos = 0;
            synchronized (this) {
                chatsTemporales.computeIfAbsent(origen, k -> new ArrayList<>()).add(linea);
                chat = chatsAbiertos.get(claveChat(Protocolo.TEMPORAL, origen));
                if (chat == null) {
                    noLeidos = noLeidosTemporal.merge(origen, 1, Integer::sum);
                }
            }
            if (chat != null) {
                chat.alAgregarLinea(linea);
            } else {
                actualizarVista();
                if (noLeidos == 1) { // solo el primero, para no llenar la pantalla de avisos
                    avisar("Mensaje temporal de " + origen,
                            origen + " te escribio: " + texto + "\nAbre su chat desde Descubrir.", false);
                }
            }
            return;
        }

        if (Protocolo.AMIGO.equals(tipo)) {
            ObservadorChat chat;
            int pendientes = 0;
            synchronized (this) {
                chat = chatsAbiertos.get(claveChat(Protocolo.AMIGO, origen));
                if (chat == null) {
                    pendientes = pendientesPorAmigo.merge(origen, 1, Integer::sum);
                }
            }
            if (chat != null) {
                chat.alAgregarLinea(linea);
                enviarSeguro(Protocolo.AMIGO_LEIDO, usuarioActual, origen); // ya lo vio
            } else {
                actualizarVista();
                if (pendientes == 1) {
                    avisar("Mensaje de tu amigo " + origen,
                            origen + " te escribio: " + texto + "\nAbre su chat desde Amigos.", false);
                }
            }
        }
    }

    // =====================================================================
    //  Equipo 3 - mensajes de grupo que me llegan
    // =====================================================================

    /** GRUPO_MENSAJE|emisor|id|texto que manda otro integrante. */
    private void manejarMensajeGrupoEntrante(Peticion p) {
        if (!p.tieneCampos(3)) return;
        String emisor = p.getCampo(0);
        int id = idGrupo(p.getCampo(1));
        String texto = p.getCampo(2);
        if (id <= 0) return;

        ObservadorChatGrupo chat;
        GrupoResumen grupo;
        int pendientes = 0;
        synchronized (this) {
            chat = chatsGrupo.get(id);
            grupo = getGrupo(id);
            if (chat == null) {
                pendientes = pendientesPorGrupo.merge(id, 1, Integer::sum);
            }
        }
        if (chat != null) {
            chat.alAgregarLinea(ahora() + emisor + ": " + texto);
            enviarSeguro(Protocolo.GRUPO_LEIDO, usuarioActual, String.valueOf(id)); // ya lo vio
            return;
        }
        if (grupo == null) pedirGrupos(); // acabo de entrar al grupo y mi lista estaba vieja
        actualizarVista();
        if (pendientes == 1) { // solo el primero, para no llenar la pantalla de avisos
            String nombre = grupo == null ? "un grupo" : "\"" + grupo.nombre() + "\"";
            avisar("Mensaje en " + nombre, emisor + " escribió en " + nombre + ": " + texto
                    + "\nAbre el chat desde la sección Grupos.", false);
        }
    }

    /** Al entrar: avisa una sola vez de los mensajes de grupo que llegaron mientras no estaba. */
    private void mostrarAvisoGrupos() {
        Map<Integer, Integer> copia;
        synchronized (this) {
            copia = new LinkedHashMap<>(pendientesPorGrupo);
        }
        StringBuilder sb = new StringBuilder("Mientras no estabas escribieron en tus grupos:\n");
        for (Map.Entry<Integer, Integer> e : copia.entrySet()) {
            GrupoResumen g = getGrupo(e.getKey());
            String nombre = g == null ? "Grupo " + e.getKey() : g.nombre();
            sb.append("   • ").append(nombre).append(": ").append(e.getValue())
              .append(e.getValue() == 1 ? " mensaje\n" : " mensajes\n");
        }
        sb.append("\nRevísalos en la sección Grupos.");
        avisar("Mensajes de grupo", sb.toString(), false);
    }
}
