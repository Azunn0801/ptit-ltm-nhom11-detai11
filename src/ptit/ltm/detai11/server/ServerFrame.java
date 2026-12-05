package ptit.ltm.detai11.server;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.nio.file.Path;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPasswordField;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTabbedPane;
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
import ptit.ltm.detai11.core.DesCrypto;
import ptit.ltm.detai11.core.PhanSo;
import ptit.ltm.detai11.db.DatabaseManager;

/**
 * Swing UDP + DES + DB Server Console following Impeccable Operate Mode:
 * flat daylight slate/paper palette, 1px hairline borders, zero emojis, tabular monospace data.
 */
public final class ServerFrame extends JFrame {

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
    private static final Color TERM_BG = new Color(20, 25, 34);
    private static final Color TERM_FG = new Color(226, 232, 240);

    private static final Font FONT_UI = new Font("Segoe UI", Font.PLAIN, 12);
    private static final Font FONT_UI_BOLD = new Font("Segoe UI", Font.BOLD, 12);
    private static final Font FONT_TITLE = new Font("Segoe UI", Font.BOLD, 15);
    private static final Font FONT_MONO = new Font("Consolas", Font.PLAIN, 12);
    private static final Font FONT_MONO_BOLD = new Font("Consolas", Font.BOLD, 12);
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm:ss");

    private static final String DB_OPT_SQLITE = "SQLite (data/phanso.db)";
    private static final String DB_OPT_MYSQL = "MySQL (localhost:3306/ltm_detai11)";

    private final Path sqlitePath;
    private final Path datFilePath;
    private final Path slidesRoot;

    private final JTextField udpPortField = new JTextField("9888", 5);
    private final JComboBox<String> dbSelector = new JComboBox<>(new String[]{DB_OPT_SQLITE, DB_OPT_MYSQL});
    private final JButton mysqlConfigButton = new JButton("Cấu hình MySQL");
    private final JTextField webPortField = new JTextField("8091", 5);
    private final JButton startStopButton = new JButton("Khởi động Server");
    private final JLabel serverStatusBadge = new JLabel("Đã dừng");
    private final JLabel lanIpsLabel = new JLabel();

    private final JTextField encKeyField = new JTextField("PTIT2026", 9);
    private final JComboBox<DesCrypto.Mode> desModeCombo = new JComboBox<>(DesCrypto.Mode.values());
    private final JTextField ivField = new JTextField("12345678", 9);
    private final JTextField decKeyField = new JTextField("PTIT2026", 9);
    private final JCheckBox autoDecryptCheck = new JCheckBox("Tự động giải mã & gửi Client ngay khi nhận", true);
    private final JButton manualDecryptButton = new JButton("Giải mã phanso.dat & Gửi Client");

    private final JPanel errorBanner = new JPanel(new BorderLayout());
    private final JLabel errorBannerLabel = new JLabel();

    private final JTextArea hexPreviewArea = new JTextArea(2, 60);
    private final DefaultTableModel decodedModel = new DefaultTableModel(
            new Object[]{"STT", "Tử số", "Mẫu số", "Phân số"}, 0) {
        @Override
        public boolean isCellEditable(int r, int c) {
            return false;
        }
    };
    private final DefaultTableModel primeModel = new DefaultTableModel(
            new Object[]{"STT", "Tử số", "Mẫu số", "Phân số", "Mẫu nguyên tố"}, 0) {
        @Override
        public boolean isCellEditable(int r, int c) {
            return false;
        }
    };
    private final DefaultTableModel historyModel = new DefaultTableModel(
            new Object[]{"ID", "Mã lô", "Client", "Tổng", "Mẫu NT", "DES", "Hex Preview", "Trạng thái", "Thời gian"}, 0) {
        @Override
        public boolean isCellEditable(int r, int c) {
            return false;
        }
    };

    private final JTabbedPane centerTabs = new JTabbedPane();
    private final JButton refreshDbButton = new JButton("Làm mới CSDL");
    private final JButton exportSqlButton = new JButton("Xuất file SQL");
    private final JTextArea terminalLogArea = new JTextArea(7, 80);

