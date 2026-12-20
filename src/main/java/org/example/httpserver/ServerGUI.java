package org.example.httpserver;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.border.LineBorder;
import java.awt.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.ArrayBlockingQueue;

public class ServerGUI extends JFrame {

    // ===================== MAU SAC & FONT =====================
    private static final Color COLOR_BG      = new Color(0xF2, 0xF2, 0xF2);
    private static final Color COLOR_GREEN   = new Color(0x4C, 0xAF, 0x50);
    private static final Color COLOR_RED     = new Color(0xE5, 0x39, 0x35);
    private static final Font  FONT_BASE     = new Font("Tahoma", Font.PLAIN, 12);
    private static final Font  FONT_BOLD     = new Font("Tahoma", Font.BOLD, 12);
    private static final Font  FONT_LOG      = new Font("Arial", Font.PLAIN, 13);

    // ===================== DUONG DAN FILE =====================
    private static final String USERS_FILE   = "users.txt";
    private static final String POSTS_FILE   = "posts.txt";
    private static final String UPLOADS_DIR  = "uploads";

    // ===================== CONTROL PANEL (NORTH) =====================
    private JTextField httpPortField;
    private JTextField httpsPortField;
    private JCheckBox httpsEnabledCheck;
    private JTextField maxThreadsField;
    private JButton startButton;
    private JButton stopButton;
    private JLabel statusLabel;

    // ===================== THONG KE (WEST) =====================
    private JLabel userCountLabel;
    private JLabel postCountLabel;

    // ===================== SYSTEM LOGS (CENTER) =====================
    private JTextArea logArea;

    // ===================== TRANG THAI SERVER =====================
    private PixelServer server;
    private boolean closing;
    private final JLabel tcpCount = new JLabel("Kết nối TCP đang hoạt động: 0");
    private final ArrayBlockingQueue<String> logQueue = new ArrayBlockingQueue<>(5000);
    private final Timer timer = new Timer(500, event -> updateStatus());

    public ServerGUI() {
        super("Admin Control Panel (HTTP/HTTPS Server)");

        setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        addWindowListener(new java.awt.event.WindowAdapter() {
            @Override
            public void windowClosing(java.awt.event.WindowEvent e) {
                closing = true;
                if (server == null) finishClose();
                else if (stopButton.isEnabled()) stopServer();
            }
        });
        setSize(990, 590);
        setMinimumSize(new Dimension(840, 420));
        setLocationRelativeTo(null);
        getContentPane().setBackground(COLOR_BG);
        setLayout(new BorderLayout());

        add(buildControlPanel(), BorderLayout.NORTH);
        add(buildStatsPanel(), BorderLayout.WEST);
        add(buildLogPanel(), BorderLayout.CENTER);

        // Bat dau "hung" System.out / System.err SAU KHI logArea da duoc tao
        redirectSystemStreams();

        refreshStats();
        updateStatus();
        timer.start();
        System.out.println("Hệ thống đã khởi động.");
    }

