import java.awt.*;
import java.net.DatagramPacket;
import java.net.InetAddress;
import java.net.MulticastSocket;
import javax.swing.*;

public class MulticastReceiverGUI extends JFrame {

    private JTextArea logArea;
    private MulticastSocket socket;
    private InetAddress group;
    private int port = 4446;

    public MulticastReceiverGUI() {
        setTitle("Multicast Receiver");
        setSize(450, 300);
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setLayout(new BorderLayout());

        logArea = new JTextArea();
        logArea.setEditable(false);
        add(new JScrollPane(logArea), BorderLayout.CENTER);

        initMulticast();
        startListening();

        setVisible(true);
    }

    private void initMulticast() {
        try {
            group = InetAddress.getByName("230.0.0.1");
            socket = new MulticastSocket(port);
            socket.joinGroup(group);
            log("Joined multicast group " + group.getHostAddress());
        } catch (Exception e) {
            log("Init error: " + e.getMessage());
        }
    }

    private void startListening() {
        Thread t = new Thread(() -> {
            try {
                byte[] buffer = new byte[1024];
                while (true) {
                    DatagramPacket packet =
                            new DatagramPacket(buffer, buffer.length);
                    socket.receive(packet);

                    String msg = new String(
                            packet.getData(), 0, packet.getLength());

                    SwingUtilities.invokeLater(() ->
                            log("RECEIVED: " + msg));
                }
            } catch (Exception e) {
                log("Receive error: " + e.getMessage());
            }
        });
        t.setDaemon(true);
        t.start();
    }

    private void log(String msg) {
        logArea.append(msg + "\n");
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(MulticastReceiverGUI::new);
    }
}
