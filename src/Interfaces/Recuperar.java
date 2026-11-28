package Interfaces;

import com.chat.cliente.ControladorCliente;
import javax.swing.*;
import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.IOException;
import static Interfaces.Inicio.color;
import static Interfaces.Inicio.fuente;

/**
 * Pantalla de recuperacion de credenciales (regla de los 3 intentos fallidos).
 */
public class Recuperar extends JFrame implements ControladorCliente.ObservadorVista {

    private final Inicio inicio;
    private final ControladorCliente controlador = ControladorCliente.getInstancia();

    private final Inicio.PanelFondo fondo = new Inicio.PanelFondo();
    private final Inicio.PanelTarjeta tarjeta = new Inicio.PanelTarjeta();
    private final JLabel lblTitulo = new JLabel("Recuperar", SwingConstants.CENTER);
    private final JLabel lblPregunta = new JLabel("Ingresa tu usuario y busca tu pregunta", SwingConstants.CENTER);
    private final JTextField txtUsuario = new JTextField();
    private final JTextField txtRespuesta = new JTextField();
    private final Inicio.CampoRedondo campoUsuario = new Inicio.CampoRedondo("Usuario", txtUsuario);
    private final Inicio.CampoRedondo campoRespuesta = new Inicio.CampoRedondo("Respuesta", txtRespuesta);
    private final Inicio.BotonRosa btnBuscar = new Inicio.BotonRosa("Buscar pregunta");
    private final Inicio.BotonRosa btnRecuperar = new Inicio.BotonRosa("Recuperar");
    private final Inicio.BotonTema btnTema = new Inicio.BotonTema();
    private final Registro.BotonAtras btnAtras = new Registro.BotonAtras();

    public Recuperar(Inicio inicio, String usuarioSugerido) {
        super("Recuperar Credenciales");
        this.inicio = inicio;
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        addWindowListener(new WindowAdapter() {
            @Override public void windowClosing(WindowEvent e) { volver(); }
        });
        setMinimumSize(new Dimension(900, 680));
        setSize(1200, 720);
        setLocationRelativeTo(null);

        if (usuarioSugerido != null) {
            txtUsuario.setText(usuarioSugerido);
        }

        btnTema.addActionListener(e -> { Inicio.alternarTema(); aplicarTema(); });
        btnAtras.addActionListener(e -> volver());
        btnBuscar.addActionListener(e -> buscarPregunta());
        btnRecuperar.addActionListener(e -> validarRespuesta());

        armarTarjeta();
        armarFondo();
        aplicarTema();
        setContentPane(fondo);
        controlador.setObservadorVista(this);
    }

    private void volver() {
        controlador.setObservadorVista(inicio);
        inicio.volver(getBounds());
        dispose();
    }

    private void buscarPregunta() {
        String usuario = txtUsuario.getText().trim();
        if (usuario.isEmpty()) {
            JOptionPane.showMessageDialog(this, "Escribe tu usuario.", "Recuperar", JOptionPane.WARNING_MESSAGE);
            return;
        }
        try {
            controlador.pedirPreguntaRecuperacion(usuario);
        } catch (IOException ex) {
            JOptionPane.showMessageDialog(this, "No se pudo conectar al servidor.",
                    "Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void validarRespuesta() {
        String usuario = txtUsuario.getText().trim();
        String respuesta = txtRespuesta.getText().trim();
        if (usuario.isEmpty() || respuesta.isEmpty()) {
            JOptionPane.showMessageDialog(this, "Completa usuario y respuesta.",
                    "Recuperar", JOptionPane.WARNING_MESSAGE);
            return;
        }
        try {
            controlador.validarRespuestaRecuperacion(usuario, respuesta);
        } catch (IOException ex) {
            JOptionPane.showMessageDialog(this, "No se pudo conectar al servidor.",
                    "Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    @Override
    public void alPreguntaRecuperacion(String pregunta) {
        lblPregunta.setText("<html><center>" + pregunta + "</center></html>");
    }

    @Override
    public void alContrasenaRecuperada(String contrasena) {
        JOptionPane.showMessageDialog(this,
                "Tu contraseña es: " + contrasena,
                "Credenciales recuperadas", JOptionPane.INFORMATION_MESSAGE);
        volver();
    }

    @Override
    public void alErrorRecuperacion(String motivo) {
        JOptionPane.showMessageDialog(this, motivo, "Recuperar", JOptionPane.ERROR_MESSAGE);
    }

    private void armarTarjeta() {
        GroupLayout gl = new GroupLayout(tarjeta);
        tarjeta.setLayout(gl);
        gl.setAutoCreateContainerGaps(false);

        gl.setHorizontalGroup(gl.createParallelGroup(GroupLayout.Alignment.TRAILING)
            .addGroup(gl.createSequentialGroup()
                .addGap(52)
                .addGroup(gl.createParallelGroup(GroupLayout.Alignment.LEADING)
                    .addComponent(lblTitulo, GroupLayout.DEFAULT_SIZE, 340, Short.MAX_VALUE)
                    .addComponent(campoUsuario, GroupLayout.DEFAULT_SIZE, 340, Short.MAX_VALUE)
                    .addComponent(btnBuscar, GroupLayout.DEFAULT_SIZE, 340, Short.MAX_VALUE)
                    .addComponent(lblPregunta, GroupLayout.DEFAULT_SIZE, 340, Short.MAX_VALUE)
                    .addComponent(campoRespuesta, GroupLayout.DEFAULT_SIZE, 340, Short.MAX_VALUE)
                    .addComponent(btnRecuperar, GroupLayout.DEFAULT_SIZE, 340, Short.MAX_VALUE))
                .addGap(52))
            .addGroup(gl.createSequentialGroup()
                .addComponent(btnAtras, 36, 36, 36)
                .addGap(30)));

        gl.setVerticalGroup(gl.createParallelGroup(GroupLayout.Alignment.LEADING)
            .addGroup(gl.createSequentialGroup()
                .addGap(40)
                .addComponent(lblTitulo)
                .addGap(20)
                .addComponent(campoUsuario, 66, 66, 66)
                .addGap(14)
                .addComponent(btnBuscar, 44, 44, 44)
                .addGap(14)
                .addComponent(lblPregunta, 40, 40, 60)
                .addGap(10)
                .addComponent(campoRespuesta, 66, 66, 66)
                .addGap(22)
                .addComponent(btnRecuperar, 50, 50, 50)
                .addGap(40))
            .addGroup(gl.createSequentialGroup()
                .addGap(36)
                .addComponent(btnAtras, 44, 44, 44)));
    }

    private void armarFondo() {
        GroupLayout gl = new GroupLayout(fondo);
        fondo.setLayout(gl);
        gl.setHorizontalGroup(gl.createParallelGroup(GroupLayout.Alignment.CENTER)
            .addGroup(gl.createSequentialGroup()
                .addContainerGap(GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE)
                .addComponent(btnTema, 44, 44, 44)
                .addGap(32))
            .addComponent(tarjeta, 450, 450, 450));
        gl.setVerticalGroup(gl.createSequentialGroup()
            .addGap(24)
            .addComponent(btnTema, 44, 44, 44)
            .addPreferredGap(LayoutStyle.ComponentPlacement.RELATED, GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE)
            .addComponent(tarjeta, GroupLayout.PREFERRED_SIZE, GroupLayout.DEFAULT_SIZE, GroupLayout.PREFERRED_SIZE)
            .addPreferredGap(LayoutStyle.ComponentPlacement.RELATED, GroupLayout.DEFAULT_SIZE, Short.MAX_VALUE));
    }

    private void aplicarTema() {
        Color texto = color("texto");
        lblTitulo.setFont(fuente("titulo"));
        lblTitulo.setForeground(texto);
        lblPregunta.setFont(fuente("enlace"));
        lblPregunta.setForeground(texto);

        for (JTextField t : new JTextField[]{txtUsuario, txtRespuesta}) {
            t.setOpaque(false);
            t.setBorder(null);
            t.setFont(fuente("texto"));
            t.setForeground(texto);
            t.setCaretColor(texto);
        }
        btnBuscar.setFont(fuente("enlace"));
        btnRecuperar.setFont(fuente("boton"));
        campoUsuario.setFont(fuente("etiqueta"));
        campoRespuesta.setFont(fuente("etiqueta"));
        fondo.cargarImagen();
        getContentPane().repaint();
        repaint();
    }
}
