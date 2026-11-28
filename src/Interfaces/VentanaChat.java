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
 * EQUIPO 2 - Ventana de chat individual.
 *
 * La misma clase sirve para los dos tipos de chat, pero son chats DISTINTOS:
 *   - TEMPORAL (se abre desde Descubrir): solo con usuarios conectados y se
 *     borra cuando cualquiera de los dos sale del sistema.
 *   - AMIGO (se abre desde Amigos): se guarda en el servidor y se puede
 *     escribir aunque el amigo este desconectado.
 *
 * Para abrirla usen VentanaChat.abrir(...): si ya hay una ventana de ese chat
 * la trae al frente en lugar de abrir otra.
 */
public class VentanaChat extends JFrame implements ControladorCliente.ObservadorChat {

    private final ControladorCliente controlador = ControladorCliente.getInstancia();
    private final String otroUsuario;
    private final String tipo; // Protocolo.TEMPORAL o Protocolo.AMIGO
    private final boolean esTemporal;

    private final JLabel lblTitulo = new JLabel("", SwingConstants.LEFT);
    private final JLabel lblEstado = new JLabel("", SwingConstants.RIGHT);
    private final JLabel lblAviso = new JLabel(" ", SwingConstants.LEFT);
    private final JLabel lblContador = new JLabel("", SwingConstants.RIGHT);
    private final JTextArea areaMensajes = new JTextArea();
    private final JTextField txtMensaje = new JTextField();
    private final JButton btnEnviar = new Inicio.BotonRosa("Enviar");
    private final JPanel raiz = new JPanel(new BorderLayout(10, 10));

    /** false cuando el chat temporal se elimino (el otro salio). */
    private boolean chatActivo = true;

    /** Abre el chat o, si ya estaba abierto, lo trae al frente. */
    public static void abrir(String otroUsuario, String tipo, boolean enLinea) {
        ControladorCliente.ObservadorChat existente =
                ControladorCliente.getInstancia().getChatAbierto(tipo, otroUsuario);
        if (existente != null) {
            existente.alTraerAlFrente();
            return;
        }
        new VentanaChat(otroUsuario, tipo, enLinea).setVisible(true);
    }

    public VentanaChat(String otroUsuario, String tipo, boolean enLineaInicial) {
        super((Protocolo.TEMPORAL.equals(tipo) ? "Chat temporal - " : "Chat con amigo - ") + otroUsuario);
        this.otroUsuario = otroUsuario;
        this.tipo = tipo;
        this.esTemporal = Protocolo.TEMPORAL.equals(tipo);

        setSize(520, 620);
        setMinimumSize(new Dimension(420, 480));
        setLocationRelativeTo(null);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);

        armarUI();
        aplicarTema();
        alCambiarEstado(enLineaInicial);

        controlador.registrarChat(tipo, otroUsuario, this);

        if (esTemporal) {
            for (String linea : controlador.getHistorialTemporal(otroUsuario)) {
                areaMensajes.append(linea + "\n");
            }
            if (areaMensajes.getText().isEmpty()) {
                mostrarAviso("Chat temporal: se borra cuando cualquiera de los dos salga del sistema.");
            }
        } else {
            areaMensajes.setText("Cargando historial...\n");
            controlador.pedirHistorialAmigo(otroUsuario);
        }

        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosed(WindowEvent e) {
                controlador.quitarChat(tipo, otroUsuario, VentanaChat.this);
            }
        });
    }

    private void armarUI() {
        raiz.setBorder(BorderFactory.createEmptyBorder(16, 16, 16, 16));

        JPanel cabecera = new JPanel(new BorderLayout(8, 0));
        cabecera.setOpaque(false);
        lblTitulo.setText((esTemporal ? "Chat temporal: " : "Amigo: ") + otroUsuario);
        cabecera.add(lblTitulo, BorderLayout.WEST);
        cabecera.add(lblEstado, BorderLayout.EAST);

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
        lblEstado.setFont(fuente("estado"));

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
    //  Enviar (con validaciones del lado del cliente)
    // =====================================================================

    private void enviar() {
        if (!chatActivo) {
            mostrarAviso("Este chat temporal ya no existe. Ciérralo y abre uno nuevo.");
            Toolkit.getDefaultToolkit().beep();
            return;
        }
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
        if (esTemporal && !controlador.estaEnLinea(otroUsuario)) {
            mostrarAviso(otroUsuario + " está desconectado: no se puede enviar.");
            Toolkit.getDefaultToolkit().beep();
            return;
        }
        if (controlador.enviarMensaje(otroUsuario, tipo, texto)) {
            txtMensaje.setText("");
            mostrarAviso(" ");
        }
        // Si no se pudo, el texto se queda en la caja para no perderlo.
        txtMensaje.requestFocusInWindow();
    }

    private void actualizarContador() {
        int n = txtMensaje.getText().length();
        lblContador.setText(n + "/" + Protocolo.MAX_MENSAJE);
    }

    private void mostrarAviso(String texto) {
        lblAviso.setText(texto);
    }

    private void activar(boolean activo) {
        chatActivo = activo;
        txtMensaje.setEnabled(activo);
        btnEnviar.setEnabled(activo);
    }

    // =====================================================================
    //  Lo que avisa el ControladorCliente
    // =====================================================================

    @Override
    public void alAgregarLinea(String linea) {
        if (areaMensajes.getText().startsWith("(Sin mensajes") || areaMensajes.getText().startsWith("Cargando")) {
            areaMensajes.setText("");
        }
        areaMensajes.append(linea + "\n");
        areaMensajes.setCaretPosition(areaMensajes.getDocument().getLength());
    }

    @Override
    public void alCambiarEstado(boolean enLinea) {
        if (esTemporal) {
            lblEstado.setText(enLinea ? "En línea" : "Desconectado");
            if (enLinea && !chatActivo) {
                // Volvio a entrar: es un chat temporal NUEVO, empieza vacio.
                areaMensajes.setText("");
                activar(true);
                mostrarAviso(otroUsuario + " volvió a conectarse. Este es un chat temporal nuevo.");
            }
        } else {
            lblEstado.setText(enLinea ? "En línea" : "Desconectado (le llegará al conectarse)");
        }
        lblEstado.setForeground(color(enLinea ? "estado.enlinea" : "estado.desconectado"));
    }

    @Override
    public void alChatTemporalCerrado(String motivo) {
        if (!esTemporal) return;
        areaMensajes.setText("");
        activar(false);
        mostrarAviso("Chat temporal eliminado.");
        JOptionPane.showMessageDialog(this, motivo, "Chat temporal eliminado", JOptionPane.WARNING_MESSAGE);
    }

    @Override
    public void alAmistadEliminada(String motivo) {
        if (esTemporal) return;
        areaMensajes.setText("");
        activar(false);
        JOptionPane.showMessageDialog(this, motivo, "Chat de amigos", JOptionPane.WARNING_MESSAGE);
        dispose();
    }

    @Override
    public void alErrorMensaje(String motivo) {
        JOptionPane.showMessageDialog(this, motivo, "No se envió el mensaje", JOptionPane.ERROR_MESSAGE);
        if (esTemporal && !controlador.estaEnLinea(otroUsuario)) {
            areaMensajes.setText("");
            activar(false);
            mostrarAviso("Chat temporal eliminado.");
        }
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
    public void alSesionTerminada(String motivo) {
        if (motivo != null && isVisible()) {
            JOptionPane.showMessageDialog(this, motivo, "Sesión terminada", JOptionPane.WARNING_MESSAGE);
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
