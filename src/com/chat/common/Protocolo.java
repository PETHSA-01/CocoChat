package com.chat.common;

import java.util.ArrayList;
import java.util.List;

/**
 * El "idioma" que hablan el cliente y el servidor.
 *
 * Formato de cada petición (una por línea):
 *     ACCION|campo1|campo2|...
 *
 * Respuestas del servidor:
 *     OK|ACCION|datos...
 *     ERROR|ACCION|motivo
 *
 * Avisos que el servidor manda sin que se los pidan:
 *     EVENTO|TIPO|datos...      (por ejemplo EVENTO|ESTADO|ana|1)
 *
 * REGLA PARA LOS 3 EQUIPOS: nunca escriban "LOGIN|" + usuario + ... a mano.
 * Siempre usen Protocolo.armar(...) para enviar y Protocolo.leer(...) para recibir.
 * Así, si alguien escribe un "|" dentro de su mensaje, no se rompe nada.
 */
public final class Protocolo {

    private Protocolo() {
        // Clase de utilidades: no se crean objetos de ella.
    }

    public static final char SEPARADOR = '|';
    private static final char ESCAPE = '\\';

    // ---------------- Respuestas y avisos ----------------
    public static final String OK = "OK";
    public static final String ERROR = "ERROR";
    public static final String EVENTO = "EVENTO";

    // ---------------- Equipo 1: autenticación ----------------
    /** REGISTRO|usuario|contraseña|correo|pregunta|respuesta */
    public static final String REGISTRO = "REGISTRO";
    /** LOGIN|usuario|contraseña */
    public static final String LOGIN = "LOGIN";
    /** RECUPERAR|usuario|respuesta */
    public static final String RECUPERAR = "RECUPERAR";
    /** LOGOUT|usuario */
    public static final String LOGOUT = "LOGOUT";
    /** USUARIOS|usuario  -> respuesta OK|USUARIOS|ana:1,beto:0 */
    public static final String USUARIOS = "USUARIOS";
    /** Tipo de evento: EVENTO|ESTADO|usuario|1 (conectado) o 0 (desconectado) */
    public static final String ESTADO = "ESTADO";

    // ---------------- Equipo 2: chats y amistades ----------------
    // (la tabla completa de peticiones y respuestas esta en bd/LEEME-CHATS.txt)

    /**
     * MENSAJE|origen|destino|tipo|texto   (tipo = TEMPORAL o AMIGO)
     *   -> OK|MENSAJE|destino|tipo|texto
     *   -> ERROR|MENSAJE|motivo|destino|tipo   (destino y tipo para saber que chat avisar)
     * Al destinatario le llega MENSAJE|origen|destino|tipo|texto
     */
    public static final String MENSAJE = "MENSAJE";
    /** AMISTAD_SOLICITAR|usuario|destino */
    public static final String AMISTAD_SOLICITAR = "AMISTAD_SOLICITAR";
    /** AMISTAD_RESPONDER|usuario|solicitante|ACEPTA o RECHAZA */
    public static final String AMISTAD_RESPONDER = "AMISTAD_RESPONDER";
    /** AMISTAD_CANCELAR|usuario|destino   (retira una solicitud que yo envie) */
    public static final String AMISTAD_CANCELAR = "AMISTAD_CANCELAR";
    /** AMISTAD_ELIMINAR|usuario|amigo   (deja de ser amigo y borra el historial) */
    public static final String AMISTAD_ELIMINAR = "AMISTAD_ELIMINAR";
    /** HISTORIAL_AMIGO|usuario|amigo -> OK|HISTORIAL_AMIGO|amigo|emisor|texto|hora|emisor|texto|hora... */
    public static final String HISTORIAL_AMIGO = "HISTORIAL_AMIGO";
    /** AMIGO_LEIDO|usuario|amigo   (marca como leidos los mensajes de ese amigo) */
    public static final String AMIGO_LEIDO = "AMIGO_LEIDO";
    /** AMIGOS_LISTA|usuario -> OK|AMIGOS_LISTA|ana:1,beto:0 */
    public static final String AMIGOS_LISTA = "AMIGOS_LISTA";
    /** AMISTAD_SOLICITUDES|usuario -> OK|AMISTAD_SOLICITUDES|ana|beto  (las que me enviaron) */
    public static final String AMISTAD_SOLICITUDES = "AMISTAD_SOLICITUDES";
    /** AMISTAD_ENVIADAS|usuario -> OK|AMISTAD_ENVIADAS|ana|beto  (las que yo envie y siguen pendientes) */
    public static final String AMISTAD_ENVIADAS = "AMISTAD_ENVIADAS";
    /** PENDIENTES_AMIGO|usuario -> OK|PENDIENTES_AMIGO|ana:2,beto:1  (mensajes sin leer) */
    public static final String PENDIENTES_AMIGO = "PENDIENTES_AMIGO";

