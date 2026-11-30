package com.chat.servidor.pruebas;

import com.chat.common.Protocolo;
import com.chat.servidor.ManejadorAuth;
import com.chat.servidor.ManejadorGrupos;
import com.chat.servidor.RegistroLog;
import com.chat.servidor.ServidorSocket;
import com.chat.servidor.bd.ConexionBD;
import com.chat.servidor.bd.GrupoDAO;
import com.chat.servidor.pruebas.PruebaChats.ClientePrueba;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * EQUIPO 3 - Prueba automatica de MENSAJERIA GRUPAL E HISTORIAL y de
 * RESTRICCIONES Y ELIMINACION AUTOMATICA, por sockets, con el servidor y la
 * base de datos de verdad.
 *
 * Como GRUPO_CREAR y GRUPO_RESPONDER todavia no estan, los grupos se crean y
 * las invitaciones se aceptan directo con GrupoDAO (igual que PruebaGrupos).
 *
 * Necesita MySQL encendido. Usa usuarios pgrpm_... y los borra al empezar.
 * Ejecutar: clic derecho en este archivo -> Run File.
 */
public class PruebaGruposMensajes {

    private static final int PUERTO_PRUEBA = 5059;

    static final String ANA = "pgrpm_ana";
    static final String BETO = "pgrpm_beto";
    static final String CARL = "pgrpm_carl";
    static final String DANI = "pgrpm_dani";   // invitada pendiente
    static final String EDU = "pgrpm_edu";     // integrante desconectado
    static final String FUERA = "pgrpm_fuera"; // no esta en el grupo
    static final String CLAVE = "1234";

    private static int fallos;
    private static int total;
    private static final List<String> lineasLog = new CopyOnWriteArrayList<>();

    static void revisar(String nombre, String esperado, String obtenido) {
        total++;
        boolean bien = esperado.equals(obtenido);
        System.out.println((bien ? "  OK    " : "  FALLA ") + total + ". " + nombre
                + (bien ? "" : "\n          esperaba: " + esperado + "\n          llego:    " + obtenido));
        if (!bien) fallos++;
    }

    static void revisar(String nombre, boolean condicion) {
        revisar(nombre, "true", String.valueOf(condicion));
    }

    static ClientePrueba entrar(String usuario) throws Exception {
        ClientePrueba c = new ClientePrueba(PUERTO_PRUEBA);
        c.enviar(Protocolo.REGISTRO, usuario, CLAVE, usuario + "@mail.com", "p", "r");
        c.esperar("OK|REGISTRO", "ERROR|REGISTRO");
        c.enviar(Protocolo.LOGIN, usuario, CLAVE);
        String r = c.esperar("OK|LOGIN", "ERROR|LOGIN");
        if (!("OK|LOGIN|" + usuario).equals(r)) throw new IllegalStateException("No entro " + usuario + ": " + r);
        return c;
    }

    static String mensaje(ClientePrueba c, String usuario, String id, String texto) throws Exception {
        c.enviar(Protocolo.GRUPO_MENSAJE, usuario, id, texto);
        return c.esperar("OK|GRUPO_MENSAJE", "ERROR|GRUPO_MENSAJE");
    }

    static String historial(ClientePrueba c, String usuario, String id) throws Exception {
        c.enviar(Protocolo.GRUPO_HISTORIAL, usuario, id);
        return c.esperar("OK|GRUPO_HISTORIAL", "ERROR|GRUPO_HISTORIAL");
    }

    static int contar(String sql) throws Exception {
        try (Connection con = ConexionBD.obtener(); Statement st = con.createStatement();
             ResultSet rs = st.executeQuery(sql)) {
            return rs.next() ? rs.getInt(1) : -1;
        }
    }

