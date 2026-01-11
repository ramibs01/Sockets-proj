import javax.swing.*;
import javax.swing.text.*;
import java.awt.*;
import java.awt.event.*;
import java.io.*;
import java.net.*;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import javax.sound.sampled.*;

public class ChatClientGUI extends JFrame {

    private JTextPane chatPane;
    private JTextField messageField;
    private JButton sendButton, imageButton, fileButton, voiceButton;
    private JList<String> userList;
    private DefaultListModel<String> userListModel;

    private Socket socket;
    private DataInputStream dataIn;
    private DataOutputStream dataOut;
    private String username;

    private boolean isRecording = false;
    private ByteArrayOutputStream voiceOut;
    private TargetDataLine microphoneLine;

    public ChatClientGUI() {
        username = JOptionPane.showInputDialog(null, "Enter username:", "Login", JOptionPane.PLAIN_MESSAGE);
        if (username == null || username.trim().isEmpty()) System.exit(0);

        setTitle("Chat Client - " + username);
        setSize(800, 500);
        setDefaultCloseOperation(EXIT_ON_CLOSE);

        chatPane = new JTextPane();
        chatPane.setEditable(false);

        userListModel = new DefaultListModel<>();
        userListModel.addElement("ALL"); // Always broadcast option
        userList = new JList<>(userListModel);
        userList.setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION);
        userList.setSelectedIndex(0);

        messageField = new JTextField();
        sendButton = new JButton("Send");
        imageButton = new JButton("Send Image");
        fileButton = new JButton("Send File");
        voiceButton = new JButton("Voice");

        sendButton.addActionListener(e -> sendTextMessage());
        imageButton.addActionListener(e -> sendImageMessage());
        fileButton.addActionListener(e -> sendFileMessage());
        voiceButton.addActionListener(e -> toggleVoiceRecording());
        messageField.addActionListener(e -> sendTextMessage());

