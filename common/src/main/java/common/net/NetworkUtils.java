package common.net;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/**
 * Envio y recepcion de mensajes sobre TCP con "framing" por longitud.
 *
 * Basado en NetworkUtils del codigo base (activity1). Cada mensaje viaja como:
 *   [4 bytes: longitud N (int big-endian)] [N bytes: JSON en UTF-8]
 *
 * Mejoras respecto al codigo base:
 *  - Usa readFully(): el original hacia un solo read(), que con mensajes grandes
 *    (imagenes en Base64) puede devolver datos incompletos.
 *  - Limita el tamano maximo de un mensaje para que un cliente malicioso no pueda
 *    hacer que el servidor reserve memoria sin limite.
 *  - Distingue "conexion cerrada" (devuelve null) de un error real (excepcion).
 */
public final class NetworkUtils {

    /** Tamano maximo aceptado para un mensaje (8 MB). */
    public static final int MAX_MESSAGE_BYTES = 8 * 1024 * 1024;

    private NetworkUtils() {
    }

    /** Envia un bloque de bytes precedido por su longitud. */
    public static void send(OutputStream out, byte[] bytes) throws IOException {
        DataOutputStream dos = new DataOutputStream(out);
        dos.writeInt(bytes.length);
        dos.write(bytes);
        dos.flush();
    }

    /**
     * Recibe un bloque de bytes.
     *
     * @return los bytes del mensaje, o null si el otro extremo cerro la conexion.
     * @throws MessageTooLargeException si la longitud anunciada es invalida.
     * @throws IOException ante errores de red (incluye SocketTimeoutException).
     */
    public static byte[] receive(InputStream in) throws IOException {
        DataInputStream dis = new DataInputStream(in);
        int length;
        try {
            length = dis.readInt();
        } catch (EOFException e) {
            return null; // el otro extremo cerro la conexion
        }
        if (length < 0 || length > MAX_MESSAGE_BYTES) {
            throw new MessageTooLargeException(length);
        }
        byte[] data = new byte[length];
        try {
            dis.readFully(data);
        } catch (EOFException e) {
            return null; // se corto a mitad de mensaje
        }
        return data;
    }

    /** Se lanza cuando llega una longitud de mensaje imposible o demasiado grande. */
    public static class MessageTooLargeException extends IOException {
        private static final long serialVersionUID = 1L;

        public MessageTooLargeException(int length) {
            super("Longitud de mensaje invalida: " + length + " bytes (maximo " + MAX_MESSAGE_BYTES + ")");
        }
    }
}
