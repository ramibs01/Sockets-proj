import java.awt.*;
import java.io.*;
import java.net.DatagramPacket;
import java.net.InetAddress;
import java.net.MulticastSocket;
import java.util.*;
import javax.swing.*;

public class MulticastReceiverGUI extends JFrame {

    private JPanel chatPanel;
    private MulticastSocket socket;
    private InetAddress group;
    private int port = 4446;
    private Map<Integer, byte[]> imageChunks = new HashMap<>();
    private int totalChunks = 0;

    public MulticastReceiverGUI() {
        setTitle("Multicast Receiver");
        setSize(450, 300);
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setLayout(new BorderLayout());

        chatPanel = new JPanel();
        chatPanel.setLayout(new BoxLayout(chatPanel, BoxLayout.Y_AXIS));

        add(new JScrollPane(chatPanel), BorderLayout.CENTER);

        initMulticast();
        startListening();

        setVisible(true);
    }

    private void initMulticast() {
        try {
            group = InetAddress.getByName("230.0.0.1");
            socket = new MulticastSocket(port);
            socket.joinGroup(group);
            System.out.println("Joined multicast group " + group.getHostAddress());
        } catch (Exception e) {
            System.out.println("Init error: " + e.getMessage());
        }
    }

    private void startListening() {
        Thread t = new Thread(() -> {
            try {
                byte[] buffer = new byte[65535];
                while (true) {
                    DatagramPacket packet = new DatagramPacket(buffer, buffer.length);
                    socket.receive(packet);

                    ByteArrayInputStream bais = new ByteArrayInputStream(packet.getData(), 0, packet.getLength());
                    DataInputStream dis = new DataInputStream(bais);
                    char type = dis.readChar();

                    if (type == 'T') {
                        String msg = dis.readUTF();
                        SwingUtilities.invokeLater(() -> {
                            JLabel msgLabel = new JLabel("RECEIVED: " + msg);
                            chatPanel.add(msgLabel);
                            chatPanel.revalidate();
                            chatPanel.repaint();
                        });
                    } else if (type == 'I') {
                        int seq = dis.readInt();
                        int total = dis.readInt();
                        byte[] chunk = new byte[dis.available()];
                        dis.readFully(chunk);

                        synchronized (imageChunks) {
                            imageChunks.put(seq, chunk);
                            totalChunks = total;
                            if (imageChunks.size() == totalChunks) {
                                // Assemble image
                                ByteArrayOutputStream baos = new ByteArrayOutputStream();
                                for (int i = 0; i < totalChunks; i++) {
                                    baos.write(imageChunks.get(i));
                                }
                                byte[] imageData = baos.toByteArray();
                                SwingUtilities.invokeLater(() -> {
                                    JLabel newImageLabel = new JLabel(new ImageIcon(imageData));
                                    chatPanel.add(newImageLabel);
                                    chatPanel.revalidate();
                                    chatPanel.repaint();
                                });
                                imageChunks.clear();
                            }
                        }
                    }
                }
            } catch (Exception e) {
                System.out.println("Receive error: " + e.getMessage());
            }
        });
        t.setDaemon(true);
        t.start();
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(MulticastReceiverGUI::new);
    }
}