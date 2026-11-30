package Interfaces;

import com.chat.cliente.ControladorCliente;
import com.chat.cliente.ControladorCliente.Integrante;
import com.chat.common.Protocolo;
import com.chat.common.Usuario;
import static Interfaces.Inicio.color;
import static Interfaces.Inicio.fuente;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.SwingConstants;

/**
 * EQUIPO 3 - Administracion de integrantes de UN grupo.
 *
 *  - Muestra los integrantes (con su rol y si estan conectados) y las
 *    invitaciones pendientes, que tambien cuentan para el minimo de 3.
 *  - Agregar integrante: solo lo ve el creador del grupo (regla del profe).
 *    Se agrega por invitacion; cuando el invitado acepte vera todo el historial.
 *  - Salir del grupo: cualquiera. Si sale el creador, o el grupo queda con
 *    menos de 3 personas, el servidor lo elimina solo y avisa a todos.
 *  - Se actualiza sola cuando alguien entra, sale, es invitado o se conecta.
 *
 * Para abrirla usen VentanaIntegrantes.abrir(id, nombre): si ya estaba abierta
 * la trae al frente.
 */
public class VentanaIntegrantes extends JFrame implements ControladorCliente.ObservadorIntegrantes {

    private final ControladorCliente controlador = ControladorCliente.getInstancia();
    private final int grupoId;
    private String nombreGrupo;

    private final JPanel raiz = new JPanel(new BorderLayout(10, 12));
    private final JLabel lblTitulo = new JLabel("", SwingConstants.LEFT);
    private final JLabel lblResumen = new JLabel(" ", SwingConstants.LEFT);
    private final JPanel lista = new JPanel();
    private final Inicio.BotonRosa btnAgregar = new Inicio.BotonRosa("Agregar integrante");
    private final Inicio.BotonRosa btnSalir = new Inicio.BotonRosa("Salir del grupo");

    /** Lo ultimo que mando el servidor (para validar antes de pedir algo). */
    private final List<Integrante> integrantes = new ArrayList<>();
    private final List<Usuario> pendientes = new ArrayList<>();
    private boolean cargado;

    /** Abre la ventana del grupo o, si ya estaba abierta, la trae al frente. */
    public static void abrir(int grupoId, String nombreGrupo) {
        ControladorCliente.ObservadorIntegrantes existente =
                ControladorCliente.getInstancia().getVentanaIntegrantes(grupoId);
        if (existente != null) {
            existente.alTraerAlFrente();
            return;
        }
        new VentanaIntegrantes(grupoId, nombreGrupo).setVisible(true);
    }

    public VentanaIntegrantes(int grupoId, String nombreGrupo) {
        super("Integrantes - " + nombreGrupo);
        this.grupoId = grupoId;
        this.nombreGrupo = nombreGrupo;

        setSize(500, 620);
        setMinimumSize(new Dimension(440, 480));
        setLocationRelativeTo(null);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);

        armarUI();
        aplicarTema();
        mostrarCargando();

