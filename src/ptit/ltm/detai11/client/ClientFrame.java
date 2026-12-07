package ptit.ltm.detai11.client;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import javax.swing.UIManager;
import javax.swing.border.Border;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import ptit.ltm.detai11.core.PhanSo;
import ptit.ltm.detai11.core.UdpProtocol;

/**
 * Swing UDP Client UI following Impeccable Operate Mode:
 * flat daylight slate/paper palette, 1px hairline borders, zero emojis, tabular monospace data.
 */
public final class ClientFrame extends JFrame {

    private static final Color PAPER_0 = new Color(247, 249, 252);
    private static final Color PAPER_1 = Color.WHITE;
    private static final Color PAPER_2 = new Color(239, 243, 248);
    private static final Color RULE = new Color(216, 222, 232);
    private static final Color INK = new Color(23, 29, 41);
    private static final Color INK_MUTED = new Color(92, 103, 122);
    private static final Color ACCENT = new Color(37, 99, 235);
    private static final Color SUCCESS = new Color(21, 128, 61);
    private static final Color SUCCESS_BG = new Color(236, 253, 243);
    private static final Color DANGER = new Color(185, 28, 28);
    private static final Color DANGER_BG = new Color(254, 242, 242);

    private static final Font FONT_UI = new Font("Segoe UI", Font.PLAIN, 13);
    private static final Font FONT_UI_BOLD = new Font("Segoe UI", Font.BOLD, 13);
    private static final Font FONT_TITLE = new Font("Segoe UI", Font.BOLD, 15);
    private static final Font FONT_MONO = new Font("Consolas", Font.PLAIN, 13);
    private static final Font FONT_MONO_BOLD = new Font("Consolas", Font.BOLD, 13);
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm:ss");

    private final UdpFractionClient client = new UdpFractionClient();

    private final JTextField hostField = new JTextField("127.0.0.1", 15);
    private final JTextField portField = new JTextField("9888", 6);
    private final JButton connectButton = new JButton("Kiểm tra & Kết nối");
    private final JLabel connectionBadge = new JLabel("Chưa kết nối");

    private final JTextField countField = new JTextField("15", 6);
    private final JButton sendButton = new JButton("Sinh ngẫu nhiên & Gửi Server");
    private final JLabel batchSummaryLabel = new JLabel("Lô hiện tại: --  |  Đã gửi: 0  |  Mẫu nguyên tố: 0");

    private final DefaultTableModel sentModel = new DefaultTableModel(
            new Object[]{"STT", "Tử số", "Mẫu số", "Phân số"}, 0) {
        @Override
        public boolean isCellEditable(int row, int column) {
            return false;
        }
    };
    private final DefaultTableModel primeModel = new DefaultTableModel(
            new Object[]{"STT", "Tử số", "Mẫu số", "Phân số", "Mẫu số"}, 0) {
        @Override
        public boolean isCellEditable(int row, int column) {
            return false;
        }
    };

    private final JLabel statusBarLabel = new JLabel("Sẵn sàng. Nhập IP/Host và Port rồi bấm Kiểm tra & Kết nối.");
    private final JTextArea logArea = new JTextArea(4, 40);

