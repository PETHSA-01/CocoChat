package Interfaces;

import com.chat.cliente.ControladorCliente;
import com.chat.cliente.ControladorCliente.GrupoResumen;
import com.chat.cliente.ControladorCliente.InvitacionGrupo;
import com.chat.common.Protocolo;
import com.chat.common.Usuario;
import static Interfaces.Inicio.color;
import static Interfaces.Inicio.fuente;

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;

/**
 * Seccion «Grupos» (Opcion 3 del profe) - EQUIPO 3.
 *
 * Muestra los grupos en los que soy integrante. Al hacer clic en uno:
 *   - Abrir chat ......... chat del grupo con todo su historial (VentanaChatGrupo)
 *   - Integrantes ........ ver integrantes, agregar (solo el creador) y salir
 *
 * Arriba, igual que la barra de Amigos:
 *   - Crear grupo ........ nombre + minimo 2 invitados (yo + 2 = 3 personas, regla del profe)
 *   - Invitaciones (n) ... aceptar (veo todo el historial) o rechazar (si quedan
 *                          menos de 3, el servidor borra el grupo solo)
 */
public class Grupo extends VentanaBase {

    private final List<ItemLista> grupos = new ArrayList<>();
    /** Que grupo es cada card (dos grupos pueden llamarse igual, por eso no se busca por nombre). */
    private final Map<ItemLista, GrupoResumen> grupoDeCard = new IdentityHashMap<>();

    public Grupo() {
        super(Seccion.GRUPOS);
        cargarDesdeControlador();
        iniciar();
        ControladorCliente.getInstancia().pedirGrupos();
        ControladorCliente.getInstancia().pedirInvitacionesGrupo();
    }

    private void cargarDesdeControlador() {
        grupos.clear();
        grupoDeCard.clear();
        ControladorCliente ctrl = ControladorCliente.getInstancia();
        for (GrupoResumen g : ctrl.getGrupos()) {
            int cant = ctrl.getPendientesGrupo(g.id());
            String etiqueta = cant > 0
                    ? g.nombre() + " (" + cant + (cant == 1 ? " nuevo)" : " nuevos)")
                    : g.nombre();
            ItemLista item = new ItemLista(etiqueta, false);
            grupos.add(item);
            grupoDeCard.put(item, g);
        }
    }

    @Override
    public void alActualizarListas() {
        cargarDesdeControlador();
        reconstruir();
    }

    public void setGrupos(List<ItemLista> lista) {
        grupos.clear();
        grupos.addAll(lista);
        reconstruir();
    }

    @Override protected JComponent crearContenido() {
        int invitaciones = ControladorCliente.getInstancia().getInvitacionesGrupo().size();

        JPanel contenedor = new JPanel(new BorderLayout(0, 12));
        contenedor.setOpaque(false);

        JPanel barra = new JPanel(new FlowLayout(FlowLayout.LEFT, 12, 8));
        barra.setOpaque(false);
        barra.setBorder(BorderFactory.createEmptyBorder(16, 0, 0, 40));

        Inicio.BotonRosa btnCrear = new Inicio.BotonRosa("Crear grupo");
        btnCrear.setFont(fuente("texto"));
        btnCrear.setPreferredSize(new Dimension(170, 42));
        btnCrear.addActionListener(e -> crearGrupo());
        barra.add(btnCrear);

        Inicio.BotonRosa btnInvitaciones = new Inicio.BotonRosa("Invitaciones (" + invitaciones + ")");
        btnInvitaciones.setFont(fuente("texto"));
        btnInvitaciones.setPreferredSize(new Dimension(200, 42));
        btnInvitaciones.addActionListener(e -> responderInvitaciones());
        barra.add(btnInvitaciones);

        if (invitaciones > 0) {
            JLabel lbl = new JLabel("Tienes " + invitaciones
                    + (invitaciones == 1 ? " invitación pendiente" : " invitaciones pendientes"));
            lbl.setFont(fuente("texto"));
            lbl.setForeground(color("seccion.activa"));
            barra.add(lbl);
        }

        contenedor.add(barra, BorderLayout.NORTH);
        contenedor.add(grupos.isEmpty()
                ? mensajeVacio("Aún no perteneces a ningún grupo. Crea uno o acepta una invitación.")
                : apilar(List.of(seccion("Grupos", color("seccion.activa"), grupos, TipoAvatar.GRUPO, false))),
                BorderLayout.CENTER);
        return contenedor;
    }

    /** Pide nombre e invitados. El servidor vuelve a validar todo. */
    private void crearGrupo() {
        ControladorCliente ctrl = ControladorCliente.getInstancia();
        List<String> nombres = new ArrayList<>();
        for (Usuario u : ctrl.getTodosUsuarios()) {
            nombres.add(u.getNombre());
        }
        int minimoInvitados = Protocolo.MIN_INTEGRANTES_GRUPO - 1;
        if (nombres.size() < minimoInvitados) {
            JOptionPane.showMessageDialog(this, "Para crear un grupo se necesitan al menos "
                    + minimoInvitados + " usuarios más registrados en el sistema.",
                    "Crear grupo", JOptionPane.WARNING_MESSAGE);
            return;
        }

        JTextField txtNombre = new JTextField(20);
        JList<String> lista = new JList<>(nombres.toArray(new String[0]));
        lista.setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION);
        lista.setVisibleRowCount(8);
        JScrollPane scroll = new JScrollPane(lista);
        scroll.setPreferredSize(new Dimension(260, 180));