    private final Border fieldBorder = BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(RULE, 1), new EmptyBorder(4, 7, 4, 7));

    private String mysqlHost = "localhost";
    private int mysqlPort = 3306;
    private String mysqlDb = "ltm_detai11";
    private String mysqlUser = "ptit";
    private String mysqlPassword = "123456";

    private DatabaseManager dbManager;
    private UdpFractionServer udpServer;
    private WebMonitorServer webMonitor;
    private volatile boolean showModalDialogs = true;

    public ServerFrame() {
        this(Path.of("data", "phanso.db"), Path.of("phanso.dat"), Path.of("slides"));
    }

    public ServerFrame(Path sqlitePath, Path datFilePath, Path slidesRoot) {
        super("Đề Tài 11 — UDP & DES Server Console");
        this.sqlitePath = sqlitePath;
        this.datFilePath = datFilePath;
        this.slidesRoot = slidesRoot;
        this.dbManager = new DatabaseManager(DatabaseManager.DbConfig.defaultSqlite(sqlitePath));

        setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
        setSize(1100, 700);
        setMinimumSize(new Dimension(960, 620));
        setLocationRelativeTo(null);

        initLayout();
        wireEvents();
        refreshLanIpLabel();
        refreshDbHistoryQuietly();

        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                stopServices();
            }
        });
    }

    public void setShowModalDialogs(boolean showModalDialogs) {
        this.showModalDialogs = showModalDialogs;
    }

    public void selectTab(int index) {
        centerTabs.setSelectedIndex(index);
    }

    /**
     * Loads real database + phanso.dat + batch snapshot for deterministic offscreen capture.
     */
    public void loadRealSnapshot(
            int udpPort,
            int webPort,
            String encKey,
            DesCrypto.Mode mode,
            String iv,
            String decKey,
            boolean autoDecrypt,
            String hexPreview,
            List<PhanSo> decoded,
            List<PhanSo> primes,
            String errorMessage,
            List<String> logLines) {
        udpPortField.setText(String.valueOf(udpPort));
        webPortField.setText(String.valueOf(webPort));
        encKeyField.setText(encKey);
        desModeCombo.setSelectedItem(mode);
        ivField.setText(iv);
        decKeyField.setText(decKey);
        autoDecryptCheck.setSelected(autoDecrypt);

        setRunningUi(true, "Đang chạy UDP :" + udpPort + " | Web :" + webPort);
        hexPreviewArea.setText(hexPreview);
        populateDecodedTable(decoded);
        populatePrimeTable(primes);

        if (errorMessage != null && !errorMessage.isBlank()) {
            showErrorBanner(errorMessage);
        } else {
            hideErrorBanner();
        }
        terminalLogArea.setText("");
        for (String line : logLines) {
            appendLog(line);
        }
        refreshDbHistoryQuietly();
    }

    private void initLayout() {
        JPanel root = new JPanel(new BorderLayout(0, 10));
        root.setBackground(PAPER_0);
        root.setBorder(new EmptyBorder(12, 14, 12, 14));
        setContentPane(root);

        JPanel northContainer = new JPanel();
        northContainer.setLayout(new BoxLayout(northContainer, BoxLayout.Y_AXIS));
        northContainer.setOpaque(false);

        // Title + LAN IPv4 readout
        JPanel titleRow = new JPanel(new BorderLayout(8, 0));
        titleRow.setOpaque(false);
        titleRow.setBorder(new EmptyBorder(0, 0, 8, 0));
        JLabel title = new JLabel("UDP & DES Server Console — Giải Mã & Lọc Phân Số Mẫu Nguyên Tố");
        title.setFont(FONT_TITLE);
        title.setForeground(INK);
        lanIpsLabel.setFont(FONT_MONO);
        lanIpsLabel.setForeground(INK_MUTED);
        titleRow.add(title, BorderLayout.WEST);
        titleRow.add(lanIpsLabel, BorderLayout.EAST);
        northContainer.add(titleRow);

        // Top control bar
        JPanel topBar = createHairlinePanel(new GridBagLayout());
        topBar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(RULE, 1), new EmptyBorder(8, 10, 8, 10)));
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(2, 0, 2, 8);
        gbc.anchor = GridBagConstraints.WEST;

        styleMonoField(udpPortField);
        styleMonoField(webPortField);
        dbSelector.setFont(FONT_UI);
        dbSelector.setBackground(PAPER_1);
        styleButton(mysqlConfigButton, false);
        mysqlConfigButton.setVisible(false);
        styleButton(startStopButton, true);
        styleBadge(serverStatusBadge, false);

        int col = 0;
        gbc.gridx = col++;
        topBar.add(styleLabel("UDP Port:"), gbc);
        gbc.gridx = col++;
        topBar.add(udpPortField, gbc);
        gbc.gridx = col++;
        topBar.add(styleLabel("CSDL:"), gbc);
        gbc.gridx = col++;
        topBar.add(dbSelector, gbc);
        gbc.gridx = col++;
        topBar.add(mysqlConfigButton, gbc);
        gbc.gridx = col++;
        topBar.add(styleLabel("Web Monitor:"), gbc);
        gbc.gridx = col++;
        topBar.add(webPortField, gbc);
        gbc.gridx = col++;
        topBar.add(startStopButton, gbc);
        gbc.gridx = col;
        gbc.weightx = 1.0;
        gbc.anchor = GridBagConstraints.EAST;
        gbc.insets = new Insets(2, 4, 2, 0);
        topBar.add(serverStatusBadge, gbc);

        northContainer.add(topBar);
        northContainer.add(Box.createVerticalStrut(8));

        // DES configuration strip
        JPanel desBar = createHairlinePanel(new GridBagLayout());
        desBar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(RULE, 1), new EmptyBorder(8, 10, 8, 10)));
        GridBagConstraints d = new GridBagConstraints();
        d.insets = new Insets(2, 0, 2, 8);
        d.anchor = GridBagConstraints.WEST;

        styleMonoField(encKeyField);
        desModeCombo.setFont(FONT_MONO_BOLD);
        desModeCombo.setBackground(PAPER_1);
        styleMonoField(ivField);
        styleMonoField(decKeyField);
        autoDecryptCheck.setFont(FONT_UI);
        autoDecryptCheck.setOpaque(false);
        autoDecryptCheck.setForeground(INK);
        styleButton(manualDecryptButton, false);

        d.gridy = 0;
        d.gridx = 0;
        desBar.add(styleLabel("Khóa mã hóa ghi phanso.dat (8 ký tự):"), d);
        d.gridx = 1;
        desBar.add(encKeyField, d);
        d.gridx = 2;
        desBar.add(styleLabel("Chế độ:"), d);
        d.gridx = 3;
        desBar.add(desModeCombo, d);
        d.gridx = 4;
        desBar.add(styleLabel("IV (8 ký tự):"), d);
        d.gridx = 5;
        desBar.add(ivField, d);
        d.gridx = 6;
        d.weightx = 1.0;
        desBar.add(Box.createHorizontalGlue(), d);

        d.gridy = 1;
        d.weightx = 0;
        d.gridx = 0;
        desBar.add(styleLabel("Khóa giải mã từ giao diện (8 ký tự):"), d);
        d.gridx = 1;
        desBar.add(decKeyField, d);
        d.gridx = 2;
        d.gridwidth = 3;
        desBar.add(autoDecryptCheck, d);
        d.gridx = 5;
        d.gridwidth = 2;
        d.weightx = 1.0;
        d.anchor = GridBagConstraints.EAST;
        d.insets = new Insets(2, 0, 2, 0);
        desBar.add(manualDecryptButton, d);

        northContainer.add(desBar);

        // Inline error alert banner (hidden unless wrong-key / decrypt error occurs)
        errorBanner.setBackground(DANGER_BG);
        errorBanner.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 1, 1, 1, DANGER),
                new EmptyBorder(7, 12, 7, 12)));
        errorBannerLabel.setFont(FONT_UI_BOLD);
        errorBannerLabel.setForeground(DANGER);
        errorBanner.add(errorBannerLabel, BorderLayout.CENTER);
        errorBanner.setVisible(false);
        northContainer.add(Box.createVerticalStrut(6));
        northContainer.add(errorBanner);

        root.add(northContainer, BorderLayout.NORTH);

        // Center tabbed panes
        centerTabs.setFont(FONT_UI_BOLD);
        centerTabs.setBackground(PAPER_1);
        centerTabs.addTab("Giám sát Giải mã & Phân số", buildMonitorPane());
        centerTabs.addTab("Lịch sử CSDL & Nhật ký", buildDbAndLogPane());
        root.add(centerTabs, BorderLayout.CENTER);
    }

    private JPanel buildMonitorPane() {
        JPanel pane = new JPanel(new BorderLayout(0, 8));
        pane.setBackground(PAPER_0);
        pane.setBorder(new EmptyBorder(8, 0, 0, 0));

        // phanso.dat Hex preview panel
        JPanel hexPanel = createHairlinePanel(new BorderLayout());
        JPanel hexHead = new JPanel(new BorderLayout());
        hexHead.setBackground(PAPER_2);
        hexHead.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, RULE),
                new EmptyBorder(6, 10, 6, 10)));
        JLabel hexTitle = new JLabel("Bản xem trước Hex của tệp bản mã phanso.dat");
        hexTitle.setFont(FONT_UI_BOLD);
        hexTitle.setForeground(INK);
        hexHead.add(hexTitle, BorderLayout.WEST);

        hexPreviewArea.setEditable(false);
        hexPreviewArea.setLineWrap(true);
        hexPreviewArea.setWrapStyleWord(true);
        hexPreviewArea.setFont(FONT_MONO);
        hexPreviewArea.setBackground(PAPER_1);
        hexPreviewArea.setForeground(INK);
        hexPreviewArea.setBorder(new EmptyBorder(6, 10, 6, 10));
        hexPreviewArea.setText("(Chưa có dữ liệu phanso.dat)");

        hexPanel.add(hexHead, BorderLayout.NORTH);
        hexPanel.add(hexPreviewArea, BorderLayout.CENTER);
        pane.add(hexPanel, BorderLayout.NORTH);

        JTable decodedTable = createStyledTable(decodedModel);
        JTable primeTable = createStyledTable(primeModel);
        JPanel left = buildTableCard("Phân số giải mã từ phanso.dat", decodedTable);
        JPanel right = buildTableCard("Phân số có mẫu nguyên tố", primeTable);

        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, left, right);
        split.setResizeWeight(0.5);
        split.setDividerSize(8);
        split.setBorder(null);
        split.setOpaque(false);
        pane.add(split, BorderLayout.CENTER);

        return pane;
    }

    private JPanel buildDbAndLogPane() {
        JPanel pane = new JPanel(new BorderLayout(0, 8));
        pane.setBackground(PAPER_0);
        pane.setBorder(new EmptyBorder(8, 0, 0, 0));

        JPanel dbCard = createHairlinePanel(new BorderLayout());
        JPanel dbHead = new JPanel(new BorderLayout());
        dbHead.setBackground(PAPER_2);
        dbHead.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, RULE),
                new EmptyBorder(6, 10, 6, 10)));
        JLabel dbTitle = new JLabel("Lịch sử các lô phân số trong cơ sở dữ liệu");
        dbTitle.setFont(FONT_UI_BOLD);
        dbTitle.setForeground(INK);

        JPanel dbButtons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        dbButtons.setOpaque(false);
        styleButton(refreshDbButton, false);
        styleButton(exportSqlButton, true);
        dbButtons.add(refreshDbButton);
        dbButtons.add(exportSqlButton);
        dbHead.add(dbTitle, BorderLayout.WEST);
        dbHead.add(dbButtons, BorderLayout.EAST);

        JTable historyTable = createStyledTable(historyModel);
        historyTable.setAutoResizeMode(JTable.AUTO_RESIZE_ALL_COLUMNS);
        JScrollPane dbScroll = new JScrollPane(historyTable);
        dbScroll.setBorder(null);
        dbScroll.getViewport().setBackground(PAPER_1);
        dbCard.add(dbHead, BorderLayout.NORTH);
        dbCard.add(dbScroll, BorderLayout.CENTER);

        // Dark slate Consolas terminal log
        JPanel logCard = createHairlinePanel(new BorderLayout());
        JPanel logHead = new JPanel(new BorderLayout());
        logHead.setBackground(new Color(30, 37, 48));
        logHead.setBorder(new EmptyBorder(6, 10, 6, 10));
        JLabel logTitle = new JLabel("Nhật ký hoạt động Server");
        logTitle.setFont(FONT_UI_BOLD);
        logTitle.setForeground(TERM_FG);
        logHead.add(logTitle, BorderLayout.WEST);

        terminalLogArea.setEditable(false);
        terminalLogArea.setFont(FONT_MONO);
        terminalLogArea.setBackground(TERM_BG);
        terminalLogArea.setForeground(TERM_FG);
        terminalLogArea.setBorder(new EmptyBorder(8, 10, 8, 10));
        JScrollPane logScroll = new JScrollPane(terminalLogArea);
        logScroll.setBorder(null);

        logCard.add(logHead, BorderLayout.NORTH);
        logCard.add(logScroll, BorderLayout.CENTER);

        JSplitPane verticalSplit = new JSplitPane(JSplitPane.VERTICAL_SPLIT, dbCard, logCard);
        verticalSplit.setResizeWeight(0.62);
        verticalSplit.setDividerSize(8);
        verticalSplit.setBorder(null);
        verticalSplit.setOpaque(false);
        pane.add(verticalSplit, BorderLayout.CENTER);

        return pane;
    }

    private JPanel buildTableCard(String titleText, JTable table) {
        JPanel card = createHairlinePanel(new BorderLayout());
        JPanel head = new JPanel(new BorderLayout());
        head.setBackground(PAPER_2);
        head.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, RULE),
                new EmptyBorder(7, 10, 7, 10)));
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
        table.setRowHeight(25);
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
        dbSelector.addActionListener(e -> {
            boolean isMysql = DB_OPT_MYSQL.equals(dbSelector.getSelectedItem());
            mysqlConfigButton.setVisible(isMysql);
            if (isMysql) {
                promptMysqlCredentials();
            }
        });
        mysqlConfigButton.addActionListener(e -> promptMysqlCredentials());
        startStopButton.addActionListener(e -> {
            if (udpServer != null && udpServer.isRunning()) {
                stopServices();
            } else {
                startServices();
            }
        });

        Runnable syncCryptoParams = () -> {
            if (udpServer != null) {
                udpServer.setEncryptionParams(
                        encKeyField.getText(),
                        (DesCrypto.Mode) desModeCombo.getSelectedItem(),
                        ivField.getText());
                udpServer.setDecryptionParams(
                        decKeyField.getText(),
                        (DesCrypto.Mode) desModeCombo.getSelectedItem(),
                        ivField.getText());
                udpServer.setAutoDecryptOnReceive(autoDecryptCheck.isSelected());
            }
        };
        autoDecryptCheck.addActionListener(e -> syncCryptoParams.run());
        desModeCombo.addActionListener(e -> {
            boolean cbc = desModeCombo.getSelectedItem() == DesCrypto.Mode.CBC;
            ivField.setEnabled(cbc);
            syncCryptoParams.run();
        });
        ivField.setEnabled(desModeCombo.getSelectedItem() == DesCrypto.Mode.CBC);

        manualDecryptButton.addActionListener(e -> triggerManualDecrypt());
        refreshDbButton.addActionListener(e -> refreshDbHistoryQuietly());
        exportSqlButton.addActionListener(e -> exportSqlAction());
    }

    private void promptMysqlCredentials() {
        JTextField hostF = new JTextField(mysqlHost);
        JTextField portF = new JTextField(String.valueOf(mysqlPort));
        JTextField dbF = new JTextField(mysqlDb);
        JTextField userF = new JTextField(mysqlUser);
        JPasswordField passF = new JPasswordField(mysqlPassword);

        JPanel form = new JPanel(new GridBagLayout());
        GridBagConstraints g = new GridBagConstraints();
        g.insets = new Insets(4, 4, 4, 4);
        g.fill = GridBagConstraints.HORIZONTAL;
        String[] labels = {"MySQL Host:", "Port:", "Database:", "Username:", "Password:"};
        JTextField[] fields = {hostF, portF, dbF, userF, passF};
        for (int i = 0; i < labels.length; i++) {
            g.gridx = 0;
            g.gridy = i;
            g.weightx = 0;
            form.add(new JLabel(labels[i]), g);
            g.gridx = 1;
            g.weightx = 1.0;
            fields[i].setFont(FONT_MONO);
            form.add(fields[i], g);
        }

        int choice = JOptionPane.showConfirmDialog(
                this, form, "Cấu hình kết nối MySQL", JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        if (choice == JOptionPane.OK_OPTION) {
            try {
                mysqlHost = hostF.getText().trim();
                mysqlPort = Integer.parseInt(portF.getText().trim());
                mysqlDb = dbF.getText().trim();
                mysqlUser = userF.getText().trim();
                mysqlPassword = new String(passF.getPassword());
                appendLog("Cập nhật cấu hình MySQL: " + mysqlHost + ":" + mysqlPort + "/" + mysqlDb);
            } catch (Exception ex) {
                JOptionPane.showMessageDialog(this, "Port MySQL không hợp lệ.", "Lỗi", JOptionPane.ERROR_MESSAGE);
            }
        }
    }

    private void startServices() {
        int udpPort;
        int webPort;
        try {
            udpPort = Integer.parseInt(udpPortField.getText().trim());
            webPort = Integer.parseInt(webPortField.getText().trim());
            if (udpPort < 1 || udpPort > 65535 || webPort < 1 || webPort > 65535) {
                throw new IllegalArgumentException("Cổng phải nằm trong [1, 65535].");
            }
        } catch (Exception ex) {
            showErrorDialog("Cổng không hợp lệ", "Vui lòng nhập cổng UDP và Web Monitor hợp lệ (1..65535).");
            return;
        }

        DatabaseManager.DbConfig config = DB_OPT_MYSQL.equals(dbSelector.getSelectedItem())
                ? DatabaseManager.DbConfig.mysql(mysqlHost, mysqlPort, mysqlDb, mysqlUser, mysqlPassword)
                : DatabaseManager.DbConfig.defaultSqlite(sqlitePath);

        startStopButton.setEnabled(false);
        new SwingWorker<Void, Void>() {
            @Override
            protected Void doInBackground() throws Exception {
                DatabaseManager newDb = new DatabaseManager(config);
                newDb.initSchema();
                newDb.testConnection();

                UdpFractionServer srv = new UdpFractionServer(udpPort, newDb, datFilePath);
                srv.setEncryptionParams(
                        encKeyField.getText(),
                        (DesCrypto.Mode) desModeCombo.getSelectedItem(),
                        ivField.getText());
                srv.setDecryptionParams(
                        decKeyField.getText(),
                        (DesCrypto.Mode) desModeCombo.getSelectedItem(),
                        ivField.getText());
                srv.setAutoDecryptOnReceive(autoDecryptCheck.isSelected());
                srv.setListener(createServerListener());
                srv.start();

                WebMonitorServer web = new WebMonitorServer(webPort, newDb, datFilePath, slidesRoot);
                web.start();

                dbManager = newDb;
                udpServer = srv;
                webMonitor = web;
                return null;
            }

            @Override
            protected void done() {
                startStopButton.setEnabled(true);
                try {
                    get();
                    hideErrorBanner();
                    setRunningUi(true, "Đang chạy UDP :" + udpPort + " | Web :" + webPort);
                    appendLog("Web Monitor sẵn sàng tại http://127.0.0.1:" + webPort + "/");
                    refreshDbHistoryQuietly();
                } catch (Exception ex) {
                    Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
                    stopServices();
                    showErrorDialog("Không thể khởi động Server", cause.getMessage());
                }
            }
        }.execute();
    }

    private void stopServices() {
        if (udpServer != null) {
            udpServer.stop();
            udpServer = null;
        }
        if (webMonitor != null) {
            webMonitor.stop();
            webMonitor = null;
        }
        setRunningUi(false, "Đã dừng");
    }

    private void triggerManualDecrypt() {
        UdpFractionServer srv = this.udpServer;
        if (srv == null) {
            showErrorDialog("Server chưa chạy", "Hãy khởi động Server trước khi giải mã phanso.dat.");
            return;
        }
        String key = decKeyField.getText();
        DesCrypto.Mode mode = (DesCrypto.Mode) desModeCombo.getSelectedItem();
        String iv = ivField.getText();
        srv.setDecryptionParams(key, mode, iv);

        manualDecryptButton.setEnabled(false);
        new SwingWorker<UdpFractionServer.DecryptionOutcome, Void>() {
            @Override
            protected UdpFractionServer.DecryptionOutcome doInBackground() throws Exception {
                return srv.decryptDatAndSendToClient(key, mode, iv);
            }

            @Override
            protected void done() {
                manualDecryptButton.setEnabled(true);
                try {
                    get();
                    hideErrorBanner();
                } catch (Exception ex) {
                    Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
                    showErrorBanner("Lỗi giải mã phanso.dat: " + cause.getMessage());
                    showErrorDialog("Giải mã phanso.dat thất bại", cause.getMessage());
                }
            }
        }.execute();
    }

    private UdpFractionServer.ServerListener createServerListener() {
        return new UdpFractionServer.ServerListener() {
            @Override
            public void onLog(String message) {
                SwingUtilities.invokeLater(() -> appendLog(message));
            }

            @Override
            public void onBatchReceived(
                    String batchId, String clientEndpoint, List<PhanSo> received, DesCrypto.EncryptedPayload payload) {
                SwingUtilities.invokeLater(() -> {
                    hideErrorBanner();
                    hexPreviewArea.setText(payload.toHexPreview(64));
                    decodedModel.setRowCount(0);
                    primeModel.setRowCount(0);
                    refreshDbHistoryQuietly();
                });
            }

            @Override
            public void onDecrypted(String batchId, List<PhanSo> decoded, List<PhanSo> primes) {
                SwingUtilities.invokeLater(() -> {
                    hideErrorBanner();
                    populateDecodedTable(decoded);
                    populatePrimeTable(primes);
                    refreshDbHistoryQuietly();
                });
            }

            @Override
            public void onDecryptError(String batchId, String reason) {
                SwingUtilities.invokeLater(() -> {
                    showErrorBanner("Lỗi giải mã lô " + batchId + ": " + reason);
                    refreshDbHistoryQuietly();
                    if (autoDecryptCheck.isSelected() && showModalDialogs) {
                        JOptionPane.showMessageDialog(ServerFrame.this,
                                "Giải mã tự động thất bại cho lô " + batchId + ":\n" + reason,
                                "Lỗi giải mã DES", JOptionPane.ERROR_MESSAGE);
                    }
                });
            }
        };
    }

    private void exportSqlAction() {
        try {
            Path sqliteOut = Path.of("database", "phanso_sqlite.sql");
            Path mysqlOut = Path.of("database", "phanso_mysql.sql");
            dbManager.exportSqlScripts(sqliteOut, mysqlOut);
            appendLog("Đã xuất SQL: " + sqliteOut + " và " + mysqlOut);
            if (showModalDialogs) {
                JOptionPane.showMessageDialog(this,
                        "Đã xuất dữ liệu CSDL ra:\n- " + sqliteOut + "\n- " + mysqlOut,
                        "Xuất SQL thành công", JOptionPane.INFORMATION_MESSAGE);
            }
        } catch (Exception ex) {
            showErrorDialog("Xuất SQL thất bại", ex.getMessage());
        }
    }

    private void refreshDbHistoryQuietly() {
        try {
            List<DatabaseManager.BatchRecord> rows = dbManager.listRecentBatches(50);
            historyModel.setRowCount(0);
            for (DatabaseManager.BatchRecord b : rows) {
                historyModel.addRow(new Object[]{
                    b.id(),
                    b.batchCode(),
                    b.clientEndpoint(),
                    b.totalCount(),
                    b.primeCount(),
                    b.desMode(),
                    b.cipherHexPreview(),
                    b.status(),
                    b.createdAt()
                });
            }
        } catch (Exception ignored) {
        }
    }

    private void populateDecodedTable(List<PhanSo> list) {
        decodedModel.setRowCount(0);
        for (int i = 0; i < list.size(); i++) {
            PhanSo ps = list.get(i);
            decodedModel.addRow(new Object[]{i + 1, ps.tuSo(), ps.mauSo(), ps.toWire()});
        }
    }

    private void populatePrimeTable(List<PhanSo> primes) {
        primeModel.setRowCount(0);
        for (int i = 0; i < primes.size(); i++) {
            PhanSo ps = primes.get(i);
            primeModel.addRow(new Object[]{i + 1, ps.tuSo(), ps.mauSo(), ps.toWire(), "Nguyên tố"});
        }
    }

    private void setRunningUi(boolean running, String badgeText) {
        udpPortField.setEnabled(!running);
        webPortField.setEnabled(!running);
        dbSelector.setEnabled(!running);
        mysqlConfigButton.setEnabled(!running);
        if (running) {
            startStopButton.setText("Dừng Server");
            startStopButton.setBackground(PAPER_1);
            startStopButton.setForeground(DANGER);
            startStopButton.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(DANGER, 1), new EmptyBorder(5, 11, 5, 11)));
            styleBadge(serverStatusBadge, true);
        } else {
            startStopButton.setText("Khởi động Server");
            styleButton(startStopButton, true);
            styleBadge(serverStatusBadge, false);
        }
        serverStatusBadge.setText(badgeText);
    }

    private void showErrorBanner(String text) {
        errorBannerLabel.setText(text);
        errorBanner.setVisible(true);
        revalidate();
        repaint();
    }

    private void hideErrorBanner() {
        errorBanner.setVisible(false);
        revalidate();
        repaint();
    }

    private void showErrorDialog(String title, String message) {
        if (showModalDialogs) {
            JOptionPane.showMessageDialog(this, message, title, JOptionPane.ERROR_MESSAGE);
        }
    }

    private void refreshLanIpLabel() {
        List<String> ips = UdpFractionServer.listLocalIpv4Addresses();
        lanIpsLabel.setText("LAN IPv4: " + String.join(", ", ips));
    }

    private void appendLog(String msg) {
        String line = "[" + LocalTime.now().format(TIME_FMT) + "] " + msg + "\n";
        terminalLogArea.append(line);
        terminalLogArea.setCaretPosition(terminalLogArea.getDocument().getLength());
    }

    private JPanel createHairlinePanel(java.awt.LayoutManager layout) {
        JPanel panel = new JPanel(layout);
        panel.setBackground(PAPER_1);
        panel.setBorder(BorderFactory.createLineBorder(RULE, 1));
        return panel;
    }

    private JLabel styleLabel(String text) {
        JLabel label = new JLabel(text);
        label.setFont(FONT_UI);
        label.setForeground(INK);
        return label;
    }

    private void styleMonoField(JTextField field) {
        field.setFont(FONT_MONO_BOLD);
        field.setForeground(INK);
        field.setDisabledTextColor(INK_MUTED);
        field.setBackground(PAPER_1);
        field.setBorder(fieldBorder);
    }

    private void styleButton(JButton btn, boolean primary) {
        btn.setFont(FONT_UI_BOLD);
        btn.setFocusPainted(false);
        btn.setOpaque(true);
        if (primary) {
            btn.setBackground(ACCENT);
            btn.setForeground(Color.WHITE);
            btn.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(ACCENT.darker(), 1), new EmptyBorder(5, 11, 5, 11)));
        } else {
            btn.setBackground(PAPER_2);
            btn.setForeground(INK);
            btn.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(RULE, 1), new EmptyBorder(5, 11, 5, 11)));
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
                    new EmptyBorder(4, 9, 4, 9)));
        } else {
            badge.setBackground(PAPER_2);
            badge.setForeground(INK_MUTED);
            badge.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(RULE, 1),
                    new EmptyBorder(4, 9, 4, 9)));
        }
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            try {
                UIManager.setLookAndFeel(UIManager.getCrossPlatformLookAndFeelClassName());
            } catch (Exception ignored) {
            }
            ServerFrame frame = new ServerFrame();
            frame.setVisible(true);
        });
    }
}
