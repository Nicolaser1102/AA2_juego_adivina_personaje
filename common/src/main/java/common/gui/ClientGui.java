package common.gui;

import java.awt.Dimension;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.IOException;
import java.util.function.Consumer;

import javax.swing.JDialog;
import javax.swing.SwingUtilities;
import javax.swing.WindowConstants;

/**
 * The ClientGui class is a GUI frontend that displays an image grid, an input text box,
 * a button, and a text area for status.  (CODIGO BASE - Assignment3Starter)
 *
 * Methods of Interest
 * ----------------------
 * show(boolean modal) - Shows the GUI frame with the current state
 * newGame(int dimension) - Start a new game with a grid of dimension x dimension size
 * insertImage(String filename, int row, int col) - Inserts an image into the grid
 * appendOutput(String message) - Appends text to the output panel
 * submitClicked() - Button handler for the submit button in the output panel
 *
 * [Cambios para integrarla con la red]
 * - Ahora implementa OutputPanel.EventHandlers. En el codigo base se hacia
 *   "(EventHandlers) this" sin implementar la interfaz -> ClassCastException al arrancar.
 * - setSubmitListener(...): el cliente de red recibe cada texto que escribe el usuario.
 * - showImage(byte[]): muestra la imagen que llega del servidor (Base64 -> bytes).
 * - Todos los metodos publicos son seguros para llamarse desde el hilo de red
 *   (internamente usan SwingUtilities.invokeLater).
 * - setOnClose(...): avisa al cliente cuando el usuario cierra la ventana.
 */
public class ClientGui implements OutputPanel.EventHandlers {

  JDialog frame;
  PicturePanel picturePanel;
  OutputPanel outputPanel;

  private Consumer<String> submitListener = text -> { };
  private Runnable onClose = () -> { };

  /**
   * Construct dialog
   */
  public ClientGui() {
    this("Cliente");
  }

  /** [Agregado] Constructor con titulo de ventana. */
  public ClientGui(String title) {
    frame = new JDialog();
    frame.setTitle(title);
    frame.setLayout(new GridBagLayout());
    frame.setMinimumSize(new Dimension(600, 760));
    frame.setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
    frame.addWindowListener(new WindowAdapter() {
      @Override
      public void windowClosed(WindowEvent e) {
        onClose.run();
      }
    });

    // setup the top picture frame
    picturePanel = new PicturePanel();
    GridBagConstraints c = new GridBagConstraints();
    c.gridx = 0;
    c.gridy = 0;
    c.weighty = 0.25;
    frame.add(picturePanel, c);

    // setup the input, button, and output area
    c = new GridBagConstraints();
    c.gridx = 0;
    c.gridy = 1;
    c.weighty = 0.75;
    c.weightx = 1;
    c.fill = GridBagConstraints.BOTH;
    outputPanel = new OutputPanel();
    outputPanel.addEventHandlers(this);
    frame.add(outputPanel, c);
  }

  /**
   * Shows the current state in the GUI
   * @param makeModal - true to make a modal window, false disables modal behavior
   */
  public void show(boolean makeModal) {
    runOnUi(() -> {
      frame.pack();
      frame.setLocationRelativeTo(null);
      frame.setModal(makeModal);
      frame.setVisible(true);
    });
  }

  /**
   * Creates a new game and set the size of the grid
   * @param dimension - the size of the grid will be dimension x dimension
   */
  public void newGame(int dimension) {
    runOnUi(() -> {
      picturePanel.newGame(dimension);
      outputPanel.appendOutput("Started new game with a " + dimension + "x" + dimension + " board.");
    });
  }

  /**
   * Insert an image into the grid at position (col, row)
   *
   * @param filename - filename relative to the root directory
   * @param row - the row to insert into
   * @param col - the column to insert into
   * @return true if successful, false if an invalid coordinate was provided
   * @throws IOException An error occured with your image file
   */
  public boolean insertImage(String filename, int row, int col) throws IOException {
    String error = "";
    try {
      // insert the image
      if (picturePanel.insertImage(filename, row, col)) {
        // put status in output
        outputPanel.appendOutput("Inserting " + filename + " in position (" + row + ", " + col + ")");
        return true;
      }
      error = "File(\"" + filename + "\") not found.";
    } catch (PicturePanel.InvalidCoordinateException e) {
      // put error in output
      error = e.toString();
    }
    outputPanel.appendOutput(error);
    return false;
  }

  /** [Agregado] Muestra una imagen recibida por la red (bytes de un JPG/PNG). */
  public void showImage(byte[] imageBytes) {
    runOnUi(() -> {
      if (!picturePanel.showImage(imageBytes)) {
        outputPanel.appendOutput("[!] La imagen recibida no tiene un formato valido.");
      }
      frame.revalidate();
      frame.repaint();
    });
  }

  /**
   * Appends text to the output panel (seguro desde cualquier hilo).
   */
  public void appendOutput(String message) {
    runOnUi(() -> outputPanel.appendOutput(message));
  }

  /** [Agregado] Cambia el titulo de la ventana (lo usamos para el temporizador). */
  public void setTitle(String title) {
    runOnUi(() -> frame.setTitle(title));
  }

  /** [Agregado] Bloquea o habilita la entrada de texto. */
  public void setInputEnabled(boolean enabled) {
    runOnUi(() -> outputPanel.setInputEnabled(enabled));
  }

  /** [Agregado] Registra quien procesa el texto que escribe el usuario. */
  public void setSubmitListener(Consumer<String> listener) {
    this.submitListener = listener == null ? text -> { } : listener;
  }

  /** [Agregado] Accion a ejecutar cuando el usuario cierra la ventana. */
  public void setOnClose(Runnable onClose) {
    this.onClose = onClose == null ? () -> { } : onClose;
  }

  /** [Agregado] Cierra la ventana. */
  public void close() {
    runOnUi(() -> frame.dispose());
  }

  /**
   * Submit button handling
   *
   * Toma el texto, lo muestra en la salida, limpia la caja y se lo entrega al cliente de red.
   */
  @Override
  public void submitClicked() {
    // Pulls the input box text
    String input = outputPanel.getInputText().trim();
    // if has input
    if (input.length() > 0) {
      // append input to the output panel
      outputPanel.appendOutput("> " + input);
      // clear input text box
      outputPanel.setInputText("");
      submitListener.accept(input);
    }
  }

  /**
   * Key listener for the input text box
   */
  @Override
  public void inputUpdated(String input) {
    if (input.equals("surprise")) {
      outputPanel.appendOutput("You found me!");
    }
  }

  private static void runOnUi(Runnable r) {
    if (SwingUtilities.isEventDispatchThread()) {
      r.run();
    } else {
      SwingUtilities.invokeLater(r);
    }
  }
}
