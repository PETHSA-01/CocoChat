package Interfaces;

import com.chat.cliente.ControladorCliente;
import com.chat.common.Protocolo;
import com.chat.common.Usuario;
import java.util.ArrayList;
import java.util.List;
import javax.swing.JComponent;
import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;

/**
 * Seccion «Descubrir» (Opcion 1 del profe): TODOS los usuarios registrados,
 * separados en «En línea» y «Desconectados».
 *
 * Desde aqui se puede:
 *   - abrir un chat TEMPORAL con un usuario conectado (se borra al salir);
 *   - enviar / cancelar / responder solicitudes de amistad (la lista de amigos
 *     sale de esta lista).
 */
public class Descubrir extends VentanaBase {

    private final List<ItemLista> usuarios = new ArrayList<>();

    public Descubrir() {
        super(Seccion.DESCUBRIR);
        cargarDesdeControlador();
        iniciar();
        ControladorCliente.getInstancia().pedirListasIniciales();
    }

    private void cargarDesdeControlador() {
        ControladorCliente ctrl = ControladorCliente.getInstancia();
        usuarios.clear();
        for (Usuario u : ctrl.getTodosUsuarios()) {
            String nombre = u.getNombre();
            StringBuilder etiqueta = new StringBuilder(nombre);
            int nuevos = ctrl.getNoLeidosTemporal(nombre);
            if (nuevos > 0) {
                etiqueta.append(" (").append(nuevos).append(nuevos == 1 ? " nuevo)" : " nuevos)");
            } else if (ctrl.esAmigo(nombre)) {
                etiqueta.append(" (amigo)");
            } else if (ctrl.haySolicitudRecibida(nombre)) {
                etiqueta.append(" (te invitó)");
            } else if (ctrl.haySolicitudEnviada(nombre)) {
                etiqueta.append(" (invitado)");
            }
            usuarios.add(new ItemLista(etiqueta.toString(), u.isConectado()));
        }
    }

    @Override
    public void alActualizarListas() {
        cargarDesdeControlador();
        reconstruir();
    }

    /** Reemplaza las cards por las que vengan de la base de datos. */
    public void setUsuarios(List<ItemLista> lista) {
        usuarios.clear();
        usuarios.addAll(lista);
        reconstruir();
    }

    @Override protected JComponent crearContenido() {
        return contenidoUsuarios(usuarios, "No hay otros usuarios registrados todavía");
    }

    /** Los nombres de usuario no llevan espacios: lo que va despues del espacio es la etiqueta. */
    static String nombreReal(String textoCard) {
        int idx = textoCard.indexOf(' ');
        return idx > 0 ? textoCard.substring(0, idx) : textoCard;
    }

    @Override protected void alSeleccionar(ItemLista item) {
        ControladorCliente ctrl = ControladorCliente.getInstancia();
        String nombre = nombreReal(item.nombre());
        // Se consulta el estado actual (la card pudo haberse dibujado hace rato).
        boolean enLinea = ctrl.estaEnLinea(nombre);
        boolean esAmigo = ctrl.esAmigo(nombre);
        boolean meInvito = ctrl.haySolicitudRecibida(nombre);
        boolean loInvite = ctrl.haySolicitudEnviada(nombre);

        List<String> opciones = new ArrayList<>();
        List<Runnable> acciones = new ArrayList<>();

        opciones.add("Chat temporal");
        acciones.add(() -> abrirTemporal(nombre, esAmigo));

        if (esAmigo) {
            opciones.add("Chat de amigos");
            acciones.add(() -> VentanaChat.abrir(nombre, Protocolo.AMIGO, ctrl.estaEnLinea(nombre)));
        } else if (meInvito) {
            opciones.add("Aceptar solicitud");
            acciones.add(() -> ctrl.responderAmistad(nombre, true));
            opciones.add("Rechazar solicitud");
            acciones.add(() -> ctrl.responderAmistad(nombre, false));
        } else if (loInvite) {
            opciones.add("Cancelar mi solicitud");
            acciones.add(() -> ctrl.cancelarSolicitud(nombre));
        } else {
            opciones.add("Enviar solicitud de amistad");
            acciones.add(() -> ctrl.solicitarAmistad(nombre));
        }
        opciones.add("Cerrar");

        String relacion = esAmigo ? "Es tu amigo"
                : meInvito ? "Te envió una solicitud de amistad"
                : loInvite ? "Le enviaste una solicitud (esperando respuesta)"
                : "No es tu amigo";

        int op = JOptionPane.showOptionDialog(
                this,
                "Usuario: " + nombre + "\n"
                        + "Estado: " + (enLinea ? "En línea" : "Desconectado") + "\n"
                        + relacion + "\n\n"
                        + "El chat temporal solo funciona si los dos están conectados\n"
                        + "y se borra cuando cualquiera de los dos sale del sistema.",
                "Opciones de " + nombre,
                JOptionPane.DEFAULT_OPTION,
                JOptionPane.QUESTION_MESSAGE,
                null,
                opciones.toArray(),
                opciones.get(0));

        if (op >= 0 && op < acciones.size()) {
            acciones.get(op).run();
        }
    }

    private void abrirTemporal(String nombre, boolean esAmigo) {
        ControladorCliente ctrl = ControladorCliente.getInstancia();
        if (!ctrl.estaEnLinea(nombre)) {
            JOptionPane.showMessageDialog(this,
                    nombre + " está desconectado.\nSolo puedes abrir un chat temporal con usuarios en línea."
                            + (esAmigo ? "\nComo es tu amigo, puedes escribirle desde la sección Amigos." : ""),
                    "Usuario desconectado",
                    JOptionPane.WARNING_MESSAGE);
            return;
        }
        VentanaChat.abrir(nombre, Protocolo.TEMPORAL, true);
        alActualizarListas(); // quita el "(n nuevos)" de la card
    }

    /** Punto de entrada para probar solo esta sección (Run File en NetBeans). */
    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> new Descubrir().setVisible(true));
    }
}
