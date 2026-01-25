import java.awt.*;
import java.awt.event.ActionEvent;
import java.net.DatagramPacket;
import java.net.InetAddress;
import java.net.MulticastSocket;
import javax.swing.*;

public class MulticastSenderGUI extends JFrame {

    private JTextArea logArea;
    private JTextField messageField;
    private MulticastSocket socket;
    private InetAddress group;
    private int port = 4446;

    public MulticastSenderGUI() {
        setTitle("Multicast Sender");
        setSize(450, 300);
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setLayout(new BorderLayout());

        logArea = new JTextArea();
        logArea.setEditable(false);

        messageField = new JTextField();
        JButton sendBtn = new JButton("Send");

        JPanel bottom = new JPanel(new BorderLayout());
        bottom.add(messageField, BorderLayout.CENTER);
        bottom.add(sendBtn, BorderLayout.EAST);

        add(new JScrollPane(logArea), BorderLayout.CENTER);
        add(bottom, BorderLayout.SOUTH);

        sendBtn.addActionListener(this::sendMessage);
        messageField.addActionListener(this::sendMessage);

        initMulticast();
        setVisible(true);
    }

    private void initMulticast() {
        try {
            group = InetAddress.getByName("230.0.0.1");
            socket = new MulticastSocket();
            log("Sender ready → " + group.getHostAddress());
        } catch (Exception e) {
            log("Init error: " + e.getMessage());
        }
    }

    private void sendMessage(ActionEvent e) {
        try {
            String msg = messageField.getText().trim();
            if (msg.isEmpty()) return;

            byte[] buffer = msg.getBytes();
            DatagramPacket packet =
                    new DatagramPacket(buffer, buffer.length, group, port);

            socket.send(packet);
            log("SENT: " + msg);
            messageField.setText("");
        } catch (Exception ex) {
            log("Send error: " + ex.getMessage());
        }
    }

    private void log(String msg) {
        logArea.append(msg + "\n");
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(MulticastSenderGUI::new);
    }
}
