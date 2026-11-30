package Interfaces;

import com.chat.cliente.ControladorCliente;
import com.chat.common.Protocolo;
import static Interfaces.Inicio.color;
import static Interfaces.Inicio.fuente;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Toolkit;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingConstants;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.text.AbstractDocument;
import javax.swing.text.AttributeSet;
import javax.swing.text.BadLocationException;
import javax.swing.text.DocumentFilter;

/**
 * EQUIPO 3 - Ventana de chat de UN grupo (mensajeria grupal e historial).
 *
 *  - Al abrirse pide al servidor TODO el historial desde la creacion del grupo
 *    (regla del profe) y eso lo marca como leido.
 *  - Los mensajes se guardan en el servidor: se puede escribir aunque los
 *    demas esten desconectados; lo veran al abrir el chat.
 *  - Si salgo del grupo o el grupo se elimina automaticamente, la ventana
 *    avisa y se cierra sola.
 *
 * Mismo estilo que VentanaChat (equipo 2). Para abrirla usen
 * VentanaChatGrupo.abrir(...): si ya esta abierta la trae al frente.
 */
public class VentanaChatGrupo extends JFrame implements ControladorCliente.ObservadorChatGrupo {

    private final ControladorCliente controlador = ControladorCliente.getInstancia();
    private final int grupoId;
    private final String nombreGrupo;

    private final JLabel lblTitulo = new JLabel("", SwingConstants.LEFT);
    private final JButton btnIntegrantes = new JButton("Integrantes");
    private final JLabel lblAviso = new JLabel(" ", SwingConstants.LEFT);
    private final JLabel lblContador = new JLabel("", SwingConstants.RIGHT);
    private final JTextArea areaMensajes = new JTextArea();
    private final JTextField txtMensaje = new JTextField();
    private final JButton btnEnviar = new Inicio.BotonRosa("Enviar");
    private final JPanel raiz = new JPanel(new BorderLayout(10, 10));

    /** Abre el chat del grupo o, si ya estaba abierto, lo trae al frente. */
    public static void abrir(int grupoId, String nombreGrupo) {
        ControladorCliente.ObservadorChatGrupo existente =
                ControladorCliente.getInstancia().getChatGrupo(grupoId);
        if (existente != null) {
            existente.alTraerAlFrente();
            return;
        }
        new VentanaChatGrupo(grupoId, nombreGrupo).setVisible(true);
    }

    public VentanaChatGrupo(int grupoId, String nombreGrupo) {
        super("Grupo - " + nombreGrupo);
        this.grupoId = grupoId;
        this.nombreGrupo = nombreGrupo;

        setSize(520, 620);
        setMinimumSize(new Dimension(420, 480));
        setLocationRelativeTo(null);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);

        armarUI();
        aplicarTema();

