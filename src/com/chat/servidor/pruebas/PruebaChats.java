package com.chat.servidor.pruebas;

import com.chat.cliente.ConexionServidor;
import com.chat.common.Peticion;
import com.chat.common.Protocolo;
import com.chat.servidor.ManejadorAccion;
import com.chat.servidor.ManejadorAuth;
import com.chat.servidor.ManejadorChats;
import com.chat.servidor.RegistroLog;
import com.chat.servidor.ServidorSocket;
import com.chat.servidor.bd.ConexionBD;

import java.sql.Connection;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * EQUIPO 2 - Prueba automatica de chats temporales, amistades y chats de amigos,
 * incluyendo las validaciones (lo que el profe va a intentar romper).
 *
 * Necesita MySQL encendido en XAMPP. Usa usuarios pchat_... y los borra al empezar.
 * Ejecutar: clic derecho en este archivo -> Run File.
 */
public class PruebaChats {

    private static final int PUERTO_PRUEBA = 5057;

    static final String ANA = "pchat_ana";
    static final String BETO = "pchat_beto";
    static final String CARL = "pchat_carl";
    static final String CLAVE = "1234";

    private static int fallos;
    private static int total;

    // =====================================================================
    //  Cliente de prueba: guarda todo lo que le llega
    // =====================================================================

    public static class ClientePrueba {
        public final ConexionServidor conexion = new ConexionServidor();
        final BlockingQueue<String> recibido = new LinkedBlockingQueue<>();
        final List<String> apartados = new ArrayList<>();

        public ClientePrueba(int puerto) throws Exception {
            conexion.setEscucha(new ConexionServidor.Escucha() {
                @Override
                public void alRecibir(Peticion peticion) {
                    recibido.add(peticion.toString());
                }

                @Override
                public void alDesconectar() {
                }
            });
            conexion.conectar("127.0.0.1", puerto);
        }

        public void enviar(String accion, String... campos) {
            conexion.enviar(accion, campos);
        }

        /**
         * La siguiente linea que empiece con alguno de los prefijos. Las demas
         * (por ejemplo EVENTO|ESTADO de otros usuarios) se apartan sin perderse.
         */
        public String esperar(String... prefijos) throws InterruptedException {
            for (Iterator<String> it = apartados.iterator(); it.hasNext(); ) {
                String l = it.next();
                if (empiezaCon(l, prefijos)) {
                    it.remove();
                    return l;
                }
            }
            long limite = System.currentTimeMillis() + 3000;
            while (true) {
                long resta = limite - System.currentTimeMillis();
                if (resta <= 0) return null;
                String l = recibido.poll(resta, TimeUnit.MILLISECONDS);
                if (l == null) return null;
                if (empiezaCon(l, prefijos)) return l;
                apartados.add(l);
            }
        }

        /** true si NO llega nada con ese prefijo en medio segundo. */
        public boolean nadaDe(String prefijo) throws InterruptedException {
            Thread.sleep(500);
            for (String l : apartados) if (l.startsWith(prefijo)) return false;
            for (String l : recibido) if (l.startsWith(prefijo)) return false;
            return true;
        }

        private static boolean empiezaCon(String l, String[] prefijos) {
            for (String p : prefijos) if (l.startsWith(p)) return true;
            return false;
        }
    }

    static void revisar(String nombre, String esperado, String obtenido) {
        total++;
        boolean bien = esperado.equals(obtenido);
        System.out.println((bien ? "  OK    " : "  FALLA ") + nombre
                + (bien ? "" : "\n          esperaba: " + esperado + "\n          llego:    " + obtenido));
        if (!bien) fallos++;
    }

    static void revisar(String nombre, boolean condicion) {
        revisar(nombre, "true", String.valueOf(condicion));
    }

    // =====================================================================
    //  Escenarios (los mismos con base de datos real o falsa)
    // =====================================================================

