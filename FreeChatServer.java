import java.io.*;
import java.net.*;
import java.security.MessageDigest;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

public class FreeChatServer {
    private static final int PORT = 8765;
    private static final Set<ClientHandler> clients = ConcurrentHashMap.newKeySet();

    public static void main(String[] args) {
        System.out.println("==========================================");
        System.out.println(" Free Chat Native Java Server (Port " + PORT + ")");
        System.out.println(" Made in Arsan Hacker Group");
        System.out.println("==========================================");

        try (ServerSocket serverSocket = new ServerSocket(PORT)) {
            while (true) {
                Socket socket = serverSocket.accept();
                ClientHandler client = new ClientHandler(socket);
                clients.add(client);
                new Thread(client).start();
            }
        } catch (IOException e) {
            System.err.println("Server error: " + e.getMessage());
        }
    }

    static void broadcast(String message, ClientHandler sender) {
        for (ClientHandler client : clients) {
            client.sendWebSocketText(message);
        }
    }

    static void removeClient(ClientHandler client) {
        clients.remove(client);
    }

    private static class ClientHandler implements Runnable {
        private final Socket socket;
        private InputStream in;
        private OutputStream out;
        private boolean isHandshakeComplete = false;

        public ClientHandler(Socket socket) {
            this.socket = socket;
        }

        @Override
        public void run() {
            try {
                in = socket.getInputStream();
                out = socket.getOutputStream();

                if (!doHandshake()) {
                    socket.close();
                    return;
                }

                while (true) {
                    String message = readWebSocketFrame();
                    if (message == null) break;
                    broadcast(message, this);
                }
            } catch (Exception ignored) {
            } finally {
                removeClient(this);
                try {
                    socket.close();
                } catch (IOException ignored) {}
            }
        }

        private boolean doHandshake() throws Exception {
            BufferedReader reader = new BufferedReader(new InputStreamReader(in));
            String line;
            String key = null;

            while ((line = reader.readLine()) != null && !line.isEmpty()) {
                if (line.toLowerCase().startsWith("sec-websocket-key:")) {
                    key = line.split(":", 2)[1].trim();
                }
            }

            if (key == null) return false;

            String acceptKey = Base64.getEncoder().encodeToString(
                    MessageDigest.getInstance("SHA-1").digest((key + "258EAFA5-E914-47DA-95CA-C5AB0DC85B11").getBytes("UTF-8"))
            );

            byte[] response = ("HTTP/1.1 101 Switching Protocols\r\n"
                    + "Upgrade: websocket\r\n"
                    + "Connection: Upgrade\r\n"
                    + "Sec-WebSocket-Accept: " + acceptKey + "\r\n\r\n").getBytes("UTF-8");

            out.write(response);
            out.flush();
            isHandshakeComplete = true;
            return true;
        }

        private String readWebSocketFrame() throws IOException {
            int b1 = in.read();
            if (b1 == -1) return null;

            int opcode = b1 & 0x0F;
            if (opcode == 8) return null; // Close opcode

            int b2 = in.read();
            if (b2 == -1) return null;

            boolean isMasked = (b2 & 0x80) != 0;
            long payloadLength = b2 & 0x7F;

            if (payloadLength == 126) {
                int b3 = in.read();
                int b4 = in.read();
                payloadLength = ((b3 & 0xFF) << 8) | (b4 & 0xFF);
            } else if (payloadLength == 127) {
                payloadLength = 0;
                for (int i = 0; i < 8; i++) {
                    payloadLength = (payloadLength << 8) | (in.read() & 0xFF);
                }
            }

            byte[] maskingKey = new byte[4];
            if (isMasked) {
                for (int i = 0; i < 4; i++) maskingKey[i] = (byte) in.read();
            }

            byte[] payload = new byte[(int) payloadLength];
            int readTotal = 0;
            while (readTotal < payloadLength) {
                int r = in.read(payload, readTotal, (int) payloadLength - readTotal);
                if (r == -1) return null;
                readTotal += r;
            }

            if (isMasked) {
                for (int i = 0; i < payload.length; i++) {
                    payload[i] = (byte) (payload[i] ^ maskingKey[i % 4]);
                }
            }

            return new String(payload, "UTF-8");
        }

        public synchronized void sendWebSocketText(String text) {
            try {
                byte[] rawData = text.getBytes("UTF-8");
                ByteArrayOutputStream frame = new ByteArrayOutputStream();
                frame.write(0x81); // Text frame

                if (rawData.length <= 125) {
                    frame.write(rawData.length);
                } else if (rawData.length <= 65535) {
                    frame.write(126);
                    frame.write((rawData.length >> 8) & 0xFF);
                    frame.write(rawData.length & 0xFF);
                } else {
                    frame.write(127);
                    for (int i = 7; i >= 0; i--) {
                        frame.write((int) ((rawData.length >> (8 * i)) & 0xFF));
                    }
                }

                frame.write(rawData);
                out.write(frame.toByteArray());
                out.flush();
            } catch (IOException ignored) {}
        }
    }
}
