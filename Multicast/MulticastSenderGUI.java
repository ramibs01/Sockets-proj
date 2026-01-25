import java.awt.*;
import java.awt.event.ActionEvent;
import java.io.*;
import java.net.DatagramPacket;
import java.net.InetAddress;
import java.net.MulticastSocket;
import java.util.*;
import javax.swing.*;

public class MulticastSenderGUI extends JFrame {

    private JPanel chatPanel;
    private JTextField messageField;
    private JButton sendBtn;
    private JButton selectImageBtn;
    private MulticastSocket socket;
    private InetAddress group;
    private int port = 4446;
    private Map<Integer, byte[]> imageChunks = new HashMap<>();
    private int totalChunks = 0;

    public MulticastSenderGUI() {
        setTitle("Multicast Sender");
        setSize(450, 300);
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setLayout(new BorderLayout());

        chatPanel = new JPanel();
        chatPanel.setLayout(new BoxLayout(chatPanel, BoxLayout.Y_AXIS));

        messageField = new JTextField();
        sendBtn = new JButton("Send");
        selectImageBtn = new JButton("Select and Send Image");

        JPanel bottom = new JPanel(new BorderLayout());
        bottom.add(messageField, BorderLayout.CENTER);
        JPanel btnPanel = new JPanel();
        btnPanel.add(sendBtn);
        btnPanel.add(selectImageBtn);
        bottom.add(btnPanel, BorderLayout.EAST);

        add(new JScrollPane(chatPanel), BorderLayout.CENTER);
        add(bottom, BorderLayout.SOUTH);

        sendBtn.addActionListener(this::sendMessage);
        messageField.addActionListener(this::sendMessage);
        selectImageBtn.addActionListener(this::selectAndSendImage);

        initMulticast();
        startListening();
        setVisible(true);
    }

    private void initMulticast() {
        try {
            group = InetAddress.getByName("230.0.0.1");
            socket = new MulticastSocket(port);
            socket.joinGroup(group);
            System.out.println("Sender joined multicast group " + group.getHostAddress());
        } catch (Exception e) {
            System.out.println("Init error: " + e.getMessage());
        }
    }

    private void sendMessage(ActionEvent e) {
        try {
            String msg = messageField.getText().trim();
            if (msg.isEmpty()) return;

            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            DataOutputStream dos = new DataOutputStream(baos);
            dos.writeChar('T'); // Type: Text
            dos.writeUTF(msg);
            byte[] buffer = baos.toByteArray();

            DatagramPacket packet = new DatagramPacket(buffer, buffer.length, group, port);
            socket.send(packet);
            messageField.setText("");
        } catch (Exception ex) {
            System.out.println("Send error: " + ex.getMessage());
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

    private void selectAndSendImage(ActionEvent e) {
        JFileChooser fileChooser = new JFileChooser();
        fileChooser.setDialogTitle("Select an Image to Send");
        int result = fileChooser.showOpenDialog(this);
        if (result == JFileChooser.APPROVE_OPTION) {
            File selectedFile = fileChooser.getSelectedFile();
            try (FileInputStream fis = new FileInputStream(selectedFile)) {
                byte[] imageData = new byte[(int) selectedFile.length()];
                fis.read(imageData);

                int chunkSize = 60000; // 60KB chunks
                int totalChunks = (int) Math.ceil((double) imageData.length / chunkSize);

                for (int i = 0; i < totalChunks; i++) {
                    int start = i * chunkSize;
                    int length = Math.min(chunkSize, imageData.length - start);
                    byte[] chunk = new byte[length];
                    System.arraycopy(imageData, start, chunk, 0, length);

                    ByteArrayOutputStream baos = new ByteArrayOutputStream();
                    DataOutputStream dos = new DataOutputStream(baos);
                    dos.writeChar('I'); // Type: Image
                    dos.writeInt(i); // Sequence number
                    dos.writeInt(totalChunks); // Total chunks
                    dos.write(chunk);

                    byte[] buffer = baos.toByteArray();
                    DatagramPacket packet = new DatagramPacket(buffer, buffer.length, group, port);
                    socket.send(packet);
                }

            } catch (Exception ex) {
                System.out.println("Send error: " + ex.getMessage());
            }
        }
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(MulticastSenderGUI::new);
    }
}