    /** Devuelve cuantas pruebas fallaron. */
    public static int correr(int puerto, RegistroLog log, ManejadorAccion auth, ManejadorChats chats,
                             boolean registrarUsuarios) throws Exception {
        fallos = 0;
        total = 0;
        ServidorSocket servidor = new ServidorSocket(puerto, log);
        servidor.getDespachador().registrar(auth);
        servidor.getDespachador().registrar(chats);
        servidor.iniciar();

        ClientePrueba ana = new ClientePrueba(puerto);
        ClientePrueba beto = new ClientePrueba(puerto);
        ClientePrueba carl = new ClientePrueba(puerto);

        // ---------- sin sesion no se puede nada ----------
        ana.enviar(Protocolo.MENSAJE, ANA, BETO, Protocolo.TEMPORAL, "hola");
        revisar("0. sin iniciar sesion no se puede mandar mensajes",
                "ERROR|MENSAJE|Debes iniciar sesion primero", ana.esperar("ERROR|MENSAJE"));

        if (registrarUsuarios) {
            ana.enviar(Protocolo.REGISTRO, ANA, CLAVE, "a@mail.com", "p", "r");
            ana.esperar("OK|REGISTRO", "ERROR|REGISTRO");
            beto.enviar(Protocolo.REGISTRO, BETO, CLAVE, "b@mail.com", "p", "r");
            beto.esperar("OK|REGISTRO", "ERROR|REGISTRO");
            carl.enviar(Protocolo.REGISTRO, CARL, CLAVE, "c@mail.com", "p", "r");
            carl.esperar("OK|REGISTRO", "ERROR|REGISTRO");
        }
        ana.enviar(Protocolo.LOGIN, ANA, CLAVE);
        revisar("login ana", "OK|LOGIN|" + ANA, ana.esperar("OK|LOGIN", "ERROR|LOGIN"));
        beto.enviar(Protocolo.LOGIN, BETO, CLAVE);
        revisar("login beto", "OK|LOGIN|" + BETO, beto.esperar("OK|LOGIN", "ERROR|LOGIN"));
        carl.enviar(Protocolo.LOGIN, CARL, CLAVE);
        revisar("login carl", "OK|LOGIN|" + CARL, carl.esperar("OK|LOGIN", "ERROR|LOGIN"));

        System.out.println("\n--- Chat temporal ---");
        ana.enviar(Protocolo.MENSAJE, ANA, BETO, Protocolo.TEMPORAL, "hola temporal");
        revisar("1. beto recibe el mensaje temporal",
                "MENSAJE|" + ANA + "|" + BETO + "|TEMPORAL|hola temporal", beto.esperar("MENSAJE|"));
        revisar("2. ana recibe la confirmacion",
                "OK|MENSAJE|" + BETO + "|TEMPORAL|hola temporal", ana.esperar("OK|MENSAJE", "ERROR|MENSAJE"));
        revisar("3. carl NO recibe mensajes ajenos", carl.nadaDe("MENSAJE|"));

        ana.enviar(Protocolo.MENSAJE, ANA, BETO, Protocolo.TEMPORAL, "a|b\\c ñ ¿qué?");
        revisar("4. caracteres especiales (| \\ ñ acentos) llegan intactos",
                "MENSAJE|" + ANA + "|" + BETO + "|TEMPORAL|a\\|b\\\\c ñ ¿qué?", beto.esperar("MENSAJE|"));
        ana.esperar("OK|MENSAJE");

        System.out.println("\n--- Validaciones de mensajes ---");
        ana.enviar(Protocolo.MENSAJE, ANA, ANA, Protocolo.TEMPORAL, "yo");
        revisar("5. no puedes escribirte a ti mismo",
                "ERROR|MENSAJE|No puedes enviarte mensajes a ti mismo|" + ANA + "|TEMPORAL",
                ana.esperar("ERROR|MENSAJE", "OK|MENSAJE"));
        ana.enviar(Protocolo.MENSAJE, ANA, BETO, Protocolo.TEMPORAL, "    ");
        revisar("6. mensaje vacio o solo espacios",
                "ERROR|MENSAJE|El mensaje no puede estar vacio|" + BETO + "|TEMPORAL",
                ana.esperar("ERROR|MENSAJE", "OK|MENSAJE"));
        ana.enviar(Protocolo.MENSAJE, ANA, BETO, Protocolo.TEMPORAL, "x".repeat(Protocolo.MAX_MENSAJE + 1));
        revisar("7. mensaje de mas de " + Protocolo.MAX_MENSAJE + " caracteres",
                "ERROR|MENSAJE|El mensaje es demasiado largo (maximo " + Protocolo.MAX_MENSAJE
                        + " caracteres)|" + BETO + "|TEMPORAL",
                ana.esperar("ERROR|MENSAJE", "OK|MENSAJE"));
        ana.enviar(Protocolo.MENSAJE, ANA, BETO, Protocolo.TEMPORAL, "x".repeat(Protocolo.MAX_MENSAJE));
        revisar("8. mensaje de exactamente " + Protocolo.MAX_MENSAJE + " si pasa",
                "OK|MENSAJE|" + BETO + "|TEMPORAL|" + "x".repeat(Protocolo.MAX_MENSAJE),
                ana.esperar("ERROR|MENSAJE", "OK|MENSAJE"));
        beto.esperar("MENSAJE|");
        ana.enviar(Protocolo.MENSAJE, ANA, "pchat_nadie", Protocolo.TEMPORAL, "hola");
        revisar("9. usuario que no existe",
                "ERROR|MENSAJE|El usuario pchat_nadie no existe|pchat_nadie|TEMPORAL",
                ana.esperar("ERROR|MENSAJE", "OK|MENSAJE"));
        ana.enviar(Protocolo.MENSAJE, ANA, BETO, "GRUPAL", "hola");
        revisar("10. tipo de chat invalido",
                "ERROR|MENSAJE|Tipo de chat invalido: GRUPAL|" + BETO + "|GRUPAL",
                ana.esperar("ERROR|MENSAJE", "OK|MENSAJE"));
        ana.enviar(Protocolo.MENSAJE, BETO, CARL, Protocolo.TEMPORAL, "soy beto");
        revisar("11. no puedes mandar mensajes en nombre de otro",
                "ERROR|MENSAJE|No puedes enviar mensajes en nombre de otro usuario|" + CARL + "|TEMPORAL",
                ana.esperar("ERROR|MENSAJE", "OK|MENSAJE"));
        ana.enviar(Protocolo.MENSAJE, ANA, BETO);
        revisar("12. peticion incompleta",
                "ERROR|MENSAJE|Faltan datos del mensaje|" + BETO + "|",
                ana.esperar("ERROR|MENSAJE", "OK|MENSAJE"));
        ana.enviar(Protocolo.MENSAJE, ANA, BETO, Protocolo.AMIGO, "hola amigo");
        revisar("13. chat de amigos con alguien que NO es tu amigo",
                "ERROR|MENSAJE|" + BETO + " ya no esta en tu lista de amigos|" + BETO + "|AMIGO",
                ana.esperar("ERROR|MENSAJE", "OK|MENSAJE"));

        System.out.println("\n--- Solicitudes de amistad ---");
        ana.enviar(Protocolo.AMISTAD_SOLICITAR, ANA, ANA);
        revisar("14. solicitud a ti mismo",
                "ERROR|AMISTAD_SOLICITAR|No puedes hacer esto contigo mismo", ana.esperar("ERROR|AMISTAD", "OK|AMISTAD"));
        ana.enviar(Protocolo.AMISTAD_SOLICITAR, ANA, "pchat_nadie");
        revisar("15. solicitud a usuario inexistente",
                "ERROR|AMISTAD_SOLICITAR|El usuario pchat_nadie no existe", ana.esperar("ERROR|AMISTAD", "OK|AMISTAD"));
        ana.enviar(Protocolo.AMISTAD_SOLICITAR, ANA, "x");
        revisar("16. nombre de usuario invalido",
                "ERROR|AMISTAD_SOLICITAR|El nombre de usuario no es valido", ana.esperar("ERROR|AMISTAD", "OK|AMISTAD"));
        ana.enviar(Protocolo.AMISTAD_SOLICITAR, CARL, BETO);
        revisar("17. solicitud en nombre de otro",
                "ERROR|AMISTAD_SOLICITAR|No puedes hacer esto en nombre de otro usuario",
                ana.esperar("ERROR|AMISTAD", "OK|AMISTAD"));

        ana.enviar(Protocolo.AMISTAD_SOLICITAR, ANA, BETO);
        revisar("18. ana invita a beto", "OK|AMISTAD_SOLICITAR|" + BETO, ana.esperar("ERROR|AMISTAD", "OK|AMISTAD"));
        revisar("19. a beto le llega la invitacion", "EVENTO|AMISTAD_SOLICITUD|" + ANA,
                beto.esperar("EVENTO|AMISTAD"));
        ana.enviar(Protocolo.AMISTAD_SOLICITAR, ANA, BETO);
        revisar("20. invitacion repetida",
                "ERROR|AMISTAD_SOLICITAR|Ya le enviaste una solicitud a " + BETO + ". Espera a que responda",
                ana.esperar("ERROR|AMISTAD", "OK|AMISTAD"));
        beto.enviar(Protocolo.AMISTAD_SOLICITAR, BETO, ANA);
        revisar("21. invitacion cruzada (beto invita a quien ya lo invito)",
                "ERROR|AMISTAD_SOLICITAR|" + ANA + " ya te envio una solicitud. Aceptala en Amigos > Solicitudes",
                beto.esperar("ERROR|AMISTAD", "OK|AMISTAD"));
        ana.enviar(Protocolo.AMISTAD_ENVIADAS, ANA);
        revisar("22. ana ve su solicitud enviada", "OK|AMISTAD_ENVIADAS|" + BETO, ana.esperar("OK|AMISTAD_ENVIADAS"));
        beto.enviar(Protocolo.AMISTAD_SOLICITUDES, BETO);
        revisar("23. beto ve la solicitud recibida", "OK|AMISTAD_SOLICITUDES|" + ANA,
                beto.esperar("OK|AMISTAD_SOLICITUDES"));

        ana.enviar(Protocolo.AMISTAD_CANCELAR, ANA, BETO);
        revisar("24. ana cancela su solicitud", "OK|AMISTAD_CANCELAR|" + BETO, ana.esperar("ERROR|AMISTAD", "OK|AMISTAD"));
        revisar("25. a beto le avisan que se cancelo", "EVENTO|AMISTAD_CANCELADA|" + ANA,
                beto.esperar("EVENTO|AMISTAD"));
        beto.enviar(Protocolo.AMISTAD_RESPONDER, BETO, ANA, Protocolo.ACEPTA);
        revisar("26. aceptar una solicitud ya cancelada",
                "ERROR|AMISTAD_RESPONDER|Ya no hay una solicitud pendiente de " + ANA + " (pudo haberla cancelado)",
                beto.esperar("ERROR|AMISTAD", "OK|AMISTAD"));

        ana.enviar(Protocolo.AMISTAD_SOLICITAR, ANA, BETO);
        ana.esperar("OK|AMISTAD");
        beto.esperar("EVENTO|AMISTAD");
        beto.enviar(Protocolo.AMISTAD_RESPONDER, BETO, ANA, "QUIZAS");
        revisar("27. respuesta invalida", "ERROR|AMISTAD_RESPONDER|Respuesta invalida: QUIZAS",
                beto.esperar("ERROR|AMISTAD", "OK|AMISTAD"));
        beto.enviar(Protocolo.AMISTAD_RESPONDER, BETO, ANA, Protocolo.RECHAZA);
        revisar("28. beto rechaza", "OK|AMISTAD_RESPONDER|" + ANA + "|RECHAZA", beto.esperar("ERROR|AMISTAD", "OK|AMISTAD"));
        revisar("29. a ana le avisan el rechazo", "EVENTO|AMISTAD_RECHAZADA|" + BETO, ana.esperar("EVENTO|AMISTAD"));

        ana.enviar(Protocolo.AMISTAD_SOLICITAR, ANA, BETO);
        revisar("30. tras rechazo se puede volver a invitar", "OK|AMISTAD_SOLICITAR|" + BETO,
                ana.esperar("ERROR|AMISTAD", "OK|AMISTAD"));
        beto.esperar("EVENTO|AMISTAD");
        beto.enviar(Protocolo.AMISTAD_RESPONDER, BETO, ANA, Protocolo.ACEPTA);
        revisar("31. beto acepta", "OK|AMISTAD_RESPONDER|" + ANA + "|ACEPTA", beto.esperar("ERROR|AMISTAD", "OK|AMISTAD"));
        revisar("32. a ana le avisan que acepto", "EVENTO|AMISTAD_ACEPTADA|" + BETO, ana.esperar("EVENTO|AMISTAD"));
        ana.enviar(Protocolo.AMISTAD_SOLICITAR, ANA, BETO);
        revisar("33. invitar a quien ya es tu amigo", "ERROR|AMISTAD_SOLICITAR|" + BETO + " ya es tu amigo",
                ana.esperar("ERROR|AMISTAD", "OK|AMISTAD"));
        ana.enviar(Protocolo.AMIGOS_LISTA, ANA);
        revisar("34. lista de amigos de ana (beto en linea)", "OK|AMIGOS_LISTA|" + BETO + ":1",
                ana.esperar("OK|AMIGOS_LISTA"));
        ana.enviar(Protocolo.AMIGOS_LISTA, BETO);
        revisar("35. pedir la lista de amigos de otro", "ERROR|AMIGOS_LISTA|Usuario invalido",
                ana.esperar("OK|AMIGOS_LISTA", "ERROR|AMIGOS_LISTA"));
        ana.enviar(Protocolo.AMISTAD_ELIMINAR, ANA, CARL);
        revisar("36. eliminar a alguien que no es tu amigo",
                "ERROR|AMISTAD_ELIMINAR|" + CARL + " no esta en tu lista de amigos",
                ana.esperar("ERROR|AMISTAD", "OK|AMISTAD"));

        System.out.println("\n--- Chat de amigos (persistente) ---");
        ana.enviar(Protocolo.MENSAJE, ANA, BETO, Protocolo.AMIGO, "hola amigo");
        revisar("37. beto recibe en vivo", "MENSAJE|" + ANA + "|" + BETO + "|AMIGO|hola amigo",
                beto.esperar("MENSAJE|"));
        ana.esperar("OK|MENSAJE");
        beto.enviar(Protocolo.PENDIENTES_AMIGO, BETO);
        revisar("38. si beto no abrio el chat queda como no leido", "OK|PENDIENTES_AMIGO|" + ANA + ":1",
                beto.esperar("OK|PENDIENTES_AMIGO"));
        beto.enviar(Protocolo.AMIGO_LEIDO, BETO, ANA);
        beto.esperar("OK|AMIGO_LEIDO");
        beto.enviar(Protocolo.PENDIENTES_AMIGO, BETO);
        revisar("39. al leerlo ya no esta pendiente", "OK|PENDIENTES_AMIGO|", beto.esperar("OK|PENDIENTES_AMIGO"));

        System.out.println("\n--- Beto sale del sistema ---");
        beto.enviar(Protocolo.LOGOUT, BETO);
        beto.esperar("OK|LOGOUT");
        revisar("40. ana se entera de que beto salio", "EVENTO|ESTADO|" + BETO + "|0",
                ana.esperar("EVENTO|ESTADO|" + BETO + "|0"));
        ana.enviar(Protocolo.MENSAJE, ANA, BETO, Protocolo.TEMPORAL, "sigues?");
        revisar("41. chat temporal con desconectado falla",
                "ERROR|MENSAJE|" + BETO + " esta desconectado. El chat temporal ya no existe.|" + BETO + "|TEMPORAL",
                ana.esperar("ERROR|MENSAJE", "OK|MENSAJE"));
        ana.enviar(Protocolo.MENSAJE, ANA, BETO, Protocolo.AMIGO, "mensaje offline 1");
        revisar("42. a un amigo desconectado SI se le puede escribir",
                "OK|MENSAJE|" + BETO + "|AMIGO|mensaje offline 1", ana.esperar("ERROR|MENSAJE", "OK|MENSAJE"));
        ana.enviar(Protocolo.MENSAJE, ANA, BETO, Protocolo.AMIGO, "mensaje offline 2");
        ana.esperar("OK|MENSAJE");
        ana.enviar(Protocolo.AMIGOS_LISTA, ANA);
        revisar("43. en la lista de amigos beto aparece desconectado", "OK|AMIGOS_LISTA|" + BETO + ":0",
                ana.esperar("OK|AMIGOS_LISTA"));

        beto.enviar(Protocolo.LOGIN, BETO, CLAVE);
        beto.esperar("OK|LOGIN");
        beto.enviar(Protocolo.PENDIENTES_AMIGO, BETO);
        revisar("44. al volver, beto tiene 2 mensajes pendientes de ana", "OK|PENDIENTES_AMIGO|" + ANA + ":2",
                beto.esperar("OK|PENDIENTES_AMIGO"));
        beto.enviar(Protocolo.HISTORIAL_AMIGO, BETO, ANA);
        String hist = beto.esperar("OK|HISTORIAL_AMIGO", "ERROR|HISTORIAL_AMIGO");
        revisar("45. el historial conserva TODO (online y offline)", hist != null
                && hist.contains("hola amigo") && hist.contains("mensaje offline 1")
                && hist.contains("mensaje offline 2"));
        revisar("46. el historial NO incluye mensajes temporales", hist != null && !hist.contains("hola temporal"));
        beto.enviar(Protocolo.PENDIENTES_AMIGO, BETO);
        revisar("47. abrir el historial los marca como leidos", "OK|PENDIENTES_AMIGO|",
                beto.esperar("OK|PENDIENTES_AMIGO"));
        carl.enviar(Protocolo.HISTORIAL_AMIGO, CARL, ANA);
        revisar("48. carl no puede ver el historial de ana",
                "ERROR|HISTORIAL_AMIGO|" + ANA + " no es tu amigo|" + ANA,
                carl.esperar("OK|HISTORIAL_AMIGO", "ERROR|HISTORIAL_AMIGO"));

        System.out.println("\n--- Eliminar amistad ---");
        ana.enviar(Protocolo.AMISTAD_ELIMINAR, ANA, BETO);
        revisar("49. ana elimina a beto", "OK|AMISTAD_ELIMINAR|" + BETO, ana.esperar("ERROR|AMISTAD", "OK|AMISTAD"));
        revisar("50. a beto le avisan", "EVENTO|AMISTAD_ELIMINADA|" + ANA, beto.esperar("EVENTO|AMISTAD"));
        beto.enviar(Protocolo.HISTORIAL_AMIGO, BETO, ANA);
        revisar("51. el historial ya no existe",
                "ERROR|HISTORIAL_AMIGO|" + ANA + " no es tu amigo|" + ANA,
                beto.esperar("OK|HISTORIAL_AMIGO", "ERROR|HISTORIAL_AMIGO"));
        beto.enviar(Protocolo.MENSAJE, BETO, ANA, Protocolo.AMIGO, "sigo aqui?");
        revisar("52. ya no puede mandar mensajes de amigo",
                "ERROR|MENSAJE|" + ANA + " ya no esta en tu lista de amigos|" + ANA + "|AMIGO",
                beto.esperar("ERROR|MENSAJE", "OK|MENSAJE"));
        beto.enviar(Protocolo.MENSAJE, BETO, ANA, Protocolo.TEMPORAL, "pero el temporal si");
        revisar("53. el chat temporal sigue funcionando",
                "OK|MENSAJE|" + ANA + "|TEMPORAL|pero el temporal si", beto.esperar("ERROR|MENSAJE", "OK|MENSAJE"));
        ana.esperar("MENSAJE|");

        ana.enviar(Protocolo.AMISTAD_SOLICITAR, ANA, BETO);
        ana.esperar("OK|AMISTAD");
        beto.enviar(Protocolo.AMISTAD_RESPONDER, BETO, ANA, Protocolo.ACEPTA);
        beto.esperar("OK|AMISTAD");
        beto.enviar(Protocolo.HISTORIAL_AMIGO, BETO, ANA);
        revisar("54. si se vuelven amigos empiezan desde cero", "OK|HISTORIAL_AMIGO|" + ANA,
                beto.esperar("OK|HISTORIAL_AMIGO", "ERROR|HISTORIAL_AMIGO"));

        System.out.println("\n--- Desconexion brusca (cerrar la app sin cerrar sesion) ---");
        carl.conexion.cerrar();
        revisar("55. ana se entera de que carl se fue", "EVENTO|ESTADO|" + CARL + "|0",
                ana.esperar("EVENTO|ESTADO|" + CARL + "|0"));

        ana.conexion.cerrar();
        beto.conexion.cerrar();
        servidor.detener();

        System.out.println();
        System.out.println(fallos == 0 ? "TODO BIEN: " + total + " pruebas"
                : "FALLARON " + fallos + " DE " + total + " PRUEBAS");
        return fallos;
    }

    public static void main(String[] args) throws Exception {
        RegistroLog consola = mensaje -> System.out.println("    [log] " + mensaje);

        if (!ConexionBD.inicializar(consola)) {
            System.out.println("Enciende MySQL en XAMPP y vuelve a correr la prueba.");
            System.exit(1);
        }
        try (Connection con = ConexionBD.obtener(); Statement st = con.createStatement()) {
            st.executeUpdate("DELETE FROM mensajes_amigos WHERE emisor LIKE 'pchat\\_%' OR receptor LIKE 'pchat\\_%'");
            st.executeUpdate("DELETE FROM amistades WHERE usuario1 LIKE 'pchat\\_%' OR usuario2 LIKE 'pchat\\_%'");
            st.executeUpdate("DELETE FROM usuarios WHERE usuario LIKE 'pchat\\_%'");
        }

        int f = correr(PUERTO_PRUEBA, consola, new ManejadorAuth(), new ManejadorChats(), true);
        System.exit(f == 0 ? 0 : 1);
    }
}