        controlador.registrarVentanaIntegrantes(grupoId, this);
        controlador.pedirIntegrantes(grupoId);

        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosed(WindowEvent e) {
                controlador.quitarVentanaIntegrantes(grupoId, VentanaIntegrantes.this);
            }
        });
    }

    private void armarUI() {
        raiz.setBorder(BorderFactory.createEmptyBorder(16, 16, 16, 16));

        JPanel cabecera = new JPanel(new BorderLayout(0, 4));
        cabecera.setOpaque(false);
        lblTitulo.setText(nombreGrupo);
        cabecera.add(lblTitulo, BorderLayout.NORTH);
        cabecera.add(lblResumen, BorderLayout.SOUTH);

        lista.setLayout(new BoxLayout(lista, BoxLayout.Y_AXIS));
        lista.setBorder(BorderFactory.createEmptyBorder(10, 12, 10, 12));
        JScrollPane scroll = new JScrollPane(lista);
        scroll.getVerticalScrollBar().setUnitIncrement(16);

        btnAgregar.setPreferredSize(new Dimension(190, 42));
        btnAgregar.addActionListener(e -> agregar());
        btnAgregar.setVisible(false); // solo para el creador, se decide al cargar
        btnSalir.setPreferredSize(new Dimension(170, 42));
        btnSalir.addActionListener(e -> salir());

        JPanel pie = new JPanel(new FlowLayout(FlowLayout.CENTER, 12, 0));
        pie.setOpaque(false);
        pie.add(btnAgregar);
        pie.add(btnSalir);

        raiz.add(cabecera, BorderLayout.NORTH);
        raiz.add(scroll, BorderLayout.CENTER);
        raiz.add(pie, BorderLayout.SOUTH);
        setContentPane(raiz);
    }

    private void aplicarTema() {
        raiz.setBackground(color("principal.fondo"));
        lista.setBackground(color("tarjeta.relleno"));
        lblTitulo.setFont(fuente("card"));
        lblTitulo.setForeground(color("texto"));
        lblResumen.setFont(new Font("SansSerif", Font.PLAIN, 13));
        lblResumen.setForeground(color("texto"));
        btnAgregar.setFont(fuente("texto"));
        btnSalir.setFont(fuente("texto"));
    }

    // =====================================================================
    //  Dibujar la lista
    // =====================================================================

    private void mostrarCargando() {
        lista.removeAll();
        lista.add(fila("Cargando integrantes...", null, null));
        lista.revalidate();
        lista.repaint();
    }

    private void pintarLista() {
        String yo = controlador.getUsuarioActual();
        lista.removeAll();

        lista.add(titulo("Integrantes (" + integrantes.size() + ")"));
        for (Integrante i : integrantes) {
            String nombre = i.nombre().equals(yo) ? i.nombre() + " (tú)" : i.nombre();
            lista.add(fila(nombre, i.esAdmin() ? "Creador" : "Miembro", i.conectado()));
        }

        lista.add(Box.createVerticalStrut(14));
        lista.add(titulo("Invitaciones pendientes (" + pendientes.size() + ")"));
        if (pendientes.isEmpty()) {
            lista.add(fila("Nadie tiene invitaciones pendientes", null, null));
        } else {
            for (Usuario u : pendientes) {
                lista.add(fila(u.getNombre(), "Invitado", u.isConectado()));
            }
        }
        lista.add(Box.createVerticalGlue());
        lista.revalidate();
        lista.repaint();

        int total = integrantes.size() + pendientes.size();
        lblResumen.setText(total + (total == 1 ? " persona" : " personas")
                + " en el grupo (las invitaciones cuentan). Mínimo: " + Protocolo.MIN_INTEGRANTES_GRUPO + ".");
        btnAgregar.setVisible(soyCreador());
    }

    private JLabel titulo(String texto) {
        JLabel l = new JLabel(texto);
        l.setFont(new Font("SansSerif", Font.BOLD, 15));
        l.setForeground(color("seccion.activa"));
        l.setBorder(BorderFactory.createEmptyBorder(4, 0, 6, 0));
        l.setAlignmentX(Component.LEFT_ALIGNMENT);
        return l;
    }

    /** Una fila: punto de estado + nombre + etiqueta (rol). estado null = sin punto. */
    private JPanel fila(String nombre, String etiqueta, Boolean conectado) {
        JPanel f = new JPanel(new BorderLayout(8, 0));
        f.setOpaque(false);
        f.setBorder(BorderFactory.createEmptyBorder(4, 4, 4, 4));
        f.setAlignmentX(Component.LEFT_ALIGNMENT);
        f.setMaximumSize(new Dimension(Integer.MAX_VALUE, 32));

        JLabel lblNombre = new JLabel(nombre);
        lblNombre.setFont(new Font("SansSerif", Font.PLAIN, 15));
        lblNombre.setForeground(color("card.texto"));
        if (conectado != null) {
            JLabel punto = new JLabel("●");
            punto.setFont(new Font("SansSerif", Font.PLAIN, 16));
            Color c = color(conectado ? "estado.enlinea" : "estado.desconectado");
            punto.setForeground(c);
            punto.setToolTipText(conectado ? "En línea" : "Desconectado");
            f.add(punto, BorderLayout.WEST);
        }
        f.add(lblNombre, BorderLayout.CENTER);
        if (etiqueta != null) {
            JLabel lblRol = new JLabel(etiqueta);
            lblRol.setFont(new Font("SansSerif", Font.ITALIC, 13));
            lblRol.setForeground(color("card.texto"));
            f.add(lblRol, BorderLayout.EAST);
        }
        return f;
    }

    private boolean soyCreador() {
        String yo = controlador.getUsuarioActual();
        for (Integrante i : integrantes) {
            if (i.nombre().equals(yo)) return i.esAdmin();
        }
        return false;
    }

    // =====================================================================
    //  Acciones
    // =====================================================================

    private void agregar() {
        if (!cargado) return;
        if (!soyCreador()) {
            JOptionPane.showMessageDialog(this, "Solo el creador del grupo puede agregar integrantes.",
                    "Agregar integrante", JOptionPane.WARNING_MESSAGE);
            return;
        }
        // Se puede invitar a cualquier usuario registrado que no este ya en el grupo.
        Set<String> yaEstan = new HashSet<>();
        for (Integrante i : integrantes) yaEstan.add(i.nombre());
        for (Usuario u : pendientes) yaEstan.add(u.getNombre());
        yaEstan.add(controlador.getUsuarioActual());

        List<String> candidatos = new ArrayList<>();
        for (Usuario u : controlador.getTodosUsuarios()) {
            if (!yaEstan.contains(u.getNombre())) {
                candidatos.add(u.getNombre() + (u.isConectado() ? "  (en línea)" : ""));
            }
        }
        if (candidatos.isEmpty()) {
            JOptionPane.showMessageDialog(this,
                    "Todos los usuarios registrados ya están en el grupo o tienen invitación.",
                    "Agregar integrante", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        String eleccion = (String) JOptionPane.showInputDialog(
                this,
                "¿A quién quieres agregar a \"" + nombreGrupo + "\"?\n"
                        + "Le llegará una invitación. Cuando la acepte verá todo el historial del grupo.",
                "Agregar integrante",
                JOptionPane.QUESTION_MESSAGE,
                null,
                candidatos.toArray(new String[0]),
                candidatos.get(0));
        if (eleccion == null) return;
        String usuario = eleccion.replace("  (en línea)", "").trim();
        controlador.agregarAGrupo(grupoId, usuario);
    }

    private void salir() {
        if (!cargado) return;
        int quedarian = integrantes.size() + pendientes.size() - 1;
        String mensaje = "¿Seguro que quieres salir de \"" + nombreGrupo + "\"?\n"
                + "Dejarás de ver el grupo y su historial.";
        if (soyCreador()) {
            mensaje += "\n\nATENCIÓN: eres el creador. Si sales, el grupo se ELIMINARÁ para todos.";
        } else if (quedarian < Protocolo.MIN_INTEGRANTES_GRUPO) {
            mensaje += "\n\nATENCIÓN: el grupo quedaría con " + quedarian
                    + (quedarian == 1 ? " persona" : " personas") + " y se ELIMINARÁ para todos"
                    + " (mínimo " + Protocolo.MIN_INTEGRANTES_GRUPO + ").";
        }
        int op = JOptionPane.showConfirmDialog(this, mensaje, "Salir del grupo",
                JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
        if (op == JOptionPane.YES_OPTION) {
            btnSalir.setEnabled(false);
            controlador.salirDeGrupo(grupoId);
        }
    }

    // =====================================================================
    //  Lo que avisa el ControladorCliente
    // =====================================================================

    @Override
    public void alCargarIntegrantes(String nombre, List<Integrante> nuevos, List<Usuario> nuevosPendientes) {
        if (nombre != null && !nombre.isEmpty() && !nombre.equals(nombreGrupo)) {
            nombreGrupo = nombre;
            lblTitulo.setText(nombre);
            setTitle("Integrantes - " + nombre);
        }
        integrantes.clear();
        integrantes.addAll(nuevos);
        pendientes.clear();
        pendientes.addAll(nuevosPendientes);
        cargado = true;
        pintarLista();
    }

    @Override
    public void alErrorGrupo(String motivo) {
        btnSalir.setEnabled(true);
        JOptionPane.showMessageDialog(this, motivo, "Grupo", JOptionPane.WARNING_MESSAGE);
        controlador.pedirIntegrantes(grupoId); // por si la lista estaba vieja
    }

    @Override
    public void alCerrarGrupo(String motivo) {
        if (motivo != null && isVisible()) {
            JOptionPane.showMessageDialog(this, motivo, "Grupo", JOptionPane.WARNING_MESSAGE);
        }
        dispose();
    }

    @Override
    public void alTraerAlFrente() {
        if (getExtendedState() == ICONIFIED) setExtendedState(NORMAL);
        toFront();
        requestFocus();
        controlador.pedirIntegrantes(grupoId);
    }
}