    private final Border normalFieldBorder = BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(RULE, 1), new EmptyBorder(5, 8, 5, 8));
    private final Border errorFieldBorder = BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(DANGER, 2), new EmptyBorder(4, 7, 4, 7));

    private volatile boolean connected = false;
    private volatile boolean showModalDialogs = true;
    private List<PhanSo> currentSent = List.of();

    public ClientFrame() {
        super("Đề Tài 11 — UDP Client (Sinh & Lọc Phân Số Mẫu Nguyên Tố)");
        setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
        setSize(1100, 700);
        setMinimumSize(new Dimension(920, 580));
        setLocationRelativeTo(null);

        initLayout();
        wireEvents();
        setConnectedUi(false, "Chưa kết nối");

        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                client.disconnect();
            }
        });
    }

    public void setShowModalDialogs(boolean showModalDialogs) {
        this.showModalDialogs = showModalDialogs;
    }

    /**
     * Populates real session state onto the UI (used by DemoCaptureRunner for real-run screenshots).
     */
    public void loadSessionSnapshot(
            String host,
            int port,
            int localPort,
            String batchId,
            List<PhanSo> sent,
            List<PhanSo> primes,
            String statusMessage) {
        hostField.setText(host);
        portField.setText(String.valueOf(port));
        countField.setText(String.valueOf(sent.size()));
        setConnectedUi(true, "Đã kết nối (" + host + ":" + port + " | local :" + localPort + ")");
        populateSentTable(sent);
        populatePrimeTable(primes);
        batchSummaryLabel.setText(String.format(
                "Lô hiện tại: %s  |  Đã gửi: %d  |  Mẫu nguyên tố: %d",
                batchId, sent.size(), primes.size()));
        setStatus(statusMessage, false);
        appendLog("Nhận RESULT lô " + batchId + ": " + primes.size() + "/" + sent.size() + " phân số có mẫu nguyên tố.");
    }

    private void initLayout() {
        JPanel root = new JPanel(new BorderLayout(0, 10));
        root.setBackground(PAPER_0);
        root.setBorder(new EmptyBorder(12, 14, 12, 14));
        setContentPane(root);

        // Top section: Header + Connection Strip + Action Strip
        JPanel northContainer = new JPanel();
        northContainer.setLayout(new BoxLayout(northContainer, BoxLayout.Y_AXIS));
        northContainer.setOpaque(false);

        JPanel titleRow = new JPanel(new BorderLayout());
        titleRow.setOpaque(false);
        titleRow.setBorder(new EmptyBorder(0, 0, 8, 0));
        JLabel title = new JLabel("UDP Client — Truyền Lô Phân Số & Nhận Kết Quả Mẫu Nguyên Tố");
        title.setFont(FONT_TITLE);
        title.setForeground(INK);
        JLabel subTitle = new JLabel("Giao thức UDP Handshake (PING/PONG -> SUBMIT -> ACK -> RESULT/ERROR)");
        subTitle.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        subTitle.setForeground(INK_MUTED);
        titleRow.add(title, BorderLayout.WEST);
        titleRow.add(subTitle, BorderLayout.EAST);
        northContainer.add(titleRow);

        // Connection bar
        JPanel connPanel = createHairlinePanel(new GridBagLayout());
        connPanel.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(RULE, 1), new EmptyBorder(10, 12, 10, 12)));
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(0, 0, 0, 8);
        gbc.anchor = GridBagConstraints.WEST;
        gbc.fill = GridBagConstraints.NONE;

        JLabel lblHost = styleLabel(new JLabel("Server IP / Host:"));
        JLabel lblPort = styleLabel(new JLabel("Cổng UDP:"));
        styleMonoField(hostField);
        styleMonoField(portField);
        styleButton(connectButton, true);
        styleBadge(connectionBadge, false);

        gbc.gridx = 0;
        connPanel.add(lblHost, gbc);
        gbc.gridx = 1;
        connPanel.add(hostField, gbc);
        gbc.gridx = 2;
        connPanel.add(lblPort, gbc);
        gbc.gridx = 3;
        connPanel.add(portField, gbc);
        gbc.gridx = 4;
        connPanel.add(connectButton, gbc);
        gbc.gridx = 5;
        gbc.weightx = 1.0;
        gbc.anchor = GridBagConstraints.EAST;
        gbc.insets = new Insets(0, 8, 0, 0);
        connPanel.add(connectionBadge, gbc);

        northContainer.add(connPanel);
        northContainer.add(Box.createVerticalStrut(8));

        // Action bar
        JPanel actionPanel = createHairlinePanel(new BorderLayout(12, 0));
        actionPanel.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(RULE, 1), new EmptyBorder(9, 12, 9, 12)));

        JPanel leftActions = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        leftActions.setOpaque(false);
        JLabel lblCount = styleLabel(new JLabel("Số lượng n (1..2000):"));
        styleMonoField(countField);
        styleButton(sendButton, false);
        leftActions.add(lblCount);
        leftActions.add(countField);
        leftActions.add(sendButton);

        batchSummaryLabel.setFont(FONT_MONO);
        batchSummaryLabel.setForeground(INK_MUTED);

        actionPanel.add(leftActions, BorderLayout.WEST);
        actionPanel.add(batchSummaryLabel, BorderLayout.EAST);
        northContainer.add(actionPanel);

        root.add(northContainer, BorderLayout.NORTH);

        // Center split tables
        JTable sentTable = createStyledTable(sentModel);
        JTable primeTable = createStyledTable(primeModel);

        JPanel leftPane = buildTableCard("Danh sách n phân số đã gửi", sentTable);
        JPanel rightPane = buildTableCard("Kết quả Server: Phân số có mẫu nguyên tố", primeTable);

        JSplitPane splitPane = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, leftPane, rightPane);
        splitPane.setResizeWeight(0.5);
        splitPane.setDividerSize(8);
        splitPane.setBorder(null);
        splitPane.setOpaque(false);
        root.add(splitPane, BorderLayout.CENTER);

        // Bottom status + compact log
        JPanel southPanel = createHairlinePanel(new BorderLayout(0, 6));
        southPanel.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(RULE, 1), new EmptyBorder(8, 12, 8, 12)));

        statusBarLabel.setFont(FONT_UI_BOLD);
        statusBarLabel.setForeground(INK);
        southPanel.add(statusBarLabel, BorderLayout.NORTH);

        logArea.setEditable(false);
        logArea.setFont(new Font("Consolas", Font.PLAIN, 12));
        logArea.setBackground(PAPER_2);
        logArea.setForeground(INK);
        logArea.setBorder(new EmptyBorder(6, 8, 6, 8));
        JScrollPane logScroll = new JScrollPane(logArea);
        logScroll.setBorder(BorderFactory.createLineBorder(RULE, 1));
        southPanel.add(logScroll, BorderLayout.CENTER);

        root.add(southPanel, BorderLayout.SOUTH);
    }

    private JPanel buildTableCard(String titleText, JTable table) {
        JPanel card = createHairlinePanel(new BorderLayout());
        JPanel head = new JPanel(new BorderLayout());
        head.setBackground(PAPER_2);
        head.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, RULE),
                new EmptyBorder(8, 12, 8, 12)));
        JLabel label = new JLabel(titleText);
        label.setFont(FONT_UI_BOLD);
        label.setForeground(INK);
        head.add(label, BorderLayout.WEST);

        JScrollPane scroll = new JScrollPane(table);
        scroll.setBorder(null);
        scroll.getViewport().setBackground(PAPER_1);

        card.add(head, BorderLayout.NORTH);
        card.add(scroll, BorderLayout.CENTER);
        return card;
    }

    private JTable createStyledTable(DefaultTableModel model) {
        JTable table = new JTable(model);
        table.setFont(FONT_MONO);
        table.setRowHeight(26);
        table.setShowGrid(true);
        table.setGridColor(RULE);
        table.setBackground(PAPER_1);
        table.setForeground(INK);
        table.setSelectionBackground(new Color(224, 236, 255));
        table.setSelectionForeground(INK);
        table.getTableHeader().setFont(FONT_UI_BOLD);
        table.getTableHeader().setBackground(PAPER_2);
        table.getTableHeader().setForeground(INK_MUTED);
        table.getTableHeader().setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, RULE));
        table.setFillsViewportHeight(true);

        DefaultTableCellRenderer centerRenderer = new DefaultTableCellRenderer();
        centerRenderer.setHorizontalAlignment(JLabel.CENTER);
        centerRenderer.setFont(FONT_MONO);
        for (int i = 0; i < table.getColumnModel().getColumnCount(); i++) {
            table.getColumnModel().getColumn(i).setCellRenderer(centerRenderer);
        }
        return table;
    }

    private void wireEvents() {
        connectButton.addActionListener(e -> {
            if (connected) {
                disconnectFromServer();
            } else {
                connectToServer();
            }
        });
        sendButton.addActionListener(e -> generateAndSendBatch());
    }

    private void connectToServer() {
        String host = hostField.getText().trim();
        String portRaw = portField.getText().trim();
        int port;
        try {
            port = Integer.parseInt(portRaw);
            if (host.isEmpty() || port < 1 || port > 65535) {
                throw new IllegalArgumentException("Host trống hoặc Port ngoài khoảng 1..65535");
            }
        } catch (Exception ex) {
            markConnectionError("Vui lòng nhập Server IP/Host hợp lệ và cổng UDP từ 1 đến 65535.");
            return;
        }

        hostField.setBorder(normalFieldBorder);
        portField.setBorder(normalFieldBorder);
        connectButton.setEnabled(false);
        setStatus("Đang gửi gói PING kiểm tra kết nối tới " + host + ":" + port + "...", false);

        new SwingWorker<String, Void>() {
            @Override
            protected String doInBackground() throws Exception {
                return client.ping(host, port, 2000);
            }

            @Override
            protected void done() {
                connectButton.setEnabled(true);
                try {
                    String serverInfo = get();
                    client.startListening(
                            pkt -> SwingUtilities.invokeLater(() -> handleServerPacket(pkt)),
                            err -> SwingUtilities.invokeLater(() -> {
                                appendLog("Lỗi nhận UDP: " + err.getMessage());
                                setStatus("Lỗi kết nối UDP: " + err.getMessage(), true);
                            }));
                    String badge = "Đã kết nối (" + host + ":" + port + " | local :" + client.getLocalPort() + ")";
                    setConnectedUi(true, badge);
                    setStatus("Kết nối thành công tới UDP Server: " + serverInfo, false);
                    appendLog("PING -> PONG thành công (" + host + ":" + port + "): " + serverInfo);
                } catch (Exception ex) {
                    Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
                    markConnectionError(
                            "Không nhận được phản hồi PONG từ " + host + ":" + port
                                    + " (" + cause.getMessage() + ").\nVui lòng kiểm tra lại Server IP/Port hoặc khởi động Server.");
                }
            }
        }.execute();
    }

    private void disconnectFromServer() {
        client.disconnect();
        setConnectedUi(false, "Chưa kết nối");
        setStatus("Đã ngắt kết nối khỏi UDP Server.", false);
        appendLog("Ngắt kết nối UDP Client.");
    }

    private void generateAndSendBatch() {
        if (!connected) {
            return;
        }
        int n;
        try {
            n = Integer.parseInt(countField.getText().trim());
            if (n < 1 || n > 2000) {
                throw new IllegalArgumentException();
            }
            countField.setBorder(normalFieldBorder);
        } catch (Exception ex) {
            countField.setBorder(errorFieldBorder);
            setStatus("Số lượng n phải là số nguyên trong khoảng [1, 2000].", true);
            if (showModalDialogs) {
                JOptionPane.showMessageDialog(this,
                        "Số lượng phân số n phải nằm trong khoảng 1 đến 2000.",
                        "Tham số không hợp lệ", JOptionPane.WARNING_MESSAGE);
            }
            return;
        }

        List<PhanSo> generated = PhanSo.generateRandom(n);
        currentSent = generated;
        populateSentTable(generated);
        primeModel.setRowCount(0);

        sendButton.setEnabled(false);
        new SwingWorker<String, Void>() {
            @Override
            protected String doInBackground() throws Exception {
                return client.sendFractions(generated);
            }

            @Override
            protected void done() {
                sendButton.setEnabled(connected);
                try {
                    String batchId = get();
                    batchSummaryLabel.setText(String.format(
                            "Lô hiện tại: %s  |  Đã gửi: %d  |  Đang chờ Server...",
                            batchId, generated.size()));
                    setStatus("Đã gửi lô " + batchId + " (" + generated.size() + " phân số). Đang chờ ACK/RESULT...", false);
                    appendLog("SUBMIT lô " + batchId + " (" + generated.size() + " phân số) -> Server.");
                } catch (Exception ex) {
                    Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
                    setStatus("Gửi lô phân số thất bại: " + cause.getMessage(), true);
                    appendLog("Lỗi gửi SUBMIT: " + cause.getMessage());
                }
            }
        }.execute();
    }

    private void handleServerPacket(UdpProtocol.ParsedPacket pkt) {
        switch (pkt.command()) {
            case UdpProtocol.CMD_ACK -> {
                setStatus("Server đã nhận lô " + pkt.batchId() + " (" + pkt.message() + "). Đang chờ kết quả giải mã...", false);
                appendLog("ACK [" + pkt.batchId() + "]: " + pkt.message());
            }
            case UdpProtocol.CMD_RESULT -> {
                List<PhanSo> primes = pkt.fractions();
                populatePrimeTable(primes);
                batchSummaryLabel.setText(String.format(
                        "Lô hiện tại: %s  |  Đã gửi: %d  |  Mẫu nguyên tố: %d",
                        pkt.batchId(), pkt.count(), primes.size()));
                setStatus("Nhận RESULT lô " + pkt.batchId() + ": " + primes.size() + "/" + pkt.count()
                        + " phân số có mẫu nguyên tố.", false);
                appendLog("RESULT [" + pkt.batchId() + "]: " + primes.size() + "/" + pkt.count() + " mẫu nguyên tố.");
            }
            case UdpProtocol.CMD_ERROR -> {
                primeModel.setRowCount(0);
                setStatus("Server báo lỗi giải mã lô " + pkt.batchId() + ": " + pkt.message(), true);
                appendLog("ERROR [" + pkt.batchId() + "]: " + pkt.message());
                if (showModalDialogs) {
                    JOptionPane.showMessageDialog(this,
                            "Server báo lỗi xử lý lô " + pkt.batchId() + ":\n" + pkt.message(),
                            "Lỗi từ UDP Server", JOptionPane.ERROR_MESSAGE);
                }
            }
            default -> appendLog("Gói tin từ Server: " + pkt.command() + " | " + pkt.message());
        }
    }

    private void populateSentTable(List<PhanSo> list) {
        sentModel.setRowCount(0);
        for (int i = 0; i < list.size(); i++) {
            PhanSo ps = list.get(i);
            sentModel.addRow(new Object[]{i + 1, ps.tuSo(), ps.mauSo(), ps.toWire()});
        }
    }

    private void populatePrimeTable(List<PhanSo> primes) {
        primeModel.setRowCount(0);
        for (int i = 0; i < primes.size(); i++) {
            PhanSo ps = primes.get(i);
            primeModel.addRow(new Object[]{i + 1, ps.tuSo(), ps.mauSo(), ps.toWire(), "Nguyên tố"});
        }
    }

    private void markConnectionError(String message) {
        hostField.setBorder(errorFieldBorder);
        portField.setBorder(errorFieldBorder);
        setConnectedUi(false, "Lỗi kết nối");
        setStatus(message.replace('\n', ' '), true);
        appendLog("PING thất bại: " + message.replace('\n', ' '));
        if (showModalDialogs) {
            if (isShowing()) {
                toFront();
            }
            JOptionPane.showMessageDialog(this, message, "Không thể kết nối UDP Server", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void setConnectedUi(boolean isConnected, String badgeText) {
        this.connected = isConnected;
        hostField.setEditable(!isConnected);
        portField.setEditable(!isConnected);
        hostField.setBackground(isConnected ? PAPER_2 : PAPER_1);
        portField.setBackground(isConnected ? PAPER_2 : PAPER_1);
        countField.setEnabled(isConnected);
        sendButton.setEnabled(isConnected);

        if (isConnected) {
            connectButton.setText("Ngắt kết nối");
            connectButton.setBackground(PAPER_1);
            connectButton.setForeground(DANGER);
            connectButton.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(DANGER, 1), new EmptyBorder(6, 12, 6, 12)));
            styleBadge(connectionBadge, true);
        } else {
            connectButton.setText("Kiểm tra & Kết nối");
            styleButton(connectButton, true);
            styleBadge(connectionBadge, false);
        }
        connectionBadge.setText(badgeText);
    }

    private void setStatus(String message, boolean error) {
        statusBarLabel.setText(message);
        statusBarLabel.setForeground(error ? DANGER : INK);
    }

    private void appendLog(String message) {
        String line = "[" + LocalTime.now().format(TIME_FMT) + "] " + message + "\n";
        logArea.append(line);
        logArea.setCaretPosition(logArea.getDocument().getLength());
    }

    private JPanel createHairlinePanel(java.awt.LayoutManager layout) {
        JPanel panel = new JPanel(layout);
        panel.setBackground(PAPER_1);
        panel.setBorder(BorderFactory.createLineBorder(RULE, 1));
        return panel;
    }

    private JLabel styleLabel(JLabel label) {
        label.setFont(FONT_UI);
        label.setForeground(INK);
        return label;
    }

    private void styleMonoField(JTextField field) {
        field.setFont(FONT_MONO_BOLD);
        field.setForeground(INK);
        field.setDisabledTextColor(INK_MUTED);
        field.setBackground(PAPER_1);
        field.setBorder(normalFieldBorder);
    }

    private void styleButton(JButton btn, boolean primary) {
        btn.setFont(FONT_UI_BOLD);
        btn.setFocusPainted(false);
        btn.setOpaque(true);
        if (primary) {
            btn.setBackground(ACCENT);
            btn.setForeground(Color.WHITE);
            btn.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(ACCENT.darker(), 1), new EmptyBorder(6, 12, 6, 12)));
        } else {
            btn.setBackground(PAPER_2);
            btn.setForeground(INK);
            btn.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(RULE, 1), new EmptyBorder(6, 12, 6, 12)));
        }
    }

    private void styleBadge(JLabel badge, boolean ok) {
        badge.setFont(FONT_MONO_BOLD);
        badge.setOpaque(true);
        if (ok) {
            badge.setBackground(SUCCESS_BG);
            badge.setForeground(SUCCESS);
            badge.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(new Color(134, 239, 172), 1),
                    new EmptyBorder(4, 10, 4, 10)));
        } else {
            badge.setBackground(PAPER_2);
            badge.setForeground(INK_MUTED);
            badge.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(RULE, 1),
                    new EmptyBorder(4, 10, 4, 10)));
        }
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            try {
                UIManager.setLookAndFeel(UIManager.getCrossPlatformLookAndFeelClassName());
            } catch (Exception ignored) {
            }
            ClientFrame frame = new ClientFrame();
            frame.setVisible(true);
        });
    }
}