    // =====================================================================
    //  NORTH: CONTROL PANEL
    // =====================================================================
    private JPanel buildControlPanel() {
        JPanel root = new JPanel();
        root.setLayout(new BoxLayout(root, BoxLayout.Y_AXIS));
        root.setBackground(Color.WHITE);
        root.setBorder(BorderFactory.createCompoundBorder(
                new LineBorder(new Color(0xCC, 0xCC, 0xCC), 1),
                new EmptyBorder(10, 10, 10, 10)));

        JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 5));
        row.setBackground(Color.WHITE);

        JLabel httpLabel = new JLabel("HTTP Port:");
        httpLabel.setFont(FONT_BOLD);
        httpPortField = new JTextField("8080", 6);
        httpPortField.setFont(FONT_BASE);

        httpsEnabledCheck = new JCheckBox("HTTPS Port:", true);
        httpsEnabledCheck.setFont(FONT_BOLD);
        httpsEnabledCheck.setBackground(Color.WHITE);
        httpsPortField = new JTextField("8443", 6);
        httpsPortField.setFont(FONT_BASE);

        JLabel threadsLabel = new JLabel("Max Threads:");
        threadsLabel.setFont(FONT_BOLD);
        maxThreadsField = new JTextField("20", 6);
        maxThreadsField.setFont(FONT_BASE);

        startButton = new JButton("Start");
        startButton.setFont(FONT_BOLD);
        startButton.setForeground(Color.WHITE);
        startButton.setBackground(COLOR_GREEN);
        startButton.setOpaque(true);
        startButton.setBorderPainted(false);
        startButton.setFocusPainted(false);
        startButton.addActionListener(e -> startServer());

        stopButton = new JButton("Stop");
        stopButton.setFont(FONT_BOLD);
        stopButton.setForeground(Color.WHITE);
        stopButton.setBackground(COLOR_RED);
        stopButton.setOpaque(true);
        stopButton.setBorderPainted(false);
        stopButton.setFocusPainted(false);
        stopButton.setEnabled(false);
        stopButton.addActionListener(e -> stopServer());

        statusLabel = new JLabel("OFF");
        statusLabel.setFont(new Font("Tahoma", Font.BOLD, 14));
        statusLabel.setForeground(COLOR_RED);
        statusLabel.setBorder(new EmptyBorder(0, 15, 0, 0));

        row.add(httpLabel);
        row.add(httpPortField);
        row.add(httpsEnabledCheck);
        row.add(httpsPortField);
        row.add(threadsLabel);
        row.add(maxThreadsField);
        row.add(startButton);
        row.add(stopButton);
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        statusLabel.setAlignmentX(Component.LEFT_ALIGNMENT);

        root.add(row);
        root.add(statusLabel);
        return root;
    }

    private void setControlsEnabled(boolean enabled) {
        httpPortField.setEnabled(enabled);
        httpsPortField.setEnabled(enabled);
        httpsEnabledCheck.setEnabled(enabled);
        maxThreadsField.setEnabled(enabled);
        startButton.setEnabled(enabled);
        stopButton.setEnabled(!enabled);
    }

    // javax.swing.Timer chạy trên EDT. Gom log để không tạo hàng nghìn sự kiện UI.
    private void updateStatus() {
        boolean http = server != null && server.httpOn();
        boolean https = server != null && server.httpsOn();
        boolean starting = server != null && !startButton.isEnabled() && !stopButton.isEnabled() && !server.stopping();
        String pending = starting ? "đang khởi động…" : "OFF";
        statusLabel.setText("HTTP " + (http ? "ON" : pending) + "   |   HTTPS "
                + (https ? "ON" : httpsEnabledCheck.isSelected() ? pending : "OFF"));
        statusLabel.setForeground(http || https ? COLOR_GREEN.darker() : COLOR_RED);
        tcpCount.setForeground(http || https ? COLOR_GREEN.darker() : Color.DARK_GRAY);
        tcpCount.setText("Kết nối TCP đang hoạt động: " + (server == null ? 0 : server.connections()));
        StringBuilder batch = new StringBuilder();
        for (int i = 0; i < 300; i++) {
            String line = logQueue.poll();
            if (line == null) break;
            batch.append(line);
        }
        if (!batch.isEmpty()) {
            if (logArea.getDocument().getLength() > 120000) logArea.replaceRange("", 0, 60000);
            logArea.append(batch.toString());
            logArea.setCaretPosition(logArea.getDocument().getLength());
        }
    }

    // =====================================================================
    //  WEST: THONG KE & CONG CU (chieu rong co dinh ~200px)
    // =====================================================================
    private JPanel buildStatsPanel() {
        JPanel root = new JPanel();
        root.setLayout(new BoxLayout(root, BoxLayout.Y_AXIS));
        root.setBackground(Color.WHITE);
        root.setBorder(BorderFactory.createCompoundBorder(
                new LineBorder(new Color(0xCC, 0xCC, 0xCC), 1),
                new EmptyBorder(15, 12, 15, 12)));
        root.setPreferredSize(new Dimension(250, 0));
        root.setMinimumSize(new Dimension(250, 0));
        root.setMaximumSize(new Dimension(250, Integer.MAX_VALUE));

        JLabel title = new JLabel("THỐNG KÊ");
        title.setFont(new Font("Tahoma", Font.BOLD, 14));
        title.setAlignmentX(Component.LEFT_ALIGNMENT);
        root.add(title);
        root.add(Box.createVerticalStrut(15));

        userCountLabel = new JLabel("Số tài khoản: 0");
        userCountLabel.setFont(FONT_BASE);
        userCountLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        root.add(userCountLabel);
        root.add(Box.createVerticalStrut(8));

        postCountLabel = new JLabel("Số bài viết: 0");
        postCountLabel.setFont(FONT_BASE);
        postCountLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        root.add(postCountLabel);
        root.add(Box.createVerticalStrut(8));
        tcpCount.setFont(FONT_BOLD);
        tcpCount.setAlignmentX(Component.LEFT_ALIGNMENT);
        root.add(tcpCount);
        root.add(Box.createVerticalStrut(20));

        JButton refreshBtn = new JButton("Làm mới thống kê");
        refreshBtn.setFont(FONT_BASE);
        refreshBtn.setAlignmentX(Component.LEFT_ALIGNMENT);
        refreshBtn.setMaximumSize(new Dimension(250, 30));
        refreshBtn.addActionListener(e -> refreshStats());
        root.add(refreshBtn);
        root.add(Box.createVerticalStrut(10));

        JButton openUploadsBtn = new JButton("Mở thư mục Uploads");
        openUploadsBtn.setFont(FONT_BASE);
        openUploadsBtn.setAlignmentX(Component.LEFT_ALIGNMENT);
        openUploadsBtn.setMaximumSize(new Dimension(250, 30));
        openUploadsBtn.addActionListener(e -> openUploadsFolder());
        root.add(openUploadsBtn);

        root.add(Box.createVerticalGlue());
        return root;
    }

    private int countNonEmptyLines(String filePath) {
        File f = new File(filePath);
        if (!f.exists()) return 0;
        int count = 0;
        try (BufferedReader br = new BufferedReader(new FileReader(f, StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) {
                if (!line.trim().isEmpty()) count++;
            }
        } catch (IOException e) {
            System.out.println("Loi doc file " + filePath + ": " + e.getMessage());
        }
        return count;
    }

    private void refreshStats() {
        Thread.startVirtualThread(() -> {
            int users, posts;
            synchronized (AuthController.class) { users = countNonEmptyLines(USERS_FILE); }
            synchronized (PostController.class) { posts = countNonEmptyLines(POSTS_FILE); }
            SwingUtilities.invokeLater(() -> {
                userCountLabel.setText("Số tài khoản: " + users);
                postCountLabel.setText("Số bài viết: " + posts);
            });
        });
    }

    private void openUploadsFolder() {
        try {
            File dir = new File(UPLOADS_DIR);
            if (!dir.exists()) {
                dir.mkdirs();
                System.out.println("Thu muc uploads chua ton tai, da tu tao moi.");
            }
            if (Desktop.isDesktopSupported()) {
                Desktop.getDesktop().open(dir);
                System.out.println("Da mo thu muc uploads.");
            } else {
                JOptionPane.showMessageDialog(this, "He dieu hanh khong ho tro mo thu muc tu dong.",
                        "Khong ho tro", JOptionPane.WARNING_MESSAGE);
            }
        } catch (IOException ex) {
            System.out.println("Loi mo thu muc uploads: " + ex.getMessage());
            JOptionPane.showMessageDialog(this, "Khong the mo thu muc uploads:\n" + ex.getMessage(),
                    "Loi", JOptionPane.ERROR_MESSAGE);
        }
    }

    // =====================================================================
    //  CENTER: SYSTEM LOGS
    // =====================================================================
    private JPanel buildLogPanel() {
        JPanel root = new JPanel(new BorderLayout(0, 5));
        root.setBackground(COLOR_BG);
        root.setBorder(new EmptyBorder(8, 8, 8, 8));

        JLabel title = new JLabel("System Logs");
        title.setFont(new Font("Tahoma", Font.BOLD, 14));
        root.add(title, BorderLayout.NORTH);

        logArea = new JTextArea();
        logArea.setEditable(false);
        logArea.setBackground(Color.WHITE);
        logArea.setForeground(Color.BLACK);
        logArea.setFont(FONT_LOG);
        logArea.setMargin(new Insets(8, 8, 8, 8));
        logArea.setLineWrap(true);
        logArea.setWrapStyleWord(true);

        JScrollPane scrollPane = new JScrollPane(logArea);
        scrollPane.setBorder(new LineBorder(new Color(0xCC, 0xCC, 0xCC), 1));
        root.add(scrollPane, BorderLayout.CENTER);

        JButton clearBtn = new JButton("Xóa log");
        clearBtn.setFont(FONT_BASE);
        clearBtn.addActionListener(e -> { logQueue.clear(); logArea.setText(""); });
        JPanel bottom = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        bottom.setBackground(COLOR_BG);
        bottom.add(clearBtn);
        root.add(bottom, BorderLayout.SOUTH);

        return root;
    }

    private void redirectSystemStreams() {
        PrintStream stream = new PrintStream(new ConsoleOutputStream(), true, StandardCharsets.UTF_8);
        System.setOut(stream);
        System.setErr(stream);
    }

    private class ConsoleOutputStream extends OutputStream {
        private final ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        private final DateTimeFormatter clock = DateTimeFormatter.ofPattern("HH:mm:ss");

        @Override
        public synchronized void write(int b) {
            if (b == '\n') {
                String line = "[" + LocalTime.now().format(clock) + "] " + buffer.toString(StandardCharsets.UTF_8) + "\n";
                buffer.reset();
                if (!logQueue.offer(line)) {
                    logQueue.poll();
                    logQueue.offer(line);
                }
            } else if (b != '\r') {
                buffer.write(b);
            }
        }
    }

    private static int port(JTextField field) {
        int value = Integer.parseInt(field.getText().trim());
        if (value < 1 || value > 65535) throw new NumberFormatException();
        return value;
    }

    private void startServer() {
        int http, https, threads;
        try {
            http = port(httpPortField);
            https = httpsEnabledCheck.isSelected() ? port(httpsPortField) : 0;
            threads = Integer.parseInt(maxThreadsField.getText().trim());
            if (threads <= 0) throw new NumberFormatException();
        } catch (NumberFormatException e) {
            JOptionPane.showMessageDialog(this, "Cổng từ 1 đến 65535. Max Threads phải là số nguyên dương.",
                    "Cấu hình không hợp lệ", JOptionPane.ERROR_MESSAGE);
            return;
        }

        setControlsEnabled(false);
        stopButton.setEnabled(false);
        PixelServer next = new PixelServer(threads);
        server = next;
        Thread.startVirtualThread(() -> {
            next.start(http, https);
            if (!next.running()) next.close();
            SwingUtilities.invokeLater(() -> {
                server = next.running() ? next : null;
                setControlsEnabled(server == null);
                updateStatus();
                if (closing) {
                    if (server == null) finishClose();
                    else stopServer();
                }
            });
        });
    }

    private void finishClose() {
        timer.stop();
        dispose();
    }

    private void stopServer() {
        stopButton.setEnabled(false);
        PixelServer previous = server;
        Thread.startVirtualThread(() -> {
            previous.close();
            SwingUtilities.invokeLater(() -> {
                server = null;
                updateStatus();
                setControlsEnabled(true);
                if (closing) finishClose();
                else refreshStats();
            });
        });
    }

    // =====================================================================
    //  MAIN
    // =====================================================================
    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            ServerGUI gui = new ServerGUI();
            gui.setVisible(true);
        });
    }
}