        JPanel panel = new JPanel(new BorderLayout(0, 8));
        JPanel arriba = new JPanel(new BorderLayout(0, 4));
        arriba.add(new JLabel("Nombre del grupo (máximo 50 caracteres):"), BorderLayout.NORTH);
        arriba.add(txtNombre, BorderLayout.CENTER);
        panel.add(arriba, BorderLayout.NORTH);
        JPanel centro = new JPanel(new BorderLayout(0, 4));
        centro.add(new JLabel("<html>Elige al menos " + minimoInvitados + " personas para invitar"
                + "<br>(Ctrl + clic para elegir varias):</html>"), BorderLayout.NORTH);
        centro.add(scroll, BorderLayout.CENTER);
        panel.add(centro, BorderLayout.CENTER);

        while (true) {
            int op = JOptionPane.showConfirmDialog(this, panel, "Crear grupo",
                    JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
            if (op != JOptionPane.OK_OPTION) return;
            String nombre = txtNombre.getText().trim();
            List<String> invitados = lista.getSelectedValuesList();
            String problema = null;
            if (nombre.isEmpty()) {
                problema = "Escribe un nombre para el grupo.";
            } else if (nombre.length() > 50) {
                problema = "El nombre del grupo puede tener máximo 50 caracteres.";
            } else if (invitados.size() < minimoInvitados) {
                problema = "Un grupo necesita mínimo " + Protocolo.MIN_INTEGRANTES_GRUPO
                        + " personas: tú y al menos " + minimoInvitados + " invitados.";
            }
            if (problema == null) {
                ctrl.crearGrupo(nombre, invitados);
                return;
            }
            JOptionPane.showMessageDialog(this, problema, "Crear grupo", JOptionPane.WARNING_MESSAGE);
        }
    }

    private void responderInvitaciones() {
        ControladorCliente ctrl = ControladorCliente.getInstancia();
        List<InvitacionGrupo> invitaciones = ctrl.getInvitacionesGrupo();
        if (invitaciones.isEmpty()) {
            JOptionPane.showMessageDialog(this, "No tienes invitaciones a grupos pendientes.",
                    "Invitaciones", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        String[] textos = new String[invitaciones.size()];
        for (int i = 0; i < textos.length; i++) {
            InvitacionGrupo inv = invitaciones.get(i);
            textos[i] = inv.nombre() + (inv.invitadoPor().isEmpty() ? "" : "  (te invitó " + inv.invitadoPor() + ")");
        }
        String seleccion = (String) JOptionPane.showInputDialog(
                this,
                "Te invitaron a estos grupos.\nSelecciona uno para responder:",
                "Invitaciones a grupos",
                JOptionPane.QUESTION_MESSAGE,
                null,
                textos,
                textos[0]);
        if (seleccion == null) return;
        InvitacionGrupo elegida = null;
        for (int i = 0; i < textos.length; i++) {
            if (textos[i] == seleccion || textos[i].equals(seleccion)) {
                elegida = invitaciones.get(i);
                break;
            }
        }
        if (elegida == null) return;
        if (!ctrl.hayInvitacionGrupo(elegida.id())) {
            JOptionPane.showMessageDialog(this, "Esa invitación ya no existe (el grupo pudo eliminarse).",
                    "Invitaciones", JOptionPane.WARNING_MESSAGE);
            return;
        }

        String[] opciones = {"Aceptar", "Rechazar", "Cancelar"};
        int op = JOptionPane.showOptionDialog(
                this,
                "Te invitaron al grupo \"" + elegida.nombre() + "\".\n"
                        + "Si aceptas, verás todo el historial del grupo desde su creación.\n"
                        + "Si rechazas y el grupo queda con menos de " + Protocolo.MIN_INTEGRANTES_GRUPO
                        + " personas, se eliminará para todos.",
                "Responder invitación",
                JOptionPane.DEFAULT_OPTION,
                JOptionPane.QUESTION_MESSAGE,
                null,
                opciones,
                opciones[0]);
        if (op == 0) {
            ctrl.responderInvitacionGrupo(elegida.id(), true);
        } else if (op == 1) {
            ctrl.responderInvitacionGrupo(elegida.id(), false);
        }
    }

    @Override protected void alSeleccionar(ItemLista item) {
        GrupoResumen g = grupoDeCard.get(item);
        if (g == null) return;
        ControladorCliente ctrl = ControladorCliente.getInstancia();
        if (ctrl.getGrupo(g.id()) == null) {
            JOptionPane.showMessageDialog(this, "Ya no estás en el grupo \"" + g.nombre() + "\".",
                    "Grupos", JOptionPane.WARNING_MESSAGE);
            alActualizarListas();
            return;
        }

        String[] opciones = {"Abrir chat", "Integrantes", "Cerrar"};
        int op = JOptionPane.showOptionDialog(
                this,
                "Grupo: " + g.nombre() + (g.soyAdmin() ? "\nEres el creador de este grupo." : ""),
                "Grupo " + g.nombre(),
                JOptionPane.DEFAULT_OPTION,
                JOptionPane.QUESTION_MESSAGE,
                null,
                opciones,
                opciones[0]);

        if (op == 0) {
            VentanaChatGrupo.abrir(g.id(), g.nombre());
        } else if (op == 1) {
            VentanaIntegrantes.abrir(g.id(), g.nombre());
        }
    }
}
