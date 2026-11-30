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
import java.sql.Statement;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * EQUIPO 3 - Prueba automatica de CREACION DE GRUPOS E INVITACIONES, por
 * sockets, con el servidor y la base de datos de verdad.
 *
 * Revisa las reglas que dio el profe en clase:
 *  - Minimo 3 personas por grupo y las invitaciones CUENTAN como persona
 *    (creador + 2 invitaciones = 3, ya existe el grupo).
 *  - Si alguien acepta, ve TODO el historial desde la creacion.
 *  - Si alguien rechaza y el grupo queda con menos de 3, se borra solo y se avisa.
 *  - Si rechaza y quedan 3 o mas, el grupo sigue.
 *  - Un grupo de 10 con 7 pendientes sigue siendo de 10.
 *
 * Necesita MySQL encendido. Usa usuarios pgc_... y los borra al empezar.
 * Ejecutar: clic derecho en este archivo -> Run File.
 */
public class PruebaGruposCrear {

    private static final int PUERTO_PRUEBA = 5061;

    static final String ANA = "pgc_ana";
    static final String BETO = "pgc_beto";
    static final String CARL = "pgc_carl";
    static final String DANI = "pgc_dani";   // se queda desconectada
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

    static void registrar(String usuario) throws Exception {
        ClientePrueba c = new ClientePrueba(PUERTO_PRUEBA);
        c.enviar(Protocolo.REGISTRO, usuario, CLAVE, usuario + "@mail.com", "p", "r");
        c.esperar("OK|REGISTRO", "ERROR|REGISTRO");
    }

    static ClientePrueba entrar(String usuario) throws Exception {
        registrar(usuario);
        ClientePrueba c = new ClientePrueba(PUERTO_PRUEBA);
        c.enviar(Protocolo.LOGIN, usuario, CLAVE);
        String r = c.esperar("OK|LOGIN", "ERROR|LOGIN");
        if (!("OK|LOGIN|" + usuario).equals(r)) throw new IllegalStateException("No entro " + usuario + ": " + r);
        return c;
    }

    static String crear(ClientePrueba c, String usuario, String nombre, String invitados) throws Exception {
        c.enviar(Protocolo.GRUPO_CREAR, usuario, nombre, invitados);
        return c.esperar("OK|GRUPO_CREAR", "ERROR|GRUPO_CREAR");
    }

    static String responder(ClientePrueba c, String usuario, String id, String decision) throws Exception {
        c.enviar(Protocolo.GRUPO_RESPONDER, usuario, id, decision);
        return c.esperar("OK|GRUPO_RESPONDER", "ERROR|GRUPO_RESPONDER");
    }

    /** Saca el id de OK|GRUPO_CREAR|id|nombre */
    static String idDe(String ok) {
        if (ok == null || !ok.startsWith("OK|GRUPO_CREAR|")) return "0";
        return ok.split("\\|")[2];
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
            st.executeUpdate("DELETE FROM usuarios WHERE usuario LIKE 'pgc\\_%'");
        }

        ServidorSocket servidor = new ServidorSocket(PUERTO_PRUEBA, consola);
        servidor.getDespachador().registrar(new ManejadorAuth());
        servidor.getDespachador().registrar(new ManejadorGrupos());
        servidor.iniciar();

        GrupoDAO dao = new GrupoDAO();
        ClientePrueba ana = entrar(ANA);
        ClientePrueba beto = entrar(BETO);
        ClientePrueba carl = entrar(CARL);
        registrar(DANI);
        String[] diez = new String[9];
        for (int i = 0; i < diez.length; i++) {
            diez[i] = "pgc_u" + i;
            registrar(diez[i]);
        }