        JSplitPane splitPane = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT,
                new JScrollPane(userList), new JScrollPane(chatPane));
        splitPane.setDividerLocation(150);

        JPanel bottom = new JPanel(new BorderLayout());
        JPanel btnPanel = new JPanel();
        btnPanel.add(sendButton);
        btnPanel.add(imageButton);
        btnPanel.add(fileButton);
        btnPanel.add(voiceButton);

        bottom.add(messageField, BorderLayout.CENTER);
        bottom.add(btnPanel, BorderLayout.EAST);

        add(splitPane, BorderLayout.CENTER);
        add(bottom, BorderLayout.SOUTH);

        connectToServer();
    }

    private void connectToServer() {
        new Thread(() -> {
            try {
                socket = new Socket("localhost", 1234);
                dataIn = new DataInputStream(socket.getInputStream());
                dataOut = new DataOutputStream(socket.getOutputStream());

                dataOut.writeUTF(username);

                while (true) {
                    String header = dataIn.readUTF();
                    if (header.startsWith("TEXT|")) appendText(header.substring(5));
                    else if (header.startsWith("USERLIST|")) updateUserList(header.substring(9));
                    else if (header.startsWith("IMAGE|")) {
                        String[] parts = header.split("\\|", 3);
                        int length = Integer.parseInt(parts[2]);
                        byte[] data = new byte[length];
                        dataIn.readFully(data);
                        displayImage(data);
                    } else if (header.startsWith("FILE|")) {
                        String[] parts = header.split("\\|", 4);
                        String filename = parts[2];
                        int length = Integer.parseInt(parts[3]);
                        byte[] data = new byte[length];
                        dataIn.readFully(data);
                        displayFile(filename, data);
                    } else if (header.startsWith("VOICE|")) {
                        String[] parts = header.split("\\|", 3);
                        int length = Integer.parseInt(parts[2]);
                        byte[] data = new byte[length];
                        dataIn.readFully(data);
                        displayVoiceMessage(data);
                    } else if (header.equals("USERNAME_TAKEN")) {
                        JOptionPane.showMessageDialog(this, "Username already taken.");
                        System.exit(0);
                    }
                }

            } catch (IOException e) { appendText("Disconnected from server."); }
        }).start();
    }

    // ----------------- Sending Methods -----------------

    private void sendTextMessage() {
        if (dataOut == null || messageField.getText().trim().isEmpty()) return;
        java.util.List<String> targets = userList.getSelectedValuesList();
        if (targets.isEmpty()) targets = Collections.singletonList("ALL");
        try { dataOut.writeUTF("TEXT|" + String.join(",", targets) + "|" + messageField.getText().trim()); }
        catch (IOException ignored) {}
        messageField.setText("");
        userList.setSelectedIndex(0);
    }

    private void sendImageMessage() {
        if (dataOut == null) return;
        JFileChooser chooser = new JFileChooser();
        if (chooser.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) return;
        File file = chooser.getSelectedFile();
        try {
            BufferedImage img = ImageIO.read(file);
            ByteArrayOutputStream baos = new ByteArrayOutputStream();
            ImageIO.write(img, "png", baos);
            byte[] data = baos.toByteArray();

            java.util.List<String> targets = userList.getSelectedValuesList();
            if (targets.isEmpty()) targets = Collections.singletonList("ALL");

            dataOut.writeUTF("IMAGE|" + String.join(",", targets) + "|" + data.length);
            dataOut.write(data);
            dataOut.flush();

            displayImage(data);
            userList.setSelectedIndex(0);
        } catch (IOException e) { appendText("Error sending image: " + e.getMessage()); }
    }

    private void sendFileMessage() {
        if (dataOut == null) return;
        JFileChooser chooser = new JFileChooser();
        if (chooser.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) return;
        File file = chooser.getSelectedFile();
        try {
            byte[] data = Files.readAllBytes(file.toPath());
            java.util.List<String> targets = userList.getSelectedValuesList();
            if (targets.isEmpty()) targets = Collections.singletonList("ALL");

            dataOut.writeUTF("FILE|" + String.join(",", targets) + "|" + file.getName() + "|" + data.length);
            dataOut.write(data);
            dataOut.flush();

            displayFile(file.getName(), data);
            userList.setSelectedIndex(0);
        } catch (IOException e) { appendText("Error sending file: " + e.getMessage()); }
    }

    private void toggleVoiceRecording() {
        if (!isRecording) {
            try {
                AudioFormat format = new AudioFormat(16000, 16, 1, true, true);
                DataLine.Info info = new DataLine.Info(TargetDataLine.class, format);
                microphoneLine = (TargetDataLine) AudioSystem.getLine(info);
                microphoneLine.open(format);
                microphoneLine.start();
                voiceOut = new ByteArrayOutputStream();
                isRecording = true;
                voiceButton.setText("Stop & Send");
                appendText("Recording voice...");

                new Thread(() -> {
                    byte[] buffer = new byte[1024];
                    while (isRecording) {
                        int count = microphoneLine.read(buffer, 0, buffer.length);
                        if (count > 0) voiceOut.write(buffer, 0, count);
                    }
                }).start();
            } catch (Exception e) { appendText("Error starting voice recording: " + e.getMessage()); }
        } else {
            try {
                isRecording = false;
                microphoneLine.stop();
                microphoneLine.close();
                byte[] audioData = voiceOut.toByteArray();

                java.util.List<String> targets = userList.getSelectedValuesList();
                if (targets.isEmpty()) targets = Collections.singletonList("ALL");

                dataOut.writeUTF("VOICE|" + String.join(",", targets) + "|" + audioData.length);
                dataOut.write(audioData);
                dataOut.flush();

                displayVoiceMessage(audioData);
                voiceButton.setText("Voice");
                userList.setSelectedIndex(0);
            } catch (Exception e) { appendText("Error sending voice: " + e.getMessage()); }
        }
    }

    // ----------------- Display Methods -----------------

    private void appendText(String msg) {
        SwingUtilities.invokeLater(() -> {
            try {
                StyledDocument doc = chatPane.getStyledDocument();
                doc.insertString(doc.getLength(), msg + "\n", null);
                chatPane.setCaretPosition(doc.getLength());
            } catch (BadLocationException ignored) {}
        });
    }

    private void displayImage(byte[] data) {
        SwingUtilities.invokeLater(() -> {
            try {
                StyledDocument doc = chatPane.getStyledDocument();
                ImageIcon icon = new ImageIcon(data);
                int max = 200;
                Image img = icon.getImage();
                if (img.getWidth(null) > max || img.getHeight(null) > max) {
                    float scale = Math.min((float) max / img.getWidth(null), (float) max / img.getHeight(null));
                    icon = new ImageIcon(img.getScaledInstance((int)(img.getWidth(null)*scale),(int)(img.getHeight(null)*scale), Image.SCALE_SMOOTH));
                }
                chatPane.setCaretPosition(doc.getLength());
                chatPane.insertIcon(icon);
                doc.insertString(doc.getLength(), "\n", null);
                chatPane.setCaretPosition(doc.getLength());
            } catch (BadLocationException e) { e.printStackTrace(); }
        });
    }

    private void displayFile(String filename, byte[] data) {
        SwingUtilities.invokeLater(() -> {
            JPanel panel = new JPanel(new FlowLayout(FlowLayout.LEFT));
            JButton openBtn = new JButton("Open File");
            JButton downloadBtn = new JButton("Download File");

            openBtn.addActionListener(e -> {
                try {
                    File temp = File.createTempFile("chatfile_", "_" + filename);
                    temp.deleteOnExit();
                    Files.write(temp.toPath(), data);
                    Desktop.getDesktop().open(temp);
                } catch (IOException ex) { appendText("Error opening file: " + ex.getMessage()); }
            });

            downloadBtn.addActionListener(e -> {
                try {
                    JFileChooser chooser = new JFileChooser();
                    chooser.setSelectedFile(new File(filename));
                    int res = chooser.showSaveDialog(this);
                    if (res != JFileChooser.APPROVE_OPTION) return;
                    Files.write(chooser.getSelectedFile().toPath(), data);
                } catch (IOException ex) { appendText("Error saving file: " + ex.getMessage()); }
            });

            panel.add(openBtn);
            panel.add(downloadBtn);
            chatPane.setCaretPosition(chatPane.getDocument().getLength());
            chatPane.insertComponent(panel);
            appendText("");
        });
    }

    private void displayVoiceMessage(byte[] data) {
        SwingUtilities.invokeLater(() -> {
            JButton btn = new JButton("Play Voice");
            btn.addActionListener(e -> {
                try {
                    InputStream byteIn = new ByteArrayInputStream(data);
                    AudioFormat format = new AudioFormat(16000, 16, 1, true, true);
                    AudioInputStream ais = new AudioInputStream(byteIn, format, data.length/format.getFrameSize());
                    Clip clip = AudioSystem.getClip();
                    clip.open(ais);
                    clip.start();
                } catch (Exception ex) { appendText("Error playing voice: " + ex.getMessage()); }
            });
            chatPane.setCaretPosition(chatPane.getDocument().getLength());
            chatPane.insertComponent(btn);
            appendText("");
        });
    }

    private void updateUserList(String list) {
        SwingUtilities.invokeLater(() -> {
            userListModel.clear();
            userListModel.addElement("ALL"); // broadcast always
            for (String user : list.split(",")) if (!user.equals(username)) userListModel.addElement(user);
            userList.setSelectedIndex(0);
        });
    }

    public static void main(String[] args) {
        new ChatClientGUI().setVisible(true);
    }
}