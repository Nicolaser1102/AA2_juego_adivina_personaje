package common.gui;

import java.awt.Dimension;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.event.ActionEvent;
import java.awt.event.ActionListener;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.util.ArrayList;

import javax.swing.JButton;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;

/**
 * The output panel that includes an input box, a submit button, and an output
 * text area.  (CODIGO BASE - Assignment3Starter)
 *
 * Methods of interest
 * ----------------------
 * getInputText() - Get the input text box text
 * setInputText(String newText) - Set the input text box text
 * addEventHandlers(EventHandlers handlerObj) - Add event listeners
 * appendOutput(String message) - Add message to output text
 *
 * [Agregado para el juego]
 * - La tecla ENTER tambien envia (igual que el boton Submit).
 * - El area de salida no es editable, hace salto de linea y se desplaza sola al final.
 * - setInputEnabled(boolean) para bloquear la entrada cuando la conexion se cierra.
 */
public class OutputPanel extends JPanel {

  // Needed because JPanel is Serializable
  private static final long serialVersionUID = 2L;

  /**
   * Generic event handler for events generated in the panel GUI
   *
   * Uses Observer pattern
   */
  public interface EventHandlers {
    // Executes for every key press in the input textbox
    void inputUpdated(String input);

    // executes when the submit button is clicked
    void submitClicked();
  }

  private JTextField input;
  private JButton submit;
  private JTextArea area;

  private ArrayList<EventHandlers> handlers = new ArrayList<>();

  /**
   * Constructor
   */
  public OutputPanel() {
    setLayout(new GridBagLayout());

    // Setup input text box
    GridBagConstraints c = new GridBagConstraints();
    c.fill = GridBagConstraints.HORIZONTAL;
    c.gridx = 0;
    c.gridy = 0;
    c.weightx = 0.75;
    input = new JTextField();
    input.addKeyListener(new KeyAdapter() {
      public void keyReleased(KeyEvent e) {
        JTextField textField = (JTextField) e.getSource();
        for (EventHandlers handler : handlers) {
          handler.inputUpdated(textField.getText());
        }
      }
    });
    // [Agregado] ENTER = Submit
    input.addActionListener(e -> fireSubmit());
    add(input, c);

    // Setup submit button
    c = new GridBagConstraints();
    c.fill = GridBagConstraints.HORIZONTAL;
    c.gridx = 1;
    c.gridy = 0;
    submit = new JButton("Submit");
    submit.addActionListener(new ActionListener() {
      @Override
      public void actionPerformed(ActionEvent evt) {
        if (evt.getSource() == submit) {
          fireSubmit();
        }
      }
    });
    add(submit, c);

    // Setup scrollable output text area
    c = new GridBagConstraints();
    c.fill = GridBagConstraints.BOTH;
    c.gridx = 0;
    c.gridy = 1;
    c.gridwidth = 2;
    c.weightx = 1;
    c.weighty = 0.75;
    area = new JTextArea();
    area.setEditable(false);
    area.setLineWrap(true);
    area.setWrapStyleWord(true);
    area.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 13));
    JScrollPane pane = new JScrollPane(area);
    pane.setPreferredSize(new Dimension(560, 260));
    add(pane, c);
  }

  private void fireSubmit() {
    for (EventHandlers handler : handlers) {
      handler.submitClicked();
    }
  }

  /**
   * Get input text box text
   * @return input box value
   */
  public String getInputText() {
    return input.getText();
  }

  /**
   * Set input text box text
   * @param newText the text to put in the text box
   */
  public void setInputText(String newText) {
    input.setText(newText);
  }

  /**
   * Register event observers
   * @param handlerObj
   */
  public void addEventHandlers(EventHandlers handlerObj) {
    handlers.add(handlerObj);
  }

  /**
   * Append a message to the output panel
   * @param message - the message to print
   */
  public void appendOutput(String message) {
    area.append(message + "\n");
    area.setCaretPosition(area.getDocument().getLength());
  }

  /** [Agregado] Habilita o bloquea la caja de texto y el boton. */
  public void setInputEnabled(boolean enabled) {
    input.setEnabled(enabled);
    submit.setEnabled(enabled);
    if (enabled) {
      input.requestFocusInWindow();
    }
  }
}