    // Eventos de amistad (EVENTO|TIPO|usuario)
    public static final String AMISTAD_SOLICITUD = "AMISTAD_SOLICITUD";
    public static final String AMISTAD_ACEPTADA = "AMISTAD_ACEPTADA";
    public static final String AMISTAD_RECHAZADA = "AMISTAD_RECHAZADA";
    public static final String AMISTAD_CANCELADA = "AMISTAD_CANCELADA";
    public static final String AMISTAD_ELIMINADA = "AMISTAD_ELIMINADA";

    /** Largo maximo de un mensaje (cliente y servidor validan lo mismo). */
    public static final int MAX_MENSAJE = 500;

    // ---------------- Equipo 3: grupos ----------------
    // El grupo SIEMPRE se identifica por su id (dos grupos pueden llamarse igual).
    // Los errores de grupo llevan el id al final: ERROR|ACCION|motivo|id
    // (la tabla completa esta en bd/LEEME-GRUPOS.txt)

    // --- Creacion e invitaciones ---
    /**
     * GRUPO_CREAR|usuario|nombre|ana,beto   (minimo 2 invitados: creador + 2 = 3)
     *   -> OK|GRUPO_CREAR|id|nombre
     * A cada invitado: EVENTO|GRUPO_INVITACION|id|nombre|creador
     */
    public static final String GRUPO_CREAR = "GRUPO_CREAR";
    /**
     * GRUPO_RESPONDER|usuario|id|ACEPTA o RECHAZA
     *   -> OK|GRUPO_RESPONDER|id|nombre|ACEPTA o RECHAZA|1 si el grupo se elimino, 0 si sigue
     * A los integrantes: EVENTO|GRUPO_INTEGRANTE|id|usuario|ENTRO o RECHAZO
     * Si al rechazar quedan menos de 3: EVENTO|GRUPO_ELIMINADO|id|nombre|motivo
     */
    public static final String GRUPO_RESPONDER = "GRUPO_RESPONDER";
    /**
     * GRUPO_INVITACIONES|usuario  (mis invitaciones pendientes, tambien las que llegaron estando desconectado)
     *   -> OK|GRUPO_INVITACIONES|id|nombre|invitadoPor|id|nombre|invitadoPor...
     */
    public static final String GRUPO_INVITACIONES = "GRUPO_INVITACIONES";
    // --- Mensajeria e historial ---
    /**
     * GRUPO_MENSAJE|usuario|id|texto   (solo integrantes, texto de 1 a MAX_MENSAJE)
     *   -> OK|GRUPO_MENSAJE|id|texto
     * A los demas integrantes conectados: GRUPO_MENSAJE|emisor|id|texto
     * (los desconectados lo ven en el historial y como pendiente al entrar)
     */
    public static final String GRUPO_MENSAJE = "GRUPO_MENSAJE";
    /**
     * GRUPO_HISTORIAL|usuario|id   (todo desde la creacion; tambien lo marca como leido)
     *   -> OK|GRUPO_HISTORIAL|id|emisor|texto|hora|emisor|texto|hora...
     */
    public static final String GRUPO_HISTORIAL = "GRUPO_HISTORIAL";
    /** GRUPO_LEIDO|usuario|id -> OK|GRUPO_LEIDO|id  (el chat estaba abierto cuando llego un mensaje) */
    public static final String GRUPO_LEIDO = "GRUPO_LEIDO";
    /** GRUPO_PENDIENTES|usuario -> OK|GRUPO_PENDIENTES|id:n,id:n  (mensajes sin leer por grupo) */
    public static final String GRUPO_PENDIENTES = "GRUPO_PENDIENTES";