        System.out.println("\n--- Validaciones al crear ---");
        revisar("sin invitados no se crea",
                "ERROR|GRUPO_CREAR|Un grupo necesita minimo 3 personas: tu y al menos 2 invitados|",
                crear(ana, ANA, "Solo", ""));
        revisar("con 1 invitado no se crea (serian 2 personas)",
                "ERROR|GRUPO_CREAR|Un grupo necesita minimo 3 personas: tu y al menos 2 invitados|",
                crear(ana, ANA, "Dos", BETO));
        revisar("el mismo invitado dos veces cuenta como uno",
                "ERROR|GRUPO_CREAR|Un grupo necesita minimo 3 personas: tu y al menos 2 invitados|",
                crear(ana, ANA, "Repetido", BETO + "," + BETO));
        revisar("no puedo invitarme a mi",
                "ERROR|GRUPO_CREAR|No puedes invitarte a ti mismo|",
                crear(ana, ANA, "Yo", ANA + "," + BETO + "," + CARL));
        revisar("invitar a alguien que no existe",
                "ERROR|GRUPO_CREAR|El usuario pgc_nadie no existe|",
                crear(ana, ANA, "Fantasma", BETO + ",pgc_nadie"));
        revisar("nombre vacio", "ERROR|GRUPO_CREAR|Escribe un nombre para el grupo|",
                crear(ana, ANA, "   ", BETO + "," + CARL));
        revisar("nombre de mas de 50 caracteres",
                "ERROR|GRUPO_CREAR|El nombre del grupo puede tener maximo 50 caracteres|",
                crear(ana, ANA, "x".repeat(51), BETO + "," + CARL));
        revisar("crear en nombre de otro",
                "ERROR|GRUPO_CREAR|No puedes hacer esto en nombre de otro usuario|",
                crear(ana, BETO, "Ajeno", CARL + "," + DANI));
        revisar("ningun intento fallido dejo grupos en la BD", dao.listarGruposDe(ANA).isEmpty());

        System.out.println("\n--- Creador + 2 invitaciones = 3: el grupo ya existe ---");
        String okCrear = crear(ana, ANA, "Equipo | ñ", BETO + "," + DANI);
        String id = idDe(okCrear);
        revisar("se crea con 2 invitados (uno desconectado)", Protocolo.ok(Protocolo.GRUPO_CREAR, id, "Equipo | ñ"), okCrear);
        revisar("beto recibe la invitacion en vivo",
                Protocolo.evento(Protocolo.GRUPO_INVITACION, id, "Equipo | ñ", ANA),
                beto.esperar("EVENTO|GRUPO_INVITACION"));
        revisar("ana es la creadora (ADMIN)", dao.esAdmin(Integer.parseInt(id), ANA));
        revisar("el grupo cuenta 3 personas (1 integrante + 2 pendientes)",
                dao.contarIntegrantes(Integer.parseInt(id)) == 1
                        && dao.listarInvitadosPendientes(Integer.parseInt(id)).size() == 2);
        ana.enviar(Protocolo.GRUPO_MENSAJE, ANA, id, "primer mensaje");
        revisar("el creador ya puede escribir aunque haya pendientes",
                "OK|GRUPO_MENSAJE|" + id + "|primer mensaje",
                ana.esperar("OK|GRUPO_MENSAJE", "ERROR|GRUPO_MENSAJE"));
        revisar("el log muestra la creacion",
                lineasLog.stream().anyMatch(l -> l.contains(ANA + " creo el grupo")));

        System.out.println("\n--- Invitaciones pendientes y aceptar ---");
        beto.enviar(Protocolo.GRUPO_INVITACIONES, BETO);
        revisar("beto ve su invitacion en la lista",
                Protocolo.ok(Protocolo.GRUPO_INVITACIONES, id, "Equipo | ñ", ANA),
                beto.esperar("OK|GRUPO_INVITACIONES"));
        revisar("respuesta invalida", "ERROR|GRUPO_RESPONDER|La respuesta debe ser ACEPTA o RECHAZA|" + id,
                responder(beto, BETO, id, "QUIZA"));
        revisar("responder un grupo al que no me invitaron",
                "ERROR|GRUPO_RESPONDER|No tienes una invitacion pendiente a este grupo|" + id,
                responder(carl, CARL, id, Protocolo.ACEPTA));
        revisar("beto acepta", Protocolo.ok(Protocolo.GRUPO_RESPONDER, id, "Equipo | ñ", Protocolo.ACEPTA, "0"),
                responder(beto, BETO, id, Protocolo.ACEPTA));
        revisar("ana recibe que beto entro", "EVENTO|GRUPO_INTEGRANTE|" + id + "|" + BETO + "|ENTRO",
                ana.esperar("EVENTO|GRUPO_INTEGRANTE"));
        beto.enviar(Protocolo.GRUPO_HISTORIAL, BETO, id);
        String hist = beto.esperar("OK|GRUPO_HISTORIAL", "ERROR|GRUPO_HISTORIAL");
        revisar("beto ve el mensaje que se mando ANTES de que aceptara",
                hist != null && hist.contains("primer mensaje"));
        revisar("aceptar dos veces", "ERROR|GRUPO_RESPONDER|Ya eres integrante de este grupo|" + id,
                responder(beto, BETO, id, Protocolo.ACEPTA));

