import javax.swing.*;
import java.awt.*;
import java.io.*;
import java.net.*;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

public class MultiChatServerGUI extends JFrame {

    private JTextArea chatArea;
    private ServerSocket serverSocket;
    private final Map<String, ClientHandler> clients = Collections.synchronizedMap(new LinkedHashMap<>());

    public MultiChatServerGUI() {
        setTitle("Chat Server");
        setSize(600, 400);
        setDefaultCloseOperation(EXIT_ON_CLOSE);

        chatArea = new JTextArea();
        chatArea.setEditable(false);
        add(new JScrollPane(chatArea), BorderLayout.CENTER);

        startServer();
    }

    private void startServer() {
        new Thread(() -> {
            try {
                serverSocket = new ServerSocket(1234);
                log("Server started on port 1234...");

                while (true) {
                    Socket socket = serverSocket.accept();
                    new ClientHandler(socket).start();
                }
            } catch (IOException e) {
                log("Server stopped");
            }
        }).start();
    }

    private void log(String msg) {
        SwingUtilities.invokeLater(() -> chatArea.append(msg + "\n"));
    }

    private void routeTextMessage(String message, java.util.List<String> targets, String sender) {
        synchronized (clients) {
            if (targets.contains("ALL")) {
                for (ClientHandler c : clients.values()) c.sendText("[" + sender + "]: " + message);
            } else {
                for (String u : targets) {
                    ClientHandler c = clients.get(u);
                    if (c != null) c.sendText("[PM from " + sender + "]: " + message);
                }
                ClientHandler senderC = clients.get(sender);
                if (senderC != null) senderC.sendText("[You to " + targets + "]: " + message);
            }
        }
        log("[" + sender + " -> " + targets + "]: " + message);
    }

    private void routeImageMessage(String sender, byte[] data, java.util.List<String> targets) {
        synchronized (clients) {
            if (targets.contains("ALL")) {
                for (ClientHandler c : clients.values()) c.sendImage(sender, data);
            } else {
                for (String u : targets) {
                    ClientHandler c = clients.get(u);
                    if (c != null) c.sendImage(sender, data);
                }
                ClientHandler senderC = clients.get(sender);
                if (senderC != null) senderC.sendImage(sender, data);
            }
        }
        log("[" + sender + " -> " + targets + "]: Sent image");
    }

    private void routeFileMessage(String sender, String filename, byte[] data, java.util.List<String> targets) {
        synchronized (clients) {
            if (targets.contains("ALL")) {
                for (ClientHandler c : clients.values()) c.sendFile(sender, filename, data);
            } else {
                for (String u : targets) {
                    ClientHandler c = clients.get(u);
                    if (c != null) c.sendFile(sender, filename, data);
                }
                ClientHandler senderC = clients.get(sender);
                if (senderC != null) senderC.sendFile(sender, filename, data);
            }
        }
        log("[" + sender + " -> " + targets + "]: Sent file " + filename);
    }

    private void routeVoiceMessage(String sender, byte[] data, java.util.List<String> targets) {
        synchronized (clients) {
            if (targets.contains("ALL")) {
                for (ClientHandler c : clients.values()) c.sendVoice(sender, data);
            } else {
                for (String u : targets) {
                    ClientHandler c = clients.get(u);
                    if (c != null) c.sendVoice(sender, data);
                }
                ClientHandler senderC = clients.get(sender);
                if (senderC != null) senderC.sendVoice(sender, data);
            }
        }
        log("[" + sender + " -> " + targets + "]: Sent voice message");
    }

    private void updateUserList() {
        String userList = String.join(",", clients.keySet());
        for (ClientHandler client : clients.values()) client.sendUserList(userList);
    }

    private class ClientHandler extends Thread {
        private Socket socket;
        private String username;
        private DataInputStream dataIn;
        private DataOutputStream dataOut;

        public ClientHandler(Socket socket) { this.socket = socket; }

        public void run() {
            try {
                dataIn = new DataInputStream(socket.getInputStream());
                dataOut = new DataOutputStream(socket.getOutputStream());

                username = dataIn.readUTF();
                if (username == null || username.isEmpty()) return;

                synchronized (clients) {
                    if (clients.containsKey(username)) {
                        dataOut.writeUTF("USERNAME_TAKEN");
                        socket.close();
                        return;
                    }
                    clients.put(username, this);
                }

                log(username + " joined the chat");
                updateUserList();
                routeTextMessage(username + " joined the chat", Collections.singletonList("ALL"), "SYSTEM");

                while (true) {
                    String header = dataIn.readUTF();
                    if (header.startsWith("TEXT|")) {
                        String[] parts = header.split("\\|", 3);
                        if (parts.length == 3) {
                            java.util.List<String> targets = Arrays.asList(parts[1].split(","));
                            routeTextMessage(parts[2], targets, username);
                        }
                    } else if (header.startsWith("IMAGE|")) {
                        String[] parts = header.split("\\|", 3);
                        java.util.List<String> targets = Arrays.asList(parts[1].split(","));
                        int length = Integer.parseInt(parts[2]);
                        byte[] data = new byte[length];
                        dataIn.readFully(data);
                        routeImageMessage(username, data, targets);
                    } else if (header.startsWith("FILE|")) {
                        String[] parts = header.split("\\|", 4);
                        java.util.List<String> targets = Arrays.asList(parts[1].split(","));
                        String filename = parts[2];
                        int length = Integer.parseInt(parts[3]);
                        byte[] data = new byte[length];
                        dataIn.readFully(data);
                        routeFileMessage(username, filename, data, targets);
                    } else if (header.startsWith("VOICE|")) {
                        String[] parts = header.split("\\|", 3);
                        java.util.List<String> targets = Arrays.asList(parts[1].split(","));
                        int length = Integer.parseInt(parts[2]);
                        byte[] data = new byte[length];
                        dataIn.readFully(data);
                        routeVoiceMessage(username, data, targets);
                    }
                }

            } catch (IOException e) {
                log(username + " disconnected unexpectedly");
            } finally {
                synchronized (clients) { clients.remove(username); }
                routeTextMessage(username + " left the chat", Collections.singletonList("ALL"), "SYSTEM");
                updateUserList();
                try { socket.close(); } catch (IOException ignored) {}
            }
        }

        public void sendText(String msg) {
            try { dataOut.writeUTF("TEXT|" + msg); } catch (IOException ignored) {}
        }

        public void sendImage(String sender, byte[] data) {
            try {
                dataOut.writeUTF("IMAGE|ALL|" + data.length);
                dataOut.write(data);
                dataOut.flush();
            } catch (IOException ignored) {}
        }

        public void sendFile(String sender, String filename, byte[] data) {
            try {
                dataOut.writeUTF("FILE|ALL|" + filename + "|" + data.length);
                dataOut.write(data);
                dataOut.flush();
            } catch (IOException ignored) {}
        }

        public void sendVoice(String sender, byte[] data) {
            try {
                dataOut.writeUTF("VOICE|ALL|" + data.length);
                dataOut.write(data);
                dataOut.flush();
            } catch (IOException ignored) {}
        }

        public void sendUserList(String userList) {
            try { dataOut.writeUTF("USERLIST|" + userList); } catch (IOException ignored) {}
        }
    }

    public static void main(String[] args) {
        new MultiChatServerGUI().setVisible(true);
    }
}