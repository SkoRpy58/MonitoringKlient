import com.sun.management.OperatingSystemMXBean;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.lang.management.ManagementFactory;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class Main extends JFrame {
    private final Color background = new Color(13, 15, 20);
    private final Color sidebarColor = new Color(9, 11, 16);
    private final Color panel = new Color(25, 29, 38);
    private final Color accent = new Color(255, 70, 85);
    private final Color textColor = new Color(240, 242, 247);
    private final Color muted = new Color(151, 160, 176);

    private final Map<String, JLabel> values = new LinkedHashMap<>();
    private final Map<String, JPanel> metricCards = new LinkedHashMap<>();
    private final Map<String, JCheckBox> options = new LinkedHashMap<>();
    private final ScheduledExecutorService monitor = Executors.newScheduledThreadPool(3);
    private final HttpClient httpClient = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(1))
        .build();
    private final OperatingSystemMXBean osBean =
        (OperatingSystemMXBean) ManagementFactory.getOperatingSystemMXBean();

    private JPanel dashboard;
    private JPanel cardsPanel;
    private JPanel statusPanel;
    private JLabel trackingStatus;
    private TrayIcon trayIcon;
    private volatile long lastFrameUpdate = 0;
    private volatile boolean gameDetected = false;
    private volatile int frameTimeCol = -1;
    private Process presentMonProcess;

    private static final String GAME_PROCESS = "VALORANT-Win64-Shipping.exe";
    private static final String PRESENTMON = "E:\\Programs\\PresentMonFPS\\PresentMon-2.6.1-x64.exe";
    private static final String LHM_EXE = "E:\\Programs\\LibreHardwareMonitor\\LibreHardwareMonitor.exe";
    private static final String SESSION_NAME = "GameMonSession";
    private static final String LHM_URL = "http://localhost:8085/data.json";

    private static final Map<String, String> GPU_SENSORS = new LinkedHashMap<>();
    static {
        GPU_SENSORS.put("/gpu-amd/0/load/0", "GPU LOAD");
        GPU_SENSORS.put("/gpu-amd/0/temperature/0", "GPU TEMP");
        GPU_SENSORS.put("/gpu-amd/0/temperature/1", "GPU MEMORY TEMP");
        GPU_SENSORS.put("/gpu-amd/0/temperature/7", "HOT SPOT");
        GPU_SENSORS.put("/gpu-amd/0/power/3", "GPU POWER");
        GPU_SENSORS.put("/gpu-amd/0/clock/0", "GPU CLOCK");
        GPU_SENSORS.put("/gpu-amd/0/clock/2", "GPU MEMORY CLOCK");
        GPU_SENSORS.put("/gpu-amd/0/smalldata/0", "VRAM USED");
        GPU_SENSORS.put("/gpu-amd/0/smalldata/2", "VRAM TOTAL");
        GPU_SENSORS.put("/gpu-amd/0/fan/0", "FAN SPEED");
    }

    public Main() {
        setTitle("GAME MONITOR // SYSTEM TELEMETRY");
        setSize(1050, 720);
        setMinimumSize(new Dimension(900, 640));
        setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        setLocationRelativeTo(null);
        getContentPane().setBackground(background);
        setLayout(new BorderLayout());

        UIManager.put("Panel.background", background);
        UIManager.put("OptionPane.background", panel);
        UIManager.put("OptionPane.messageForeground", textColor);
        UIManager.put("CheckBox.background", background);
        UIManager.put("CheckBox.foreground", textColor);

        add(createSidebar(), BorderLayout.WEST);
        add(createDashboard(), BorderLayout.CENTER);
        setupSystemTray();

        monitor.execute(this::bootLibreHardwareMonitorFast);
        monitor.scheduleAtFixedRate(this::updateCpuAndRam, 0, 1, TimeUnit.SECONDS);
        monitor.scheduleAtFixedRate(this::updateGpuMetrics, 0, 1, TimeUnit.SECONDS);
        monitor.scheduleAtFixedRate(this::refreshFrameMetrics, 0, 500, TimeUnit.MILLISECONDS);
        startPresentMon();

        Runtime.getRuntime().addShutdownHook(new Thread(this::shutdownMonitoring));

        addWindowListener(new java.awt.event.WindowAdapter() {
            @Override
            public void windowClosing(java.awt.event.WindowEvent e) {
                confirmExit();
            }

            @Override
            public void windowIconified(java.awt.event.WindowEvent e) {
                if (trayIcon != null) {
                    setVisible(false);
                }
            }
        });
    }

    private void setupSystemTray() {
        if (!SystemTray.isSupported()) return;
        try {
            SystemTray tray = SystemTray.getSystemTray();
            BufferedImage img = new BufferedImage(32, 32, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = img.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(accent);
            g.fillRoundRect(2, 2, 28, 28, 8, 8);
            g.setColor(Color.WHITE);
            g.setFont(new Font("Arial", Font.BOLD, 16));
            g.drawString("M", 9, 22);
            g.dispose();

            PopupMenu popup = new PopupMenu();
            MenuItem openItem = new MenuItem("Открыть Game Monitor");
            MenuItem exitItem = new MenuItem("Выход");

            openItem.addActionListener(e -> restoreFromTray());
            exitItem.addActionListener(e -> {
                shutdownMonitoring();
                tray.remove(trayIcon);
                dispose();
                System.exit(0);
            });

            popup.add(openItem);
            popup.addSeparator();
            popup.add(exitItem);

            trayIcon = new TrayIcon(img, "Game Monitor", popup);
            trayIcon.setImageAutoSize(true);
            trayIcon.addActionListener(e -> restoreFromTray());
            trayIcon.addMouseListener(new java.awt.event.MouseAdapter() {
                @Override
                public void mouseClicked(java.awt.event.MouseEvent e) {
                    if (e.getButton() == java.awt.event.MouseEvent.BUTTON1) {
                        restoreFromTray();
                    }
                }
            });
            tray.add(trayIcon);
        } catch (Exception ignored) {
        }
    }

    private void restoreFromTray() {
        SwingUtilities.invokeLater(() -> {
            setVisible(true);
            setExtendedState(JFrame.NORMAL);
            toFront();
            requestFocus();
        });
    }

    private JPanel createSidebar() {
        JPanel sidebar = new JPanel();
        sidebar.setOpaque(true);
        sidebar.setBackground(sidebarColor);
        sidebar.setPreferredSize(new Dimension(205, 0));
        sidebar.setLayout(new BoxLayout(sidebar, BoxLayout.Y_AXIS));
        sidebar.setBorder(new EmptyBorder(28, 17, 22, 17));

        JLabel logo = new JLabel("GAME MONITOR");
        logo.setForeground(textColor);
        logo.setFont(new Font("Arial", Font.BOLD, 17));
        logo.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel subtitle = new JLabel("SYSTEM TELEMETRY");
        subtitle.setForeground(muted);
        subtitle.setFont(new Font("Arial", Font.BOLD, 9));
        subtitle.setAlignmentX(Component.LEFT_ALIGNMENT);

        sidebar.add(logo);
        sidebar.add(Box.createVerticalStrut(5));
        sidebar.add(subtitle);
        sidebar.add(Box.createVerticalStrut(36));
        sidebar.add(sectionLabel("НАВИГАЦИЯ"));
        sidebar.add(Box.createVerticalStrut(12));

        JButton home = createButton("⌂    ОБЗОР", false);
        JButton settings = createButton("⚙    НАСТРОЙКИ", false);
        home.addActionListener(e -> showDashboard());
        settings.addActionListener(e -> showSettings());
        sidebar.add(home);
        sidebar.add(Box.createVerticalStrut(9));
        sidebar.add(settings);
        sidebar.add(Box.createVerticalGlue());

        JButton exit = createButton("↪    ВЫХОД", true);
        exit.addActionListener(e -> confirmExit());
        sidebar.add(exit);
        return sidebar;
    }

    private JLabel sectionLabel(String text) {
        JLabel label = new JLabel(text);
        label.setForeground(new Color(105, 114, 130));
        label.setFont(new Font("Arial", Font.BOLD, 9));
        label.setAlignmentX(Component.LEFT_ALIGNMENT);
        return label;
    }

    private JButton createButton(String name, boolean danger) {
        JButton button = new JButton(name);
        button.setForeground(danger ? new Color(255, 105, 112) : textColor);
        button.setBackground(danger ? new Color(48, 25, 32) : new Color(25, 30, 40));
        button.setOpaque(true);
        button.setContentAreaFilled(true);
        button.setFocusPainted(false);
        button.setBorderPainted(false);
        button.setFont(new Font("Arial", Font.BOLD, 11));
        button.setHorizontalAlignment(SwingConstants.LEFT);
        button.setBorder(new EmptyBorder(13, 14, 13, 10));
        button.setMaximumSize(new Dimension(175, 43));
        button.setPreferredSize(new Dimension(175, 43));
        button.setAlignmentX(Component.LEFT_ALIGNMENT);
        button.setCursor(new Cursor(Cursor.HAND_CURSOR));
        Color normal = danger ? new Color(48, 25, 32) : new Color(25, 30, 40);
        Color hover = danger ? new Color(75, 31, 40) : new Color(42, 49, 63);
        button.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override public void mouseEntered(java.awt.event.MouseEvent e) { button.setBackground(hover); }
            @Override public void mouseExited(java.awt.event.MouseEvent e) { button.setBackground(normal); }
        });
        return button;
    }

    private JPanel createDashboard() {
        dashboard = new JPanel(new BorderLayout(14, 16));
        dashboard.setOpaque(true);
        dashboard.setBackground(background);
        dashboard.setBorder(new EmptyBorder(25, 28, 24, 28));

        JPanel top = new JPanel(new BorderLayout(8, 8));
        top.setOpaque(false);
        JPanel headings = new JPanel();
        headings.setOpaque(false);
        headings.setLayout(new BoxLayout(headings, BoxLayout.Y_AXIS));
        JLabel eyebrow = new JLabel("LIVE SYSTEM TELEMETRY  //  PC OVERVIEW");
        eyebrow.setForeground(accent);
        eyebrow.setFont(new Font("Arial", Font.BOLD, 9));
        JLabel title = new JLabel("Мониторинг системы");
        title.setForeground(textColor);
        title.setFont(new Font("Arial", Font.BOLD, 26));
        headings.add(eyebrow);
        headings.add(Box.createVerticalStrut(6));
        headings.add(title);

        statusPanel = new JPanel();
        statusPanel.setOpaque(true);
        statusPanel.setBackground(new Color(35, 25, 32));
        statusPanel.setBorder(new EmptyBorder(10, 13, 10, 13));
        trackingStatus = new JLabel("●  ИГРА НЕ ЗАПУЩЕНА");
        trackingStatus.setForeground(new Color(255, 105, 112));
        trackingStatus.setFont(new Font("Arial", Font.BOLD, 10));
        statusPanel.add(trackingStatus);
        top.add(headings, BorderLayout.WEST);
        top.add(statusPanel, BorderLayout.EAST);

        cardsPanel = new JPanel(new GridLayout(0, 3, 12, 12));
        cardsPanel.setOpaque(true);
        cardsPanel.setBackground(background);
        addMetric(cardsPanel, "FPS", "—", "кадров/сек");
        addMetric(cardsPanel, "FRAME TIME", "—", "мс");
        addMetric(cardsPanel, "GPU LOAD", "—", "%");
        addMetric(cardsPanel, "GPU TEMP", "—", "°C");
        addMetric(cardsPanel, "HOT SPOT", "—", "°C");
        addMetric(cardsPanel, "GPU POWER", "—", "Вт");
        addMetric(cardsPanel, "GPU CLOCK", "—", "МГц");
        addMetric(cardsPanel, "GPU MEMORY CLOCK", "—", "МГц");
        addMetric(cardsPanel, "VRAM USED", "—", "МБ");
        addMetric(cardsPanel, "VRAM TOTAL", "—", "МБ");
        addMetric(cardsPanel, "FAN SPEED", "—", "об/мин");
        addMetric(cardsPanel, "GPU MEMORY TEMP", "—", "°C");
        addMetric(cardsPanel, "CPU LOAD", "—", "%");
        addMetric(cardsPanel, "RAM", "—", "ГБ");

        JScrollPane scroll = new JScrollPane(cardsPanel);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        scroll.getVerticalScrollBar().setUnitIncrement(18);
        scroll.getVerticalScrollBar().setBackground(background);
        dashboard.add(top, BorderLayout.NORTH);
        dashboard.add(scroll, BorderLayout.CENTER);
        return dashboard;
    }

    private void addMetric(JPanel container, String name, String value, String unit) {
        JPanel card = new JPanel(new BorderLayout(5, 5));
        card.setOpaque(true);
        card.setBackground(panel);
        card.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createMatteBorder(0, 3, 0, 0, accent),
            new EmptyBorder(10, 13, 10, 10)));
        card.setPreferredSize(new Dimension(190, 83));

        JLabel title = new JLabel(name);
        title.setForeground(muted);
        title.setFont(new Font("Arial", Font.BOLD, 10));
        JLabel number = new JLabel(value + (unit.isEmpty() ? "" : " " + unit));
        number.setForeground(textColor);
        number.setFont(new Font("Arial", Font.BOLD, 18));
        values.put(name, number);
        metricCards.put(name, card);
        card.add(title, BorderLayout.NORTH);
        card.add(number, BorderLayout.CENTER);
        container.add(card);
    }

    private void showDashboard() {
        getContentPane().remove(1);
        getContentPane().add(dashboard, BorderLayout.CENTER);
        revalidate();
        repaint();
    }

    private void showSettings() {
        JPanel page = new JPanel(new BorderLayout(12, 15));
        page.setOpaque(true);
        page.setBackground(background);
        page.setBorder(new EmptyBorder(28, 30, 28, 30));
        JLabel title = new JLabel("НАСТРОЙКИ ОТОБРАЖЕНИЯ");
        title.setForeground(textColor);
        title.setFont(new Font("Arial", Font.BOLD, 23));
        JLabel hint = new JLabel("Выбери показатели, которые будут видны на главном экране");
        hint.setForeground(muted);
        hint.setFont(new Font("Arial", Font.PLAIN, 11));
        JPanel heading = new JPanel();
        heading.setOpaque(false);
        heading.setLayout(new BoxLayout(heading, BoxLayout.Y_AXIS));
        heading.add(title);
        heading.add(Box.createVerticalStrut(7));
        heading.add(hint);

        JPanel choices = new JPanel(new GridLayout(0, 2, 10, 8));
        choices.setOpaque(false);
        for (String name : values.keySet()) {
            JCheckBox check = options.get(name);
            if (check == null) {
                check = new JCheckBox(name);
                check.setSelected(true);
                check.setForeground(textColor);
                check.setBackground(panel);
                check.setOpaque(true);
                check.setFont(new Font("Arial", Font.BOLD, 12));
                check.setBorder(new EmptyBorder(10, 12, 10, 12));
                options.put(name, check);
            }
            choices.add(check);
        }
        JButton apply = createButton("✓    ПРИМЕНИТЬ И ВЕРНУТЬСЯ", false);
        apply.setAlignmentX(Component.LEFT_ALIGNMENT);
        apply.addActionListener(e -> applySettings());
        page.add(heading, BorderLayout.NORTH);
        page.add(choices, BorderLayout.CENTER);
        page.add(apply, BorderLayout.SOUTH);

        getContentPane().remove(1);
        getContentPane().add(page, BorderLayout.CENTER);
        revalidate();
        repaint();
    }

    private void applySettings() {
        cardsPanel.removeAll();
        for (Map.Entry<String, JCheckBox> entry : options.entrySet()) {
            if (entry.getValue().isSelected()) {
                JPanel card = metricCards.get(entry.getKey());
                if (card != null) {
                    cardsPanel.add(card);
                }
            }
        }
        cardsPanel.revalidate();
        cardsPanel.repaint();
        showDashboard();
    }

    private void confirmExit() {
        int answer = JOptionPane.showConfirmDialog(this,
            "Закрыть Game Monitor? Мониторинг PresentMon и LibreHardwareMonitor тоже остановятся.",
            "Выход из приложения", JOptionPane.YES_NO_OPTION, JOptionPane.QUESTION_MESSAGE);
        if (answer == JOptionPane.YES_OPTION) {
            shutdownMonitoring();
            if (trayIcon != null && SystemTray.isSupported()) {
                SystemTray.getSystemTray().remove(trayIcon);
            }
            dispose();
            System.exit(0);
        }
    }

    private File findLibreHardwareMonitor() {
        File direct = new File(LHM_EXE);
        if (direct.exists()) return direct;

        File programsDir = new File("E:\\Programs");
        if (programsDir.exists() && programsDir.isDirectory()) {
            File[] dirs = programsDir.listFiles();
            if (dirs != null) {
                for (File dir : dirs) {
                    if (dir.isDirectory() && dir.getName().toLowerCase().contains("librehardware")) {
                        File candidate = new File(dir, "LibreHardwareMonitor.exe");
                        if (candidate.exists()) return candidate;
                    }
                }
            }
        }
        return null;
    }

    private boolean isLhmResponding() {
        try {
            HttpRequest req = HttpRequest.newBuilder()
                .uri(URI.create(LHM_URL))
                .timeout(Duration.ofMillis(400))
                .GET()
                .build();
            HttpResponse<Void> resp = httpClient.send(req, HttpResponse.BodyHandlers.discarding());
            return resp.statusCode() == 200;
        } catch (Exception e) {
            return false;
        }
    }

    private void bootLibreHardwareMonitorFast() {
        try {
            if (isLhmResponding()) {
                updateGpuMetrics();
                return;
            }

            File exe = findLibreHardwareMonitor();
            if (exe == null) return;

            File config = new File(exe.getParentFile(), "LibreHardwareMonitor.config");
            if (config.exists()) {
                String cfg = java.nio.file.Files.readString(config.toPath(), StandardCharsets.UTF_8);
                String updated = cfg
                    .replaceAll("key=\"startMinMenuItem\"\\s+value=\"false\"", "key=\"startMinMenuItem\" value=\"true\"")
                    .replaceAll("key=\"minTrayMenuItem\"\\s+value=\"false\"", "key=\"minTrayMenuItem\" value=\"true\"")
                    .replaceAll("key=\"runWebServerMenuItem\"\\s+value=\"false\"", "key=\"runWebServerMenuItem\" value=\"true\"");
                if (!updated.equals(cfg)) {
                    java.nio.file.Files.writeString(config.toPath(), updated, StandardCharsets.UTF_8);
                }
            }

            String psStart =
                "$p = Start-Process -FilePath '" + exe.getAbsolutePath() + "' -WorkingDirectory '" + exe.getParent() + "' -WindowStyle Hidden -PassThru; " +
                "Add-Type -Name Win32 -Namespace Native -MemberDefinition '[DllImport(\"user32.dll\")] public static extern bool ShowWindow(IntPtr hWnd, int nCmdShow);'; " +
                "for ($i=0; $i -lt 40; $i++) { " +
                "  Start-Sleep -Milliseconds 50; " +
                "  $p.Refresh(); " +
                "  if ($p.MainWindowHandle -ne 0) { [Native.Win32]::ShowWindow($p.MainWindowHandle, 0) | Out-Null; break } " +
                "}";
            new ProcessBuilder("powershell.exe", "-NoProfile", "-Command", psStart)
                .redirectErrorStream(true).start();

            for (int i = 0; i < 30; i++) {
                Thread.sleep(200);
                if (isLhmResponding()) {
                    updateGpuMetrics();
                    break;
                }
            }
        } catch (Exception ignored) {
        }
    }

    private void updateCpuAndRam() {
        try {
            double cpuLoad = osBean.getCpuLoad();
            long totalMem = osBean.getTotalMemorySize();
            long freeMem = osBean.getFreeMemorySize();

            if (totalMem > 0) {
                double usedGb = (totalMem - freeMem) / (1024.0 * 1024.0 * 1024.0);
                String ramText = String.format(java.util.Locale.US, "%.1f ГБ", usedGb);
                int cpuPercent = cpuLoad >= 0 ? (int) Math.round(cpuLoad * 100.0) : -1;

                SwingUtilities.invokeLater(() -> {
                    if (cpuPercent >= 0) {
                        values.get("CPU LOAD").setText(cpuPercent + " %");
                    }
                    values.get("RAM").setText(ramText);
                });
            }
        } catch (Exception ignored) {
        }
    }

    private void updateGpuMetrics() {
        try {
            HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(LHM_URL))
                .timeout(Duration.ofSeconds(2))
                .GET()
                .build();
            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() != 200 || response.body() == null) return;

            String json = response.body();
            Map<String, String> parsed = new LinkedHashMap<>();

            for (Map.Entry<String, String> entry : GPU_SENSORS.entrySet()) {
                String val = extractSensorValue(json, entry.getKey());
                if (val != null && !val.equals("—")) {
                    parsed.put(entry.getValue(), val);
                }
            }

            if (!parsed.isEmpty()) {
                SwingUtilities.invokeLater(() -> {
                    for (Map.Entry<String, String> entry : parsed.entrySet()) {
                        JLabel label = values.get(entry.getKey());
                        if (label != null) {
                            label.setText(entry.getValue());
                        }
                    }
                });
            }
        } catch (Exception ignored) {
        }
    }

    private String extractSensorValue(String json, String sensorId) {
        int idPos = json.indexOf("\"SensorId\": \"" + sensorId + "\"");
        if (idPos < 0) {
            idPos = json.indexOf("\"SensorId\":\"" + sensorId + "\"");
        }
        if (idPos < 0) return null;

        int blockEnd = Math.min(json.length(), idPos + 600);
        String snippet = json.substring(idPos, blockEnd);
        Matcher m = Pattern.compile("\"Value\"\\s*:\\s*\"([^\"]+)\"").matcher(snippet);
        if (m.find()) {
            return decodeUnicodeEscapes(m.group(1)).trim();
        }
        return null;
    }

    private String decodeUnicodeEscapes(String input) {
        Matcher m = Pattern.compile("\\\\u([0-9a-fA-F]{4})").matcher(input);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            char ch = (char) Integer.parseInt(m.group(1), 16);
            m.appendReplacement(sb, Matcher.quoteReplacement(String.valueOf(ch)));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    private void cleanupWindowsSessions() {
        try {
            String psCleanup =
                "$procs = Get-Process -Name 'PresentMon*' -ErrorAction SilentlyContinue; " +
                "if ($procs) { " +
                "  $procs | Stop-Process -Force -ErrorAction SilentlyContinue; " +
                "  taskkill /F /IM PresentMon-2.6.1-x64.exe /T 2>$null | Out-Null " +
                "}; " +
                "$sessions = logman query -ets 2>$null | Select-String '" + SESSION_NAME + "|GameMon_|PresentMon|JavaGameMonitorSession'; " +
                "if ($sessions) { " +
                "  foreach ($line in $sessions) { " +
                "    $sName = ($line.ToString().Trim() -split '\\s+')[0]; " +
                "    if ($sName) { logman stop $sName -ets 2>$null | Out-Null } " +
                "  } " +
                "}";
            Process p = new ProcessBuilder("powershell.exe", "-NoProfile", "-Command", psCleanup)
                .redirectErrorStream(true).start();
            p.waitFor(4, TimeUnit.SECONDS);
            p.destroy();
        } catch (Exception ignored) {
        }
    }

    private void startPresentMon() {
        try {
            cleanupWindowsSessions();
            Thread.sleep(350);

            presentMonProcess = new ProcessBuilder(
                PRESENTMON,
                "--session_name", SESSION_NAME,
                "--stop_existing_session",
                "--process_name", GAME_PROCESS,
                "--output_stdout",
                "--no_console_stats",
                "--set_circular_buffer_size", "4096"
            ).redirectErrorStream(true).start();

            Thread readerThread = new Thread(() -> {
                try (BufferedReader reader = new BufferedReader(new InputStreamReader(presentMonProcess.getInputStream(), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = reader.readLine()) != null) {
                        parsePresentMonLine(line);
                    }
                    presentMonProcess.waitFor();
                } catch (Exception ignored) {
                }
            }, "PresentMon-Reader");
            readerThread.setDaemon(true);
            readerThread.start();
        } catch (Exception e) {
            SwingUtilities.invokeLater(() -> values.get("FPS").setText("ошибка запуска"));
        }
    }

    private void parsePresentMonLine(String line) {
        if (line == null || line.isBlank()) return;
        String[] columns = line.split(",", -1);

        if (frameTimeCol < 0) {
            for (int i = 0; i < columns.length; i++) {
                String col = columns[i].trim().replace("\"", "");
                if (col.equalsIgnoreCase("MsBetweenPresents") || col.equalsIgnoreCase("MsBetweenDisplayChange")) {
                    frameTimeCol = i;
                    return;
                }
            }
            return;
        }

        if (columns.length <= frameTimeCol) return;

        try {
            double frameTime = Double.parseDouble(columns[frameTimeCol].trim().replace("\"", ""));
            if (!Double.isFinite(frameTime) || frameTime <= 0 || frameTime > 1000) return;

            double fps = 1000.0 / frameTime;
            lastFrameUpdate = System.currentTimeMillis();

            if (!gameDetected) {
                gameDetected = true;
                SwingUtilities.invokeLater(() -> {
                    trackingStatus.setText("●  ИГРА ЗАПУЩЕНА");
                    trackingStatus.setForeground(new Color(80, 220, 130));
                    statusPanel.setBackground(new Color(22, 38, 30));
                });
            }
            SwingUtilities.invokeLater(() -> {
                values.get("FPS").setText(String.format(java.util.Locale.US, "%.0f кадров/сек", fps));
                values.get("FRAME TIME").setText(String.format(java.util.Locale.US, "%.2f мс", frameTime));
            });
        } catch (NumberFormatException ignored) {
        }
    }

    private void refreshFrameMetrics() {
        if (lastFrameUpdate != 0 && System.currentTimeMillis() - lastFrameUpdate > 2500) {
            if (gameDetected) {
                gameDetected = false;
                SwingUtilities.invokeLater(() -> {
                    trackingStatus.setText("●  ИГРА НЕ ЗАПУЩЕНА");
                    trackingStatus.setForeground(new Color(255, 105, 112));
                    statusPanel.setBackground(new Color(35, 25, 32));
                });
            }
            SwingUtilities.invokeLater(() -> {
                values.get("FPS").setText("— кадров/сек");
                values.get("FRAME TIME").setText("— мс");
            });
        }
    }

    private synchronized void shutdownMonitoring() {
        monitor.shutdownNow();
        if (presentMonProcess != null) {
            presentMonProcess.destroyForcibly();
        }
        try {
            new ProcessBuilder("taskkill", "/F", "/IM", "LibreHardwareMonitor.exe", "/T")
                .redirectErrorStream(true).start().waitFor(2, TimeUnit.SECONDS);
        } catch (Exception ignored) {
        }
        cleanupWindowsSessions();
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            Main app = new Main();
            app.setVisible(true);
        });
    }
}