        System.out.println("\n--- Invitacion que llego estando desconectado ---");
        ClientePrueba dani = new ClientePrueba(PUERTO_PRUEBA);
        dani.enviar(Protocolo.LOGIN, DANI, CLAVE);
        dani.esperar("OK|LOGIN", "ERROR|LOGIN");
        dani.enviar(Protocolo.GRUPO_INVITACIONES, DANI);
        revisar("dani ve la invitacion al conectarse",
                Protocolo.ok(Protocolo.GRUPO_INVITACIONES, id, "Equipo | ñ", ANA),
                dani.esperar("OK|GRUPO_INVITACIONES"));

        System.out.println("\n--- Rechazar y quedan menos de 3: se borra solo ---");
        revisar("dani rechaza (quedarian 2)", Protocolo.ok(Protocolo.GRUPO_RESPONDER, id, "Equipo | ñ", Protocolo.RECHAZA, "1"),
                responder(dani, DANI, id, Protocolo.RECHAZA));
        String eliminado = ana.esperar("EVENTO|GRUPO_ELIMINADO");
        revisar("ana recibe el aviso de que el grupo se elimino",
                eliminado != null && eliminado.startsWith("EVENTO|GRUPO_ELIMINADO|" + id + "|"));
        revisar("beto tambien recibe el aviso", beto.esperar("EVENTO|GRUPO_ELIMINADO") != null);
        revisar("el grupo ya no existe en la BD", !dao.existeGrupo(Integer.parseInt(id)));
        revisar("sus mensajes tambien se borraron",
                PruebaGruposMensajes.contar("SELECT COUNT(*) FROM mensajes_grupo WHERE grupo_id = " + id) == 0);
        revisar("responder una invitacion de un grupo borrado",
                "ERROR|GRUPO_RESPONDER|El grupo ya no existe|" + id,
                responder(carl, CARL, id, Protocolo.ACEPTA));

        System.out.println("\n--- Rechazar y quedan 3 o mas: el grupo sigue ---");
        String id2 = idDe(crear(ana, ANA, "Cuatro", BETO + "," + CARL + "," + DANI));
        revisar("carl rechaza (quedan 3)", "OK|GRUPO_RESPONDER|" + id2 + "|Cuatro|RECHAZA|0",
                responder(carl, CARL, id2, Protocolo.RECHAZA));
        revisar("el grupo sigue existiendo", dao.existeGrupo(Integer.parseInt(id2)));
        revisar("ana recibe que carl rechazo", "EVENTO|GRUPO_INTEGRANTE|" + id2 + "|" + CARL + "|RECHAZO",
                ana.esperar("EVENTO|GRUPO_INTEGRANTE|" + id2 + "|" + CARL));

        System.out.println("\n--- Grupo de 10 con 7 pendientes ---");
        String id3 = idDe(crear(ana, ANA, "Diez", String.join(",", diez)));
        int g3 = Integer.parseInt(id3);
        dao.aceptarInvitacion(g3, diez[0]);
        dao.aceptarInvitacion(g3, diez[1]);
        revisar("el grupo de 10 cuenta 10 aunque 7 no hayan aceptado",
                dao.contarIntegrantes(g3) + dao.listarInvitadosPendientes(g3).size() == 10);
        ClientePrueba u5 = new ClientePrueba(PUERTO_PRUEBA);
        u5.enviar(Protocolo.LOGIN, diez[5], CLAVE);
        u5.esperar("OK|LOGIN", "ERROR|LOGIN");
        revisar("uno de los 7 rechaza y el grupo sigue", "OK|GRUPO_RESPONDER|" + id3 + "|Diez|RECHAZA|0",
                responder(u5, diez[5], id3, Protocolo.RECHAZA));

        servidor.detener();
        System.out.println("\n" + (fallos == 0 ? "TODO BIEN: " + total + " pruebas"
                : "FALLARON " + fallos + " de " + total + " pruebas"));
        System.exit(fallos == 0 ? 0 : 1);
    }
}
