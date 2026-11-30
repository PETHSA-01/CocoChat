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
import java.util.Arrays;

/**
 * EQUIPO 3 - Prueba automatica de la ADMINISTRACION DE INTEGRANTES
 * (GRUPO_LISTA, GRUPO_INTEGRANTES, GRUPO_AGREGAR, GRUPO_SALIR) por sockets,
 * con el servidor de verdad y la base de datos de verdad.
 *
 * Para ir directo a lo que prueba este archivo, los grupos se crean y
 * las invitaciones se aceptan directo con GrupoDAO (GRUPO_CREAR y
 * GRUPO_RESPONDER se prueban en PruebaGruposCrear).
 *
 * Necesita MySQL encendido en XAMPP. Usa usuarios pgrp_... y los borra al empezar.
 * Ejecutar: clic derecho en este archivo -> Run File.
 */
public class PruebaGrupos {

    private static final int PUERTO_PRUEBA = 5058;

    static final String ANA = "pgrp_ana";
    static final String BETO = "pgrp_beto";
    static final String CARL = "pgrp_carl";
    static final String DANI = "pgrp_dani";
    static final String EDU = "pgrp_edu";
    static final String CLAVE = "1234";

    private static int fallos;
    private static int total;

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

    /** Crea el grupo con GrupoDAO y hace que los "aceptan" ya sean integrantes. */
    static int grupoListo(GrupoDAO dao, String nombre, String creador, String... aceptan) throws Exception {
        int id = dao.crearGrupo(nombre, creador, Arrays.asList(aceptan));
        for (String u : aceptan) dao.aceptarInvitacion(id, u);
        return id;
    }

    static ClientePrueba entrar(String usuario) throws Exception {
        ClientePrueba c = new ClientePrueba(PUERTO_PRUEBA);
        c.enviar(Protocolo.REGISTRO, usuario, CLAVE, usuario + "@mail.com", "p", "r");
        c.esperar("OK|REGISTRO", "ERROR|REGISTRO");
        c.enviar(Protocolo.LOGIN, usuario, CLAVE);
        revisar("login " + usuario, "OK|LOGIN|" + usuario, c.esperar("OK|LOGIN", "ERROR|LOGIN"));
        return c;
    }

