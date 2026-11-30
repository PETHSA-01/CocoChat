package Interfaces;

import com.chat.cliente.ControladorCliente;
import com.chat.cliente.ControladorCliente.GrupoResumen;
import static Interfaces.Inicio.color;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import javax.swing.JComponent;
import javax.swing.JOptionPane;

/**
 * Seccion «Grupos» (Opcion 3 del profe) - EQUIPO 3.
 *
 * Muestra los grupos en los que soy integrante. Al hacer clic en uno:
 *   - Abrir chat ......... chat del grupo con todo su historial (VentanaChatGrupo)
 *   - Integrantes ........ ver integrantes, agregar (solo el creador) y salir
 *
 * TODO (creacion e invitaciones): boton "Crear grupo" e "Invitaciones (n)",
 * igual que la barra de Amigos.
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
        if (grupos.isEmpty()) return mensajeVacio("Aún no perteneces a ningún grupo");
        return apilar(List.of(
            seccion("Grupos", color("seccion.activa"), grupos, TipoAvatar.GRUPO, false)));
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
