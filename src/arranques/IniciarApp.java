package arranques;

import com.chat.servidor.ManejadorAuth;
import com.chat.servidor.ManejadorChats;
import com.chat.servidor.ManejadorGrupos;
import com.chat.servidor.ServidorSocket;
import com.chat.servidor.VentanaLog;
import com.chat.servidor.bd.ConexionBD;
import Interfaces.Inicio;
import java.io.IOException;
import javax.swing.SwingUtilities;

public class IniciarApp {
    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            VentanaLog log = new VentanaLog();
            log.setVisible(true);

            ServidorSocket servidor = new ServidorSocket(ServidorSocket.PUERTO_DEFECTO, log);
            ConexionBD.inicializar(log);
            servidor.getDespachador().registrar(new ManejadorAuth());
            servidor.getDespachador().registrar(new ManejadorChats());
            ManejadorGrupos grupos = new ManejadorGrupos();
            servidor.getDespachador().registrar(grupos);
            grupos.limpiarGruposIncompletos(log);
            Runtime.getRuntime().addShutdownHook(new Thread(servidor::detener));

            try {
                servidor.iniciar();
            } catch (IOException e) {
                log.registrar("No se pudo abrir el puerto: " + e.getMessage());
            }

            new Inicio().setVisible(true);
        });
    }
}