    public static void main(String[] args) throws Exception {
        RegistroLog consola = mensaje -> System.out.println("    [log] " + mensaje);

        if (!ConexionBD.inicializar(consola)) {
            System.out.println("Enciende MySQL en XAMPP y vuelve a correr la prueba.");
            System.exit(1);
        }
        try (Connection con = ConexionBD.obtener(); Statement st = con.createStatement()) {
            // ON DELETE CASCADE borra sus grupos, integrantes y mensajes
            st.executeUpdate("DELETE FROM usuarios WHERE usuario LIKE 'pgrp\\_%'");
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
        // Edu se registra pero se queda DESCONECTADO
        ClientePrueba eduTmp = entrar(EDU);
        eduTmp.enviar(Protocolo.LOGOUT, EDU);
        Thread.sleep(300);

        int g1 = grupoListo(dao, "Equipo | 3", ANA, BETO, CARL);
        String id1 = String.valueOf(g1);

        System.out.println("\n--- Lista de grupos e integrantes ---");
        ana.enviar(Protocolo.GRUPO_LISTA, ANA);
        revisar("1. ana ve su grupo con rol ADMIN",
                Protocolo.ok(Protocolo.GRUPO_LISTA, id1, "Equipo | 3", "ADMIN"), ana.esperar("OK|GRUPO_LISTA"));
        dani.enviar(Protocolo.GRUPO_LISTA, DANI);
        revisar("2. dani no tiene grupos", "OK|GRUPO_LISTA", dani.esperar("OK|GRUPO_LISTA"));

        ana.enviar(Protocolo.GRUPO_INTEGRANTES, ANA, id1);
        revisar("3. integrantes con rol y conectado",
                Protocolo.ok(Protocolo.GRUPO_INTEGRANTES, id1, "Equipo | 3",
                        ANA + ":ADMIN:1," + BETO + ":MIEMBRO:1," + CARL + ":MIEMBRO:1", ""),
                ana.esperar("OK|GRUPO_INTEGRANTES", "ERROR|GRUPO_INTEGRANTES"));
        dani.enviar(Protocolo.GRUPO_INTEGRANTES, DANI, id1);
        revisar("4. alguien de fuera no puede ver los integrantes",
                "ERROR|GRUPO_INTEGRANTES|No eres integrante de este grupo|" + id1,
                dani.esperar("OK|GRUPO_INTEGRANTES", "ERROR|GRUPO_INTEGRANTES"));
        ana.enviar(Protocolo.GRUPO_INTEGRANTES, ANA, "abc");
        revisar("5. id que no es numero",
                "ERROR|GRUPO_INTEGRANTES|El id del grupo no es valido|abc",
                ana.esperar("OK|GRUPO_INTEGRANTES", "ERROR|GRUPO_INTEGRANTES"));
        ana.enviar(Protocolo.GRUPO_INTEGRANTES, ANA, "999999");
        revisar("6. grupo que no existe",
                "ERROR|GRUPO_INTEGRANTES|El grupo ya no existe|999999",
                ana.esperar("OK|GRUPO_INTEGRANTES", "ERROR|GRUPO_INTEGRANTES"));

        System.out.println("\n--- Agregar integrantes (solo el creador) ---");
        beto.enviar(Protocolo.GRUPO_AGREGAR, BETO, id1, DANI);
        revisar("7. un integrante que no es el creador NO puede agregar",
                "ERROR|GRUPO_AGREGAR|Solo el creador del grupo puede agregar integrantes|" + id1,
                beto.esperar("OK|GRUPO_AGREGAR", "ERROR|GRUPO_AGREGAR"));
        beto.enviar(Protocolo.GRUPO_AGREGAR, ANA, id1, DANI);
        revisar("8. no se puede agregar en nombre de otro (beto fingiendo ser ana)",
                "ERROR|GRUPO_AGREGAR|No puedes hacer esto en nombre de otro usuario|" + id1,
                beto.esperar("OK|GRUPO_AGREGAR", "ERROR|GRUPO_AGREGAR"));
        ana.enviar(Protocolo.GRUPO_AGREGAR, ANA, id1, ANA);
        revisar("9. agregarse a si mismo",
                "ERROR|GRUPO_AGREGAR|No puedes agregarte a ti mismo|" + id1,
                ana.esperar("OK|GRUPO_AGREGAR", "ERROR|GRUPO_AGREGAR"));
        ana.enviar(Protocolo.GRUPO_AGREGAR, ANA, id1, "pgrp_nadie");
        revisar("10. usuario que no existe",
                "ERROR|GRUPO_AGREGAR|El usuario pgrp_nadie no existe|" + id1,
                ana.esperar("OK|GRUPO_AGREGAR", "ERROR|GRUPO_AGREGAR"));
        ana.enviar(Protocolo.GRUPO_AGREGAR, ANA, id1, "x|y");
        revisar("11. nombre invalido",
                "ERROR|GRUPO_AGREGAR|El nombre de usuario no es valido|" + id1,
                ana.esperar("OK|GRUPO_AGREGAR", "ERROR|GRUPO_AGREGAR"));
        ana.enviar(Protocolo.GRUPO_AGREGAR, ANA, id1, BETO);
        revisar("12. alguien que ya es integrante",
                "ERROR|GRUPO_AGREGAR|" + BETO + " ya es integrante del grupo|" + id1,
                ana.esperar("OK|GRUPO_AGREGAR", "ERROR|GRUPO_AGREGAR"));
        ana.enviar(Protocolo.GRUPO_AGREGAR, ANA, id1);
        revisar("13. peticion incompleta",
                "ERROR|GRUPO_AGREGAR|Faltan datos|" + id1,
                ana.esperar("OK|GRUPO_AGREGAR", "ERROR|GRUPO_AGREGAR"));

        ana.enviar(Protocolo.GRUPO_AGREGAR, ANA, id1, DANI);
        revisar("14. ana agrega a dani", "OK|GRUPO_AGREGAR|" + id1 + "|" + DANI,
                ana.esperar("OK|GRUPO_AGREGAR", "ERROR|GRUPO_AGREGAR"));
        revisar("15. a dani le llega la invitacion en vivo",
                Protocolo.evento(Protocolo.GRUPO_INVITACION, id1, "Equipo | 3", ANA),
                dani.esperar("EVENTO|GRUPO_INVITACION"));
        String avisoInvitado = Protocolo.evento(Protocolo.GRUPO_INTEGRANTE, id1, DANI, Protocolo.INVITADO);
        revisar("16. a beto le llega el aviso de que se invito a dani", avisoInvitado,
                beto.esperar("EVENTO|GRUPO_INTEGRANTE"));
        revisar("17. a carl tambien", avisoInvitado, carl.esperar("EVENTO|GRUPO_INTEGRANTE"));
        revisar("18. ana (quien agrego) no recibe el aviso", ana.nadaDe("EVENTO|GRUPO_INTEGRANTE"));
        ana.enviar(Protocolo.GRUPO_AGREGAR, ANA, id1, DANI);
        revisar("19. invitar dos veces a la misma persona",
                "ERROR|GRUPO_AGREGAR|" + DANI + " ya tiene una invitacion pendiente a este grupo|" + id1,
                ana.esperar("OK|GRUPO_AGREGAR", "ERROR|GRUPO_AGREGAR"));
        ana.enviar(Protocolo.GRUPO_INTEGRANTES, ANA, id1);
        revisar("20. dani aparece como invitado pendiente",
                Protocolo.ok(Protocolo.GRUPO_INTEGRANTES, id1, "Equipo | 3",
                        ANA + ":ADMIN:1," + BETO + ":MIEMBRO:1," + CARL + ":MIEMBRO:1", DANI + ":1"),
                ana.esperar("OK|GRUPO_INTEGRANTES", "ERROR|GRUPO_INTEGRANTES"));

        ana.enviar(Protocolo.GRUPO_AGREGAR, ANA, id1, EDU);
        revisar("21. se puede agregar a alguien desconectado",
                "OK|GRUPO_AGREGAR|" + id1 + "|" + EDU, ana.esperar("OK|GRUPO_AGREGAR", "ERROR|GRUPO_AGREGAR"));
        revisar("22. su invitacion queda guardada para cuando entre", dao.tieneInvitacion(g1, EDU));
        beto.esperar("EVENTO|GRUPO_INTEGRANTE");
        carl.esperar("EVENTO|GRUPO_INTEGRANTE");
        // Para las pruebas de salir, quitamos a edu (eso lo hara GRUPO_RESPONDER cuando este)
        dao.borrarInvitacion(g1, EDU);

        System.out.println("\n--- Salir del grupo ---");
        dani.enviar(Protocolo.GRUPO_SALIR, DANI, id1);
        revisar("23. un invitado pendiente no puede 'salir' (aun no es integrante)",
                "ERROR|GRUPO_SALIR|No eres integrante de este grupo|" + id1,
                dani.esperar("OK|GRUPO_SALIR", "ERROR|GRUPO_SALIR"));

        // ana, beto, carl + dani pendiente = 4. Sale carl -> quedan 3: el grupo sigue.
        carl.enviar(Protocolo.GRUPO_SALIR, CARL, id1);
        revisar("24. carl sale y el grupo sigue (quedan 2 + 1 invitacion = 3)",
                Protocolo.ok(Protocolo.GRUPO_SALIR, id1, "Equipo | 3", "0"),
                carl.esperar("OK|GRUPO_SALIR", "ERROR|GRUPO_SALIR"));
        String avisoSalio = Protocolo.evento(Protocolo.GRUPO_INTEGRANTE, id1, CARL, Protocolo.SALIO);
        revisar("25. ana recibe que carl salio", avisoSalio, ana.esperar("EVENTO|GRUPO_INTEGRANTE"));
        revisar("26. beto recibe que carl salio", avisoSalio, beto.esperar("EVENTO|GRUPO_INTEGRANTE"));
        revisar("27. carl ya no es integrante", !dao.esIntegrante(g1, CARL));
        carl.enviar(Protocolo.GRUPO_SALIR, CARL, id1);
        revisar("28. salir otra vez",
                "ERROR|GRUPO_SALIR|No eres integrante de este grupo|" + id1,
                carl.esperar("OK|GRUPO_SALIR", "ERROR|GRUPO_SALIR"));
        carl.enviar(Protocolo.GRUPO_INTEGRANTES, CARL, id1);
        revisar("29. quien salio ya no ve los integrantes",
                "ERROR|GRUPO_INTEGRANTES|No eres integrante de este grupo|" + id1,
                carl.esperar("OK|GRUPO_INTEGRANTES", "ERROR|GRUPO_INTEGRANTES"));

        System.out.println("\n--- Eliminacion automatica (menos de 3) ---");
        // Quedan ana + beto + dani pendiente = 3. Sale beto -> 2: se borra solo.
        beto.enviar(Protocolo.GRUPO_SALIR, BETO, id1);
        revisar("30. beto sale y el grupo se elimina (quedaban 2)",
                Protocolo.ok(Protocolo.GRUPO_SALIR, id1, "Equipo | 3", "1"),
                beto.esperar("OK|GRUPO_SALIR", "ERROR|GRUPO_SALIR"));
        String eliminadoAna = ana.esperar("EVENTO|GRUPO_ELIMINADO");
        revisar("31. ana recibe el aviso de grupo eliminado",
                eliminadoAna != null && eliminadoAna.startsWith(
                        Protocolo.evento(Protocolo.GRUPO_ELIMINADO, id1, "Equipo | 3", "") ));
        System.out.println("          aviso: " + eliminadoAna);
        revisar("32. dani (invitado pendiente) tambien recibe el aviso",
                dani.esperar("EVENTO|GRUPO_ELIMINADO") != null);
        revisar("33. a ana NO le llega 'beto salio' (el grupo ya no existe)", ana.nadaDe("EVENTO|GRUPO_INTEGRANTE"));
        revisar("34. el grupo ya no existe en la BD", !dao.existeGrupo(g1));
        revisar("35. la invitacion de dani se borro", !dao.tieneInvitacion(g1, DANI));
        ana.enviar(Protocolo.GRUPO_INTEGRANTES, ANA, id1);
        revisar("36. pedir integrantes de un grupo eliminado",
                "ERROR|GRUPO_INTEGRANTES|El grupo ya no existe|" + id1,
                ana.esperar("OK|GRUPO_INTEGRANTES", "ERROR|GRUPO_INTEGRANTES"));
        ana.enviar(Protocolo.GRUPO_AGREGAR, ANA, id1, CARL);
        revisar("37. agregar a un grupo eliminado",
                "ERROR|GRUPO_AGREGAR|El grupo ya no existe|" + id1,
                ana.esperar("OK|GRUPO_AGREGAR", "ERROR|GRUPO_AGREGAR"));

        System.out.println("\n--- El creador (admin) sale: el grupo se borra ---");
        int g2 = grupoListo(dao, "Cuatro", ANA, BETO, CARL, DANI);
        String id2 = String.valueOf(g2);
        ana.enviar(Protocolo.GRUPO_SALIR, ANA, id2);
        revisar("38. si el creador sale, el grupo se elimina aunque queden 3",
                Protocolo.ok(Protocolo.GRUPO_SALIR, id2, "Cuatro", "1"),
                ana.esperar("OK|GRUPO_SALIR", "ERROR|GRUPO_SALIR"));
        String avisoBeto = beto.esperar("EVENTO|GRUPO_ELIMINADO", "EVENTO|GRUPO_INTEGRANTE");
        System.out.println("          aviso: " + avisoBeto);
        revisar("39. a los demas les llega GRUPO_ELIMINADO (no 'salio')",
                avisoBeto != null && avisoBeto.startsWith("EVENTO|GRUPO_ELIMINADO|" + id2 + "|"));
        revisar("39b. carl tambien", carl.esperar("EVENTO|GRUPO_ELIMINADO") != null);
        revisar("39c. dani tambien", dani.esperar("EVENTO|GRUPO_ELIMINADO") != null);
        revisar("39d. el grupo ya no existe en la BD", !dao.existeGrupo(g2));

        System.out.println("\n--- Dos salen al mismo tiempo ---");
        int g3 = grupoListo(dao, "Carrera", ANA, BETO, CARL, DANI);
        String id3 = String.valueOf(g3);
        // 4 integrantes. Salen beto y carl a la vez: el segundo en llegar deja 2 -> se elimina.
        beto.enviar(Protocolo.GRUPO_SALIR, BETO, id3);
        carl.enviar(Protocolo.GRUPO_SALIR, CARL, id3);
        String rb = beto.esperar("OK|GRUPO_SALIR", "ERROR|GRUPO_SALIR");
        String rc = carl.esperar("OK|GRUPO_SALIR", "ERROR|GRUPO_SALIR");
        revisar("40. exactamente uno de los dos provoca la eliminacion",
                (rb.endsWith("|1") ? 1 : 0) + (rc.endsWith("|1") ? 1 : 0) == 1);
        revisar("41. el grupo quedo eliminado", !dao.existeGrupo(g3));

        System.out.println("\n--- Acciones de grupo que aun no estan ---");
        ana.enviar(Protocolo.GRUPO_CREAR, ANA, "Nuevo", BETO + "," + CARL);
        String crear = ana.esperar("OK|GRUPO_CREAR", "ERROR|GRUPO_CREAR");
        revisar("42. GRUPO_CREAR responde (aunque sea ERROR) y no truena el servidor", crear != null);

        servidor.detener();
        System.out.println("\n" + (fallos == 0 ? "TODO BIEN: " + total + " pruebas"
                : "FALLARON " + fallos + " de " + total + " pruebas"));
        System.exit(fallos == 0 ? 0 : 1);
    }
}