    public static void main(String[] args) throws Exception {
        RegistroLog consola = mensaje -> {
            lineasLog.add(mensaje);
            System.out.println("    [log] " + mensaje);
        };
        if (!ConexionBD.inicializar(consola)) {
            System.out.println("Enciende MySQL y vuelve a correr la prueba.");
            System.exit(1);
        }
        try (Connection con = ConexionBD.obtener(); Statement st = con.createStatement()) {
            st.executeUpdate("DELETE FROM usuarios WHERE usuario LIKE 'pgrpm\\_%'");
        }

        ServidorSocket servidor = new ServidorSocket(PUERTO_PRUEBA, consola);
        servidor.getDespachador().registrar(new ManejadorAuth());
        servidor.getDespachador().registrar(new ManejadorGrupos());
        servidor.iniciar();

        GrupoDAO dao = new GrupoDAO();
        ClientePrueba ana = entrar(ANA);
        ClientePrueba beto = entrar(BETO);
        ClientePrueba carl = entrar(CARL);
        ClientePrueba dani = entrar(DANI);
        ClientePrueba fuera = entrar(FUERA);
        ClientePrueba eduTmp = entrar(EDU);
        eduTmp.enviar(Protocolo.LOGOUT, EDU);
        Thread.sleep(300);

        // ana (creadora), beto, carl y edu integrantes; dani invitada sin responder
        int g = dao.crearGrupo("Chat | ñ", ANA, Arrays.asList(BETO, CARL, EDU, DANI));
        for (String u : new String[]{BETO, CARL, EDU}) dao.aceptarInvitacion(g, u);
        String id = String.valueOf(g);

        System.out.println("\n--- Mensajeria grupal ---");
        revisar("ana escribe en el grupo", Protocolo.ok(Protocolo.GRUPO_MENSAJE, id, "hola a todos"),
                mensaje(ana, ANA, id, "hola a todos"));
        String paquete = Protocolo.armar(Protocolo.GRUPO_MENSAJE, ANA, id, "hola a todos");
        revisar("a beto le llega en vivo", paquete, beto.esperar("GRUPO_MENSAJE|"));
        revisar("a carl le llega en vivo", paquete, carl.esperar("GRUPO_MENSAJE|"));
        revisar("ana no recibe su propio mensaje de vuelta", ana.nadaDe("GRUPO_MENSAJE|"));
        revisar("dani (invitada pendiente) no lo recibe", dani.nadaDe("GRUPO_MENSAJE|"));
        revisar("alguien de fuera no lo recibe", fuera.nadaDe("GRUPO_MENSAJE|"));
        revisar("el log del servidor muestra el texto y a quien se entrego",
                lineasLog.stream().anyMatch(l -> l.contains("hola a todos") && l.contains("entregado a:")
                        && l.contains(BETO) && l.contains("pendiente para: " + EDU)));

        String especial = "a|b \\ c ñ á";
        revisar("caracteres especiales en el OK", Protocolo.ok(Protocolo.GRUPO_MENSAJE, id, especial),
                mensaje(beto, BETO, id, especial));
        revisar("caracteres especiales intactos al llegar",
                Protocolo.armar(Protocolo.GRUPO_MENSAJE, BETO, id, especial), ana.esperar("GRUPO_MENSAJE|"));
        carl.esperar("GRUPO_MENSAJE|");

        String de500 = "x".repeat(Protocolo.MAX_MENSAJE);
        revisar("mensaje de exactamente 500 caracteres se acepta",
                Protocolo.ok(Protocolo.GRUPO_MENSAJE, id, de500), mensaje(carl, CARL, id, de500));
        ana.esperar("GRUPO_MENSAJE|");
        beto.esperar("GRUPO_MENSAJE|");

        System.out.println("\n--- Restricciones de mensajeria ---");
        revisar("vacio", "ERROR|GRUPO_MENSAJE|El mensaje no puede estar vacio|" + id, mensaje(ana, ANA, id, ""));
        revisar("solo espacios", "ERROR|GRUPO_MENSAJE|El mensaje no puede estar vacio|" + id,
                mensaje(ana, ANA, id, "    "));
        revisar("501 caracteres",
                "ERROR|GRUPO_MENSAJE|El mensaje es demasiado largo (maximo 500 caracteres)|" + id,
                mensaje(ana, ANA, id, de500 + "y"));
        revisar("invitada pendiente no puede escribir",
                "ERROR|GRUPO_MENSAJE|Primero acepta la invitacion para escribir en este grupo|" + id,
                mensaje(dani, DANI, id, "puedo?"));
        revisar("alguien de fuera no puede escribir",
                "ERROR|GRUPO_MENSAJE|No eres integrante de este grupo|" + id,
                mensaje(fuera, FUERA, id, "hola"));
        revisar("no se puede escribir en nombre de otro",
                "ERROR|GRUPO_MENSAJE|No puedes hacer esto en nombre de otro usuario|" + id,
                mensaje(beto, ANA, id, "soy ana"));
        revisar("id que no es numero", "ERROR|GRUPO_MENSAJE|El id del grupo no es valido|abc",
                mensaje(ana, ANA, "abc", "hola"));
        revisar("grupo que no existe", "ERROR|GRUPO_MENSAJE|El grupo ya no existe|999999",
                mensaje(ana, ANA, "999999", "hola"));
        ana.enviar(Protocolo.GRUPO_MENSAJE, ANA, id);
        revisar("peticion incompleta", "ERROR|GRUPO_MENSAJE|Faltan datos|" + id,
                ana.esperar("OK|GRUPO_MENSAJE", "ERROR|GRUPO_MENSAJE"));
        revisar("los rechazados no se guardaron (solo hay 3)",
                contar("SELECT COUNT(*) FROM mensajes_grupo WHERE grupo_id = " + g) == 3);

        System.out.println("\n--- Historial ---");
        String esperado = Protocolo.ok(Protocolo.GRUPO_HISTORIAL, id);
        String h = historial(beto, BETO, id);
        revisar("beto recibe el historial completo y en orden", h != null
                && h.startsWith(esperado + "|" + ANA + "|hola a todos|")
                && h.contains("|" + BETO + "|" + Protocolo.escapar(especial) + "|")
                && h.contains("|" + CARL + "|" + de500 + "|"));
        revisar("la invitada pendiente no ve el historial",
                "ERROR|GRUPO_HISTORIAL|No eres integrante de este grupo|" + id, historial(dani, DANI, id));
        revisar("alguien de fuera no ve el historial",
                "ERROR|GRUPO_HISTORIAL|No eres integrante de este grupo|" + id, historial(fuera, FUERA, id));

        dao.aceptarInvitacion(g, DANI);
        String hDani = historial(dani, DANI, id);
        revisar("quien entra despues ve TODO el historial desde la creacion",
                hDani != null && hDani.startsWith(esperado + "|" + ANA + "|hola a todos|"));

        System.out.println("\n--- Pendientes (integrante desconectado) ---");
        ClientePrueba edu = entrar(EDU);
        edu.enviar(Protocolo.GRUPO_PENDIENTES, EDU);
        revisar("edu entra y tiene 3 mensajes pendientes en el grupo",
                Protocolo.ok(Protocolo.GRUPO_PENDIENTES, id + ":3"), edu.esperar("OK|GRUPO_PENDIENTES"));
        historial(edu, EDU, id);
        edu.enviar(Protocolo.GRUPO_PENDIENTES, EDU);
        revisar("al abrir el historial ya no tiene pendientes",
                "OK|GRUPO_PENDIENTES|", edu.esperar("OK|GRUPO_PENDIENTES"));
        historial(ana, ANA, id);           // ana se pone al dia...
        mensaje(ana, ANA, id, "otro");     // ...y luego escribe ella
        carl.esperar("GRUPO_MENSAJE|");
        carl.enviar(Protocolo.GRUPO_LEIDO, CARL, id);
        revisar("GRUPO_LEIDO responde OK", Protocolo.ok(Protocolo.GRUPO_LEIDO, id), carl.esperar("OK|GRUPO_LEIDO"));
        carl.enviar(Protocolo.GRUPO_PENDIENTES, CARL);
        revisar("tras GRUPO_LEIDO carl no tiene pendientes", "OK|GRUPO_PENDIENTES|",
                carl.esperar("OK|GRUPO_PENDIENTES"));
        ana.enviar(Protocolo.GRUPO_PENDIENTES, ANA);
        revisar("los mensajes propios no cuentan como pendientes", "OK|GRUPO_PENDIENTES|",
                ana.esperar("OK|GRUPO_PENDIENTES"));

        System.out.println("\n--- Eliminacion automatica: el chat se borra con el grupo ---");
        int g2 = dao.crearGrupo("Tres", ANA, Arrays.asList(BETO, CARL));
        dao.aceptarInvitacion(g2, BETO);
        dao.aceptarInvitacion(g2, CARL);
        String id2 = String.valueOf(g2);
        mensaje(ana, ANA, id2, "mensaje que se va a borrar");
        beto.esperar("GRUPO_MENSAJE|");
        carl.esperar("GRUPO_MENSAJE|");
        beto.enviar(Protocolo.GRUPO_SALIR, BETO, id2);
        revisar("beto sale y el grupo de 3 se elimina",
                Protocolo.ok(Protocolo.GRUPO_SALIR, id2, "Tres", "1"),
                beto.esperar("OK|GRUPO_SALIR", "ERROR|GRUPO_SALIR"));
        revisar("carl recibe el aviso de eliminacion", carl.esperar("EVENTO|GRUPO_ELIMINADO") != null);
        revisar("los mensajes del grupo se borraron de la BD",
                contar("SELECT COUNT(*) FROM mensajes_grupo WHERE grupo_id = " + g2) == 0);
        revisar("escribir en el grupo eliminado", "ERROR|GRUPO_MENSAJE|El grupo ya no existe|" + id2,
                mensaje(carl, CARL, id2, "sigue?"));
        revisar("pedir historial del grupo eliminado", "ERROR|GRUPO_HISTORIAL|El grupo ya no existe|" + id2,
                historial(carl, CARL, id2));

        System.out.println("\n--- Eliminacion automatica al arrancar el servidor ---");
        int chico = dao.crearGrupo("Incompleto", ANA, Arrays.asList(BETO));       // 2 personas
        int vacio = dao.crearGrupo("Vacio", ANA, Arrays.asList(BETO, CARL));
        try (Connection con = ConexionBD.obtener(); Statement st = con.createStatement()) {
            st.executeUpdate("DELETE FROM grupo_miembros WHERE grupo_id = " + vacio); // 0 personas
        }
        int completo = dao.crearGrupo("Completo", ANA, Arrays.asList(BETO, CARL)); // 3 (2 pendientes)
        new ManejadorGrupos().limpiarGruposIncompletos(consola);
        revisar("se borro el grupo con 2 personas", !dao.existeGrupo(chico));
        revisar("se borro el grupo sin nadie", !dao.existeGrupo(vacio));
        revisar("el grupo con 3 (contando pendientes) sigue", dao.existeGrupo(completo));
        revisar("el grupo principal sigue", dao.existeGrupo(g));
        revisar("quedo anotado en el log",
                lineasLog.stream().anyMatch(l -> l.contains("\"Incompleto\"") && l.contains("al arrancar")));

        servidor.detener();
        System.out.println("\n" + (fallos == 0 ? "TODO BIEN: " + total + " pruebas"
                : "FALLARON " + fallos + " de " + total + " pruebas"));
        System.exit(fallos == 0 ? 0 : 1);
    }
}