        controlador.registrarChatGrupo(grupoId, this);
        areaMensajes.setText("Cargando historial...\n");
        controlador.pedirHistorialGrupo(grupoId);

        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosed(WindowEvent e) {
                controlador.quitarChatGrupo(grupoId, VentanaChatGrupo.this);
            }
        });
    }

    private void armarUI() {
        raiz.setBorder(BorderFactory.createEmptyBorder(16, 16, 16, 16));

        JPanel cabecera = new JPanel(new BorderLayout(8, 0));
        cabecera.setOpaque(false);
        lblTitulo.setText("Grupo: " + nombreGrupo);
        btnIntegrantes.setFocusable(false);
        btnIntegrantes.addActionListener(e -> VentanaIntegrantes.abrir(grupoId, nombreGrupo));
        cabecera.add(lblTitulo, BorderLayout.WEST);
        cabecera.add(btnIntegrantes, BorderLayout.EAST);

        areaMensajes.setEditable(false);
        areaMensajes.setLineWrap(true);
        areaMensajes.setWrapStyleWord(true);
        areaMensajes.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));
        JScrollPane scroll = new JScrollPane(areaMensajes);

        // Validacion: no deja escribir mas de MAX_MENSAJE caracteres (tampoco pegando texto).
        ((AbstractDocument) txtMensaje.getDocument()).setDocumentFilter(new LimiteCaracteres());
        txtMensaje.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { actualizarContador(); }
            @Override public void removeUpdate(DocumentEvent e) { actualizarContador(); }
            @Override public void changedUpdate(DocumentEvent e) { actualizarContador(); }
        });
        txtMensaje.addActionListener(e -> enviar());
        btnEnviar.setPreferredSize(new Dimension(110, 42));
        btnEnviar.addActionListener(e -> enviar());

        JPanel fila = new JPanel(new BorderLayout(8, 0));
        fila.setOpaque(false);
        fila.add(txtMensaje, BorderLayout.CENTER);
        fila.add(btnEnviar, BorderLayout.EAST);

        JPanel info = new JPanel(new BorderLayout(8, 0));
        info.setOpaque(false);
        info.add(lblAviso, BorderLayout.CENTER);
        info.add(lblContador, BorderLayout.EAST);

        JPanel pie = new JPanel(new BorderLayout(0, 4));
        pie.setOpaque(false);
        pie.add(fila, BorderLayout.CENTER);
        pie.add(info, BorderLayout.SOUTH);

        raiz.add(cabecera, BorderLayout.NORTH);
        raiz.add(scroll, BorderLayout.CENTER);
        raiz.add(pie, BorderLayout.SOUTH);
        setContentPane(raiz);
        actualizarContador();
    }

    private void aplicarTema() {
        raiz.setBackground(color("principal.fondo"));
        lblTitulo.setFont(fuente("card"));
        lblTitulo.setForeground(color("texto"));
        btnIntegrantes.setFont(fuente("estado"));

        areaMensajes.setBackground(color("tarjeta.relleno"));
        areaMensajes.setForeground(color("card.texto"));
        areaMensajes.setFont(new Font("SansSerif", Font.PLAIN, 15));

        txtMensaje.setFont(new Font("SansSerif", Font.PLAIN, 15));
        txtMensaje.setBackground(color("tarjeta.relleno"));
        txtMensaje.setForeground(color("card.texto"));
        txtMensaje.setCaretColor(color("card.texto"));
        btnEnviar.setFont(fuente("texto"));

        Font chica = new Font("SansSerif", Font.PLAIN, 12);
        lblAviso.setFont(chica);
        lblAviso.setForeground(color("texto"));
        lblContador.setFont(chica);
        lblContador.setForeground(color("texto"));
    }

    // =====================================================================
    //  Enviar (con validaciones del lado del cliente; el servidor valida igual)
    // =====================================================================

    private void enviar() {
        String texto = txtMensaje.getText().trim();
        if (texto.isEmpty()) {
            mostrarAviso("Escribe un mensaje antes de enviar.");
            Toolkit.getDefaultToolkit().beep();
            return;
        }
        if (texto.length() > Protocolo.MAX_MENSAJE) {
            mostrarAviso("Máximo " + Protocolo.MAX_MENSAJE + " caracteres.");
            return;
        }
        if (controlador.getGrupo(grupoId) == null) {
            mostrarAviso("Ya no estás en este grupo.");
            Toolkit.getDefaultToolkit().beep();
            return;
        }
        if (controlador.enviarMensajeGrupo(grupoId, texto)) {
            txtMensaje.setText("");
            mostrarAviso(" ");
        }
        // Si no se pudo, el texto se queda en la caja para no perderlo.
        txtMensaje.requestFocusInWindow();
    }

    private void actualizarContador() {
        lblContador.setText(txtMensaje.getText().length() + "/" + Protocolo.MAX_MENSAJE);
    }

    private void mostrarAviso(String texto) {
        lblAviso.setText(texto);
    }

    // =====================================================================
    //  Lo que avisa el ControladorCliente
    // =====================================================================

    @Override
    public void alAgregarLinea(String linea) {
        String actual = areaMensajes.getText();
        if (actual.startsWith("(Sin mensajes") || actual.startsWith("Cargando")) {
            areaMensajes.setText("");
        }
        areaMensajes.append(linea + "\n");
        areaMensajes.setCaretPosition(areaMensajes.getDocument().getLength());
    }

    @Override
    public void alCargarHistorial(List<String> lineas) {
        areaMensajes.setText("");
        if (lineas.isEmpty()) {
            areaMensajes.setText("(Sin mensajes todavía. Escribe el primero.)\n");
        } else {
            for (String l : lineas) {
                areaMensajes.append(l + "\n");
            }
        }
        areaMensajes.setCaretPosition(areaMensajes.getDocument().getLength());
    }

    @Override
    public void alErrorMensaje(String motivo) {
        JOptionPane.showMessageDialog(this, motivo, "No se envió el mensaje", JOptionPane.ERROR_MESSAGE);
    }

    @Override
    public void alCerrarGrupo(String motivo) {
        txtMensaje.setEnabled(false);
        btnEnviar.setEnabled(false);
        if (motivo != null && isVisible()) {
            JOptionPane.showMessageDialog(this, motivo, "Grupo " + nombreGrupo, JOptionPane.WARNING_MESSAGE);
        }
        dispose();
    }

    @Override
    public void alTraerAlFrente() {
        if (getExtendedState() == ICONIFIED) setExtendedState(NORMAL);
        toFront();
        requestFocus();
        txtMensaje.requestFocusInWindow();
    }

    /** Corta lo que pase de MAX_MENSAJE caracteres, al teclear o al pegar. */
    private static class LimiteCaracteres extends DocumentFilter {
        @Override
        public void insertString(FilterBypass fb, int offset, String texto, AttributeSet attr)
                throws BadLocationException {
            replace(fb, offset, 0, texto, attr);
        }

        @Override
        public void replace(FilterBypass fb, int offset, int largo, String texto, AttributeSet attrs)
                throws BadLocationException {
            if (texto == null) {
                super.replace(fb, offset, largo, null, attrs);
                return;
            }
            int disponible = Protocolo.MAX_MENSAJE - (fb.getDocument().getLength() - largo);
            if (disponible <= 0) {
                Toolkit.getDefaultToolkit().beep();
                return;
            }
            if (texto.length() > disponible) {
                texto = texto.substring(0, disponible);
                Toolkit.getDefaultToolkit().beep();
            }
            super.replace(fb, offset, largo, texto, attrs);
        }
    }
}