    // --- Lista de mis grupos (comun para todos) ---
    /** GRUPO_LISTA|usuario -> OK|GRUPO_LISTA|id|nombre|rol|id|nombre|rol... */
    public static final String GRUPO_LISTA = "GRUPO_LISTA";

    // --- Administracion de integrantes ---
    /**
     * GRUPO_INTEGRANTES|usuario|id
     *   -> OK|GRUPO_INTEGRANTES|id|nombre|ana:ADMIN:1,beto:MIEMBRO:0|carla:1,dani:0
     *      (integrantes usuario:rol:conectado , invitados pendientes usuario:conectado)
     */
    public static final String GRUPO_INTEGRANTES = "GRUPO_INTEGRANTES";
    /**
     * GRUPO_AGREGAR|usuario|id|invitado   (solo el creador del grupo)
     *   -> OK|GRUPO_AGREGAR|id|invitado
     * Al invitado: EVENTO|GRUPO_INVITACION|id|nombre|quienInvita
     */
    public static final String GRUPO_AGREGAR = "GRUPO_AGREGAR";
    /**
     * GRUPO_SALIR|usuario|id
     *   -> OK|GRUPO_SALIR|id|nombre|1 si el grupo se elimino (salio el creador o quedo con menos de 3), 0 si sigue
     */
    public static final String GRUPO_SALIR = "GRUPO_SALIR";

    // Eventos de grupo
    /** EVENTO|GRUPO_INVITACION|id|nombre|quienInvita */
    public static final String GRUPO_INVITACION = "GRUPO_INVITACION";
    /** EVENTO|GRUPO_INTEGRANTE|id|usuario|INVITADO, ENTRO, RECHAZO o SALIO */
    public static final String GRUPO_INTEGRANTE = "GRUPO_INTEGRANTE";
    /** EVENTO|GRUPO_ELIMINADO|id|nombre|motivo */
    public static final String GRUPO_ELIMINADO = "GRUPO_ELIMINADO";

    // Valores del 4o campo de EVENTO|GRUPO_INTEGRANTE
    public static final String INVITADO = "INVITADO";
    public static final String ENTRO = "ENTRO";
    public static final String RECHAZO = "RECHAZO";
    public static final String SALIO = "SALIO";

    /** Regla del profe: un grupo necesita minimo 3 personas (las invitaciones pendientes cuentan). */
    public static final int MIN_INTEGRANTES_GRUPO = 3;

    // ---------------- Valores que se repiten en los campos ----------------
    public static final String TEMPORAL = "TEMPORAL";
    public static final String AMIGO = "AMIGO";
    public static final String ACEPTA = "ACEPTA";
    public static final String RECHAZA = "RECHAZA";
    public static final String CONECTADO = "1";
    public static final String DESCONECTADO = "0";

    // =====================================================================
    //  ARMAR: de datos a cadena
    // =====================================================================

    /**
     * Arma la cadena que se envía por el socket.
     * Ejemplo: armar("LOGIN", "ana", "cacahuate")  ->  "LOGIN|ana|cacahuate"
     */
    public static String armar(String accion, String... campos) {
        if (accion == null || accion.isEmpty()) {
            throw new IllegalArgumentException("La acción no puede estar vacía");
        }
        StringBuilder sb = new StringBuilder(accion);
        for (String campo : campos) {
            sb.append(SEPARADOR).append(escapar(campo == null ? "" : campo));
        }
        return sb.toString();
    }

    /** Atajo para el servidor: ok("LOGIN") -> "OK|LOGIN" */
    public static String ok(String accion, String... datos) {
        return armar(OK, unir(accion, datos));
    }

