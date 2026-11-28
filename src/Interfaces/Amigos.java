package Interfaces;

import com.chat.cliente.ControladorCliente;
import com.chat.common.Protocolo;
import com.chat.common.Usuario;
import static Interfaces.Inicio.color;
import static Interfaces.Inicio.fuente;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;

/**
 * Seccion «Amigos» (Opcion 2 del profe).
 *
 *  - Lista de amigos separada en «En línea» y «Desconectados».
 *  - Chat persistente: se guarda en el servidor y se puede escribir aunque el
 *    amigo no este conectado; le llega cuando entre.
 *  - Solicitudes recibidas (aceptar / rechazar) y enviadas (cancelar).
 *  - Eliminar amigo: borra la amistad y todo el historial del chat.
 */
public class Amigos extends VentanaBase {

    private final List<ItemLista> usuarios = new ArrayList<>();

    public Amigos() {
        super(Seccion.AMIGOS);
        cargarDesdeControlador();
        iniciar();
        ControladorCliente.getInstancia().pedirListasIniciales();
    }

    private void cargarDesdeControlador() {
        ControladorCliente ctrl = ControladorCliente.getInstancia();
        Map<String, Integer> pendientes = ctrl.getPendientesPorAmigo();
        usuarios.clear();
        for (Usuario u : ctrl.getAmigos()) {
            int cant = pendientes.getOrDefault(u.getNombre(), 0);
            String etiqueta = cant > 0
                    ? u.getNombre() + " (" + cant + (cant == 1 ? " nuevo)" : " nuevos)")
                    : u.getNombre();
            usuarios.add(new ItemLista(etiqueta, u.isConectado()));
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
        ControladorCliente ctrl = ControladorCliente.getInstancia();
        int recibidas = ctrl.getSolicitudesPendientes().size();
        int enviadas = ctrl.getSolicitudesEnviadas().size();
        int totalPend = ctrl.getTotalPendientesAmigos();

        JPanel contenedor = new JPanel(new BorderLayout(0, 12));
        contenedor.setOpaque(false);

        JPanel barra = new JPanel(new FlowLayout(FlowLayout.LEFT, 12, 8));
        barra.setOpaque(false);
        barra.setBorder(BorderFactory.createEmptyBorder(16, 0, 0, 40));

        Inicio.BotonRosa btnRecibidas = new Inicio.BotonRosa("Solicitudes (" + recibidas + ")");
        btnRecibidas.setFont(fuente("texto"));
        btnRecibidas.setPreferredSize(new Dimension(200, 42));
        btnRecibidas.addActionListener(e -> responderSolicitudes());
        barra.add(btnRecibidas);

        Inicio.BotonRosa btnEnviadas = new Inicio.BotonRosa("Enviadas (" + enviadas + ")");
        btnEnviadas.setFont(fuente("texto"));
        btnEnviadas.setPreferredSize(new Dimension(180, 42));
        btnEnviadas.addActionListener(e -> cancelarEnviadas());
        barra.add(btnEnviadas);

        if (totalPend > 0) {
            JLabel lblPend = new JLabel("Tienes " + totalPend
                    + (totalPend == 1 ? " mensaje sin leer" : " mensajes sin leer"));
            lblPend.setFont(fuente("texto"));
            lblPend.setForeground(color("seccion.activa"));
            barra.add(lblPend);
        }

        contenedor.add(barra, BorderLayout.NORTH);
        contenedor.add(contenidoUsuarios(usuarios,
                "Aún no tienes amigos. Envía solicitudes desde Descubrir."), BorderLayout.CENTER);
        return contenedor;
    }

    private void responderSolicitudes() {
        ControladorCliente ctrl = ControladorCliente.getInstancia();
        List<String> solicitudes = ctrl.getSolicitudesPendientes();
        if (solicitudes.isEmpty()) {
            JOptionPane.showMessageDialog(this, "No tienes solicitudes de amistad pendientes.",
                    "Solicitudes", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        String seleccion = (String) JOptionPane.showInputDialog(
                this,
                "Estas personas quieren ser tus amigos.\nSelecciona una para responder:",
                "Solicitudes recibidas",
                JOptionPane.QUESTION_MESSAGE,
                null,
                solicitudes.toArray(new String[0]),
                solicitudes.get(0));
        if (seleccion == null) return;
        if (!ctrl.haySolicitudRecibida(seleccion)) {
            JOptionPane.showMessageDialog(this, seleccion + " canceló su solicitud.",
                    "Solicitudes", JOptionPane.WARNING_MESSAGE);
            return;
        }

        String[] opciones = {"Aceptar", "Rechazar", "Cancelar"};
        int op = JOptionPane.showOptionDialog(
                this,
                seleccion + " quiere ser tu amigo.",
                "Responder solicitud",
                JOptionPane.DEFAULT_OPTION,
                JOptionPane.QUESTION_MESSAGE,
                null,
                opciones,
                opciones[0]);
        if (op == 0) {
            ctrl.responderAmistad(seleccion, true);
        } else if (op == 1) {
            ctrl.responderAmistad(seleccion, false);
        }
    }

    private void cancelarEnviadas() {
        ControladorCliente ctrl = ControladorCliente.getInstancia();
        List<String> enviadas = ctrl.getSolicitudesEnviadas();
        if (enviadas.isEmpty()) {
            JOptionPane.showMessageDialog(this, "No tienes solicitudes enviadas esperando respuesta.",
                    "Solicitudes enviadas", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        String seleccion = (String) JOptionPane.showInputDialog(
                this,
                "Solicitudes que enviaste y aún no responden.\nSelecciona una si quieres cancelarla:",
                "Solicitudes enviadas",
                JOptionPane.QUESTION_MESSAGE,
                null,
                enviadas.toArray(new String[0]),
                enviadas.get(0));
        if (seleccion == null) return;
        int conf = JOptionPane.showConfirmDialog(this,
                "¿Cancelar la solicitud de amistad que le enviaste a " + seleccion + "?",
                "Cancelar solicitud", JOptionPane.YES_NO_OPTION, JOptionPane.QUESTION_MESSAGE);
        if (conf == JOptionPane.YES_OPTION) {
            ctrl.cancelarSolicitud(seleccion);
        }
    }

    @Override protected void alSeleccionar(ItemLista item) {
        ControladorCliente ctrl = ControladorCliente.getInstancia();
        String amigo = Descubrir.nombreReal(item.nombre());
        if (!ctrl.esAmigo(amigo)) {
            JOptionPane.showMessageDialog(this, amigo + " ya no está en tu lista de amigos.",
                    "Amigos", JOptionPane.WARNING_MESSAGE);
            alActualizarListas();
            return;
        }
        boolean enLinea = ctrl.estaEnLinea(amigo);
        String[] opciones = {"Abrir chat", "Eliminar amigo", "Cerrar"};
        String detalle = enLinea ? "En línea" : "Desconectado (le llegarán tus mensajes al conectarse)";

        int op = JOptionPane.showOptionDialog(
                this,
                "Amigo: " + amigo + "\nEstado: " + detalle
                        + "\n\nEste chat se guarda aunque cierres sesión.",
                "Amigo " + amigo,
                JOptionPane.DEFAULT_OPTION,
                JOptionPane.QUESTION_MESSAGE,
                null,
                opciones,
                opciones[0]);

        if (op == 0) {
            VentanaChat.abrir(amigo, Protocolo.AMIGO, enLinea);
        } else if (op == 1) {
            int conf = JOptionPane.showConfirmDialog(
                    this,
                    "¿Seguro que deseas eliminar a " + amigo + "?\n"
                            + "Se borrará TODO el historial del chat entre ustedes.\n"
                            + "Podrás volver a invitarlo, pero empezarán desde cero.",
                    "Eliminar amigo",
                    JOptionPane.YES_NO_OPTION,
                    JOptionPane.WARNING_MESSAGE);
            if (conf == JOptionPane.YES_OPTION) {
                ctrl.eliminarAmistad(amigo);
            }
        }
    }

    public static void main(String[] args) {
        javax.swing.SwingUtilities.invokeLater(() -> new Amigos().setVisible(true));
    }
}