    /** Atajo para el servidor: error("LOGIN", "contraseña incorrecta") -> "ERROR|LOGIN|contraseña incorrecta" */
    public static String error(String accion, String motivo) {
        return armar(ERROR, accion, motivo);
    }

    /** Atajo para el servidor: evento("ESTADO", "ana", "1") -> "EVENTO|ESTADO|ana|1" */
    public static String evento(String tipo, String... datos) {
        return armar(EVENTO, unir(tipo, datos));
    }

    // =====================================================================
    //  LEER: de cadena a datos
    // =====================================================================

    /**
     * Lee una línea recibida y la separa en acción y campos.
     * Ejemplo: leer("LOGIN|ana|cacahuate") -> accion "LOGIN", campos ["ana", "cacahuate"]
     */
    public static Peticion leer(String linea) {
        if (linea == null || linea.isEmpty()) {
            throw new IllegalArgumentException("Se recibió una línea vacía");
        }
        List<String> partes = new ArrayList<>();
        StringBuilder actual = new StringBuilder();

        for (int i = 0; i < linea.length(); i++) {
            char c = linea.charAt(i);
            if (c == ESCAPE && i + 1 < linea.length()) {
                // Carácter escapado: se toma literal el siguiente.
                char siguiente = linea.charAt(++i);
                if (siguiente == 'n') {
                    actual.append('\n');
                } else {
                    actual.append(siguiente); // \| -> |   y   \\ -> \
                }
            } else if (c == SEPARADOR) {
                partes.add(actual.toString());
                actual.setLength(0);
            } else {
                actual.append(c);
            }
        }
        partes.add(actual.toString());

        String accion = partes.remove(0);
        return new Peticion(accion, partes);
    }

    // =====================================================================
    //  ESCAPAR: para que un "|" o un salto de línea dentro de un texto no rompa la cadena
    // =====================================================================

    /** "hola|adiós" -> "hola\|adiós"   y   salto de línea -> "\n" */
    public static String escapar(String texto) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < texto.length(); i++) {
            char c = texto.charAt(i);
            if (c == ESCAPE) {
                sb.append("\\\\");
            } else if (c == SEPARADOR) {
                sb.append("\\|");
            } else if (c == '\n') {
                sb.append("\\n");
            } else if (c != '\r') {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    // =====================================================================
    //  LISTA DE USUARIOS: "ana:1,beto:0"
    // =====================================================================

    /** Convierte la lista en "ana:1,beto:0" para la respuesta de USUARIOS. */
    public static String armarListaUsuarios(List<Usuario> usuarios) {
        StringBuilder sb = new StringBuilder();
        for (Usuario u : usuarios) {
            if (sb.length() > 0) sb.append(',');
            sb.append(u.getNombre()).append(':').append(u.isConectado() ? CONECTADO : DESCONECTADO);
        }
        return sb.toString();
    }

    /** Convierte "ana:1,beto:0" de vuelta en una lista de Usuario. */
    public static List<Usuario> leerListaUsuarios(String texto) {
        List<Usuario> lista = new ArrayList<>();
        if (texto == null || texto.isEmpty()) return lista;
        for (String par : texto.split(",")) {
            String[] datos = par.split(":");
            if (datos.length == 2) {
                lista.add(new Usuario(datos[0], CONECTADO.equals(datos[1])));
            }
        }
        return lista;
    }

    /**
     * Regla para nombres de usuario: 3 a 20 letras, números, punto o guion bajo.
     * Así nunca traen "|", ":" o "," que romperían la lista de usuarios.
     * El registro (cliente y servidor) debe usar esta validación.
     */
    public static boolean esNombreValido(String nombre) {
        return nombre != null && nombre.matches("[A-Za-z0-9._]{3,20}");
    }

    // ---------------- auxiliar interno ----------------
    private static String[] unir(String primero, String[] resto) {
        String[] todo = new String[resto.length + 1];
        todo[0] = primero;
        System.arraycopy(resto, 0, todo, 1, resto.length);
        return todo;
    }
}
