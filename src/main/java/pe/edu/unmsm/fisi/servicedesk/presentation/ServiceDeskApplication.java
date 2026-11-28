package pe.edu.unmsm.fisi.servicedesk.presentation;

import com.formdev.flatlaf.FlatLightLaf;
import pe.edu.unmsm.fisi.servicedesk.application.services.TicketService;
import pe.edu.unmsm.fisi.servicedesk.domain.observer.SlaAlertType;
import pe.edu.unmsm.fisi.servicedesk.domain.observer.SlaBreachEvent;
import pe.edu.unmsm.fisi.servicedesk.domain.observer.SlaBreachNotifier;
import pe.edu.unmsm.fisi.servicedesk.infrastructure.network.ServiceDeskTcpClient;
import pe.edu.unmsm.fisi.servicedesk.infrastructure.network.ServiceDeskTcpServer;
import pe.edu.unmsm.fisi.servicedesk.infrastructure.notification.ConsoleLogObserver;
import pe.edu.unmsm.fisi.servicedesk.infrastructure.notification.EmailAlertObserver;
import pe.edu.unmsm.fisi.servicedesk.infrastructure.notification.TcpBroadcastObserver;
import pe.edu.unmsm.fisi.servicedesk.infrastructure.persistence.SqliteTicketRepository;
import pe.edu.unmsm.fisi.servicedesk.infrastructure.worker.SlaSchedulerWorker;
import pe.edu.unmsm.fisi.servicedesk.presentation.controller.DesktopTicketController;
import pe.edu.unmsm.fisi.servicedesk.presentation.controller.DesktopTicketController.UserRole;
import pe.edu.unmsm.fisi.servicedesk.presentation.view.ConnectionDialog;
import pe.edu.unmsm.fisi.servicedesk.presentation.view.MainDashboardFrame;
import pe.edu.unmsm.fisi.servicedesk.presentation.view.components.BadgeLabel;
import pe.edu.unmsm.fisi.servicedesk.presentation.view.components.RoundedCardPanel;
import pe.edu.unmsm.fisi.servicedesk.presentation.view.components.UiTheme;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.UIManager;
import javax.swing.WindowConstants;
import javax.swing.border.EmptyBorder;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GraphicsEnvironment;
import java.awt.GridLayout;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.IOException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.concurrent.CountDownLatch;

/**
 * Punto de entrada principal de la aplicación Service Desk OGTI (Servidor TCP, Cliente Swing LAN y Modo Demo).
 */
public final class ServiceDeskApplication {

    public static final int DEFAULT_PORT = 5050;
    public static final String DEFAULT_HOST = "127.0.0.1";
    public static final String DEFAULT_SERVER_DB = "servicedesk.db";
    public static final String DEFAULT_DEMO_DB = "servicedesk-demo.db";
    private static final long SLA_CHECK_INTERVAL_SECONDS = 2L;

    private static final DateTimeFormatter SHORT_TIME_FMT =
            DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault());

    private ServiceDeskApplication() {
    }

    public static void main(String[] args) {
        if (args == null || args.length == 0) {
            configureLookAndFeel();
            SwingUtilities.invokeLater(() -> {
                ConnectionDialog dialog = new ConnectionDialog(null);
                dialog.setVisible(true);
            });
            return;
        }

        CliOptions options;
        try {
            options = CliOptions.parse(args);
        } catch (IllegalArgumentException ex) {
            System.err.println("Error en argumentos: " + ex.getMessage());
            printUsage();
            System.exit(1);
            return;
        }

        if (options.help) {
            printUsage();
            System.exit(0);
            return;
        }

        if (options.serverMode) {
            runServerMode(options);
            return;
        }

        configureLookAndFeel();

        if (options.demoMode) {
            runDemoCliMode(options.port, options.dbPath != null ? options.dbPath : DEFAULT_DEMO_DB);
            return;
        }

        if (options.clientMode) {
            runClientCliMode(options.host, options.port, options.role, options.user);
            return;
        }

        printUsage();
    }

    private static void runServerMode(CliOptions options) {
        String dbPath = options.dbPath != null ? options.dbPath : DEFAULT_SERVER_DB;
        ServerRuntime runtime;
        try {
            runtime = startServerRuntime(options.port, dbPath);
        } catch (Exception ex) {
            System.err.println("No se pudo iniciar el servidor TCP: " + ex.getMessage());
            System.exit(1);
            return;
        }

        Runtime.getRuntime().addShutdownHook(new Thread(runtime::stop, "servicedesk-shutdown"));
        printServerBanner(runtime.server(), dbPath);

        if (!options.nogui && !GraphicsEnvironment.isHeadless()) {
            configureLookAndFeel();
            SwingUtilities.invokeLater(() -> openServerConsoleWindow(runtime, dbPath));
        } else {
            CountDownLatch keepAlive = new CountDownLatch(1);
            Runtime.getRuntime().addShutdownHook(new Thread(keepAlive::countDown, "servicedesk-latch-release"));
            try {
                keepAlive.await();
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            } finally {
                runtime.stop();
            }
        }
    }

    private static void runDemoCliMode(int port, String dbPath) {
        try {
            ServerRuntime runtime = startServerRuntime(port, dbPath);
            Runtime.getRuntime().addShutdownHook(new Thread(runtime::stop, "servicedesk-demo-shutdown"));
            ServiceDeskTcpClient client = connectClient(DEFAULT_HOST, runtime.server().getPort());
            SwingUtilities.invokeLater(() -> openClientDashboard(
                    client,
                    DEFAULT_HOST,
                    runtime.server().getPort(),
                    UserRole.GLOBAL_VIEW,
                    "Usuario Demo",
                    () -> {
                        runtime.stop();
                        System.exit(0);
                    }
            ));
        } catch (Exception ex) {
            System.err.println("Error iniciando Modo Demo: " + ex.getMessage());
            if (!GraphicsEnvironment.isHeadless()) {
                SwingUtilities.invokeLater(() -> JOptionPane.showMessageDialog(
                        null,
                        "No se pudo iniciar el Modo Demo:\n" + ex.getMessage(),
                        "Error de inicio",
                        JOptionPane.ERROR_MESSAGE
                ));
            }
            System.exit(1);
        }
    }

    private static void runClientCliMode(String host, int port, UserRole role, String user) {
        try {
            ServiceDeskTcpClient client = connectClient(host, port);
            SwingUtilities.invokeLater(() -> openClientDashboard(
                    client,
                    host,
                    port,
                    role,
                    user,
                    () -> System.exit(0)
            ));
        } catch (Exception ex) {
            System.err.println("No se pudo conectar al servidor " + host + ":" + port + " -> " + ex.getMessage());
            if (!GraphicsEnvironment.isHeadless()) {
                SwingUtilities.invokeLater(() -> JOptionPane.showMessageDialog(
                        null,
                        "No se pudo conectar a " + host + ":" + port + "\n" + ex.getMessage(),
                        "Error de conexión TCP",
                        JOptionPane.ERROR_MESSAGE
                ));
            }
            System.exit(1);
        }
    }

    public static ServerRuntime startServerRuntime(int port, String dbPath) throws IOException {
        SqliteTicketRepository repository = new SqliteTicketRepository(dbPath);
        SlaBreachNotifier notifier = new SlaBreachNotifier();
        notifier.attach(new ConsoleLogObserver());
        notifier.attach(new EmailAlertObserver());

        TicketService service = new TicketService(
                repository,
                notifier,
                TicketService.buildDefaultEscalationChain()
        );
        ServiceDeskTcpServer server = new ServiceDeskTcpServer(port, service);
        notifier.attach(new TcpBroadcastObserver(server));

        SlaSchedulerWorker worker = new SlaSchedulerWorker(
                service,
                SLA_CHECK_INTERVAL_SECONDS,
                results -> server.broadcastEvent("TICKET_UPDATED", results)
        );

        server.start();
        worker.start();
        return new ServerRuntime(server, worker, notifier, service);
    }

    public static ServiceDeskTcpClient connectClient(String host, int port) throws IOException {
        ServiceDeskTcpClient client = new ServiceDeskTcpClient(host, port);
        client.connect();
        if (!client.ping()) {
            client.close();
            throw new IOException("El servidor no respondió al PING TCP en " + host + ":" + port);
        }
        return client;
    }

    public static void openClientDashboard(
            ServiceDeskTcpClient client,
            String host,
            int port,
            UserRole initialRole,
            String initialUser,
            Runnable onWindowClosed
    ) {
        DesktopTicketController controller = new DesktopTicketController(client, initialRole, initialUser);
        MainDashboardFrame frame = new MainDashboardFrame(controller, host, port, onWindowClosed);
        frame.setVisible(true);
    }

    public static void openServerConsoleWindow(ServerRuntime runtime, String dbPath) {
        ServerConsoleFrame frame = new ServerConsoleFrame(runtime, dbPath);
        frame.setVisible(true);
    }

    private static void configureLookAndFeel() {
        try {
            UIManager.put("Component.arc", 10);
            UIManager.put("Button.arc", 10);
            UIManager.put("TextComponent.arc", 8);
            UIManager.put("ScrollBar.width", 10);
            UIManager.put("Table.showHorizontalLines", true);
            UIManager.put("defaultFont", new Font("Segoe UI", Font.PLAIN, 13));
            if (!FlatLightLaf.setup()) {
                UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
            }
        } catch (Exception ignored) {
            try {
                UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
            } catch (Exception ignoredFallback) {
            }
        }
    }

    private static void printServerBanner(ServiceDeskTcpServer server, String dbPath) {
        List<String> ips = server.getLocalIpv4Addresses();
        System.out.println("============================================================");
        System.out.println(" OGTI SERVICE DESK - SERVIDOR TCP LAN");
        System.out.println(" Puerto TCP : " + server.getPort());
        System.out.println(" Base SQLite: " + dbPath);
        System.out.println(" IPs IPv4   : " + (ips.isEmpty() ? "127.0.0.1 (solo local)" : String.join(", ", ips)));
        System.out.println("============================================================");
    }

    private static void printUsage() {
        System.out.println("""
                Sistema de Mesa de Ayuda de TI (OGTI) - Service Desk TCP + Swing MVC

                Uso:
                  java -jar target\\servicedesk-1.0.0.jar [opción]

                Sin argumentos:
                  Abre el diálogo visual de selección de modo (Demo / Servidor LAN / Cliente LAN).

                Opciones:
                  --help                         Muestra esta ayuda y finaliza.
                  --demo                         Inicia servidor embebido (puerto 5050, servicedesk-demo.db) y dashboard local.
                  --server [opciones]            Inicia servidor TCP + SQLite + monitoreo SLA periódico.
                      --port <puerto>            Puerto TCP de escucha (default: 5050).
                      --db <ruta.db>             Archivo SQLite (default: servicedesk.db).
                      --nogui                    Ejecuta el servidor solo en consola sin ventana de estado.
                  --client [opciones]            Conecta directamente como cliente LAN al servidor TCP.
                      --host <ip/host>           IP o hostname del servidor (default: 127.0.0.1).
                      --port <puerto>            Puerto TCP del servidor (default: 5050).
                      --role <rol>               Rol inicial: REQUESTER | N1 | N2 | N3 | GLOBAL (default: N1).
                      --user <nombre>            Nombre de usuario o agente (default: "Agente N1").
                """);
    }

    /** Agrupa los recursos activos del servidor TCP y monitoreo SLA. */
    public record ServerRuntime(
            ServiceDeskTcpServer server,
            SlaSchedulerWorker worker,
            SlaBreachNotifier notifier,
            TicketService service
    ) {
        public void stop() {
            worker.stop();
            server.stop();
        }
    }

    /** Ventana de monitoreo visual del Servidor LAN OGTI (IPs locales, clientes y eventos SLA). */
    private static final class ServerConsoleFrame extends JFrame {
        private static final Color HEADER_BG = new Color(30, 41, 59);
        private static final Color HEADER_SUBTITLE = new Color(203, 213, 225);

        private final ServerRuntime runtime;
        private final JLabel clientsCountLabel = new JLabel("0");
        private final JTextArea logArea = new JTextArea();
        private final Timer refreshTimer;

        private ServerConsoleFrame(ServerRuntime runtime, String dbPath) {
            this.runtime = runtime;
            setTitle("Servidor LAN OGTI - Service Desk (Puerto " + runtime.server().getPort() + ")");
            setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
            setSize(880, 580);
            setMinimumSize(new Dimension(740, 480));
            setLocationRelativeTo(null);

            JPanel root = new JPanel(new BorderLayout());
            root.setBackground(UiTheme.BG_CANVAS);
            setContentPane(root);

            List<String> ips = runtime.server().getLocalIpv4Addresses();
            String ipsText = ips.isEmpty() ? "127.0.0.1 (solo interfaz local)" : String.join(" | ", ips);

            root.add(buildHeader(runtime.server().getPort()), BorderLayout.NORTH);

            JPanel body = new JPanel(new BorderLayout(0, 12));
            body.setOpaque(false);
            body.setBorder(new EmptyBorder(14, 16, 10, 16));

            JPanel summaryGrid = new JPanel(new GridLayout(2, 2, 12, 10));
            summaryGrid.setOpaque(false);
            summaryGrid.add(buildSummaryCard("IPs IPv4 EN RED LAN", new JLabel(ipsText), UiTheme.COLOR_INFO));
            summaryGrid.add(buildSummaryCard(
                    "PUERTO TCP ACTIVO",
                    new JLabel(String.valueOf(runtime.server().getPort())),
                    new Color(15, 118, 110)
            ));
            summaryGrid.add(buildSummaryCard("BASE DE DATOS SQLITE", new JLabel(dbPath), UiTheme.TEXT_MUTED));
            clientsCountLabel.setText(String.valueOf(runtime.server().getConnectedClientCount()));
            summaryGrid.add(buildSummaryCard("CLIENTES SWING CONECTADOS", clientsCountLabel, UiTheme.COLOR_SUCCESS));

            RoundedCardPanel consoleCard = buildConsoleCard();

            body.add(summaryGrid, BorderLayout.NORTH);
            body.add(consoleCard, BorderLayout.CENTER);
            root.add(body, BorderLayout.CENTER);

            root.add(buildFooter(), BorderLayout.SOUTH);

            appendLog("[SERVER] Servidor TCP escuchando en puerto " + runtime.server().getPort()
                    + " | IPs LAN: " + ipsText);

            runtime.server().setOnLogListener(msg -> SwingUtilities.invokeLater(() -> appendLog("[TCP] " + msg)));
            runtime.notifier().attach(event -> SwingUtilities.invokeLater(() -> appendSlaEvent(event)));

            this.refreshTimer = new Timer(1000, e ->
                    clientsCountLabel.setText(String.valueOf(runtime.server().getConnectedClientCount())));
            this.refreshTimer.start();

            addWindowListener(new WindowAdapter() {
                @Override
                public void windowClosed(WindowEvent e) {
                    refreshTimer.stop();
                    runtime.stop();
                    System.exit(0);
                }
            });
        }

        private JPanel buildHeader(int port) {
            JPanel header = new JPanel(new BorderLayout(12, 0));
            header.setBackground(HEADER_BG);
            header.setBorder(new EmptyBorder(14, 18, 14, 18));

            JPanel titleBox = new JPanel(new BorderLayout(0, 2));
            titleBox.setOpaque(false);
            JLabel title = new JLabel("Servidor TCP Central — Service Desk OGTI");
            title.setFont(UiTheme.fontTitle());
            title.setForeground(Color.WHITE);

            JLabel subtitle = new JLabel("Monitoreo de conexiones TCP (NDJSON), persistencia SQLite y alertas SLA en vivo");
            subtitle.setFont(UiTheme.fontSubtitle());
            subtitle.setForeground(HEADER_SUBTITLE);

            titleBox.add(title, BorderLayout.NORTH);
            titleBox.add(subtitle, BorderLayout.SOUTH);

            BadgeLabel statusPill = new BadgeLabel(
                    "● ESCUCHANDO :" + port,
                    UiTheme.COLOR_SUCCESS_BG,
                    UiTheme.COLOR_SUCCESS
            );
            statusPill.setFont(UiTheme.fontBold(12f));
            statusPill.setBorder(new EmptyBorder(5, 12, 5, 12));

            JPanel rightWrapper = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 4));
            rightWrapper.setOpaque(false);
            rightWrapper.add(statusPill);

            header.add(titleBox, BorderLayout.WEST);
            header.add(rightWrapper, BorderLayout.EAST);
            return header;
        }

        private RoundedCardPanel buildSummaryCard(String label, JLabel valueLabel, Color accentColor) {
            RoundedCardPanel card = new RoundedCardPanel(new BorderLayout(0, 4));
            JLabel header = new JLabel(label);
            header.setFont(UiTheme.fontBold(11f));
            header.setForeground(accentColor);

            valueLabel.setFont(UiTheme.fontBold(15f));
            valueLabel.setForeground(UiTheme.TEXT_PRIMARY);
            valueLabel.setToolTipText(valueLabel.getText());

            card.add(header, BorderLayout.NORTH);
            card.add(valueLabel, BorderLayout.CENTER);
            return card;
        }

        private RoundedCardPanel buildConsoleCard() {
            RoundedCardPanel card = new RoundedCardPanel(new BorderLayout(0, 8));

            JPanel cardHeader = new JPanel(new BorderLayout());
            cardHeader.setOpaque(false);
            JLabel title = new JLabel("Log en Vivo de Conexiones TCP y Eventos SLA");
            title.setFont(UiTheme.fontSection());
            title.setForeground(UiTheme.TEXT_PRIMARY);

            JButton clearButton = new JButton("Limpiar consola");
            UiTheme.styleSecondaryButton(clearButton);
            clearButton.addActionListener(e -> logArea.setText(""));

            cardHeader.add(title, BorderLayout.WEST);
            cardHeader.add(clearButton, BorderLayout.EAST);

            logArea.setEditable(false);
            logArea.setFont(UiTheme.fontMono(12f));
            logArea.setBackground(UiTheme.CONSOLE_BG);
            logArea.setForeground(UiTheme.CONSOLE_FG);
            logArea.setCaretColor(UiTheme.CONSOLE_FG);
            logArea.setBorder(new EmptyBorder(10, 12, 10, 12));

            JScrollPane logScroll = new JScrollPane(logArea);
            logScroll.setBorder(BorderFactory.createLineBorder(UiTheme.CONSOLE_BG, 1, true));
            logScroll.getViewport().setBackground(UiTheme.CONSOLE_BG);

            card.add(cardHeader, BorderLayout.NORTH);
            card.add(logScroll, BorderLayout.CENTER);
            return card;
        }

        private JPanel buildFooter() {
            JPanel bottomActions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 16, 10));
            bottomActions.setBackground(UiTheme.BG_CARD);
            bottomActions.setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, UiTheme.BORDER_SUBTLE));

            JButton stopButton = new JButton("Detener Servidor y Salir");
            UiTheme.styleDangerButton(stopButton);
            stopButton.addActionListener(e -> dispose());
            bottomActions.add(stopButton);
            return bottomActions;
        }

        private void appendSlaEvent(SlaBreachEvent event) {
            String tag = event.alertType() == SlaAlertType.BREACHED ? "SLA_BREACHED" : "SLA_NEAR_BREACH";
            appendLog(String.format("[%s] %s (%s | %s) - %s",
                    tag, event.ticketCode(), event.priority(), event.currentLevel(), event.reason()));
        }

        private void appendLog(String line) {
            logArea.append("[" + SHORT_TIME_FMT.format(Instant.now()) + "] " + line + "\n");
            logArea.setCaretPosition(logArea.getDocument().getLength());
        }
    }

    private static final class CliOptions {
        boolean help;
        boolean serverMode;
        boolean clientMode;
        boolean demoMode;
        boolean nogui;
        String host = DEFAULT_HOST;
        int port = DEFAULT_PORT;
        String dbPath;
        UserRole role = UserRole.SUPPORT_N1;
        String user = "Agente N1";

        static CliOptions parse(String[] args) {
            CliOptions opts = new CliOptions();
            for (int i = 0; i < args.length; i++) {
                String arg = args[i];
                switch (arg) {
                    case "--help", "-h" -> opts.help = true;
                    case "--server" -> opts.serverMode = true;
                    case "--client" -> opts.clientMode = true;
                    case "--demo" -> opts.demoMode = true;
                    case "--nogui" -> opts.nogui = true;
                    case "--port" -> opts.port = parsePort(requireValue(args, ++i, "--port"));
                    case "--db" -> opts.dbPath = requireValue(args, ++i, "--db");
                    case "--host" -> opts.host = requireValue(args, ++i, "--host");
                    case "--role" -> opts.role = UserRole.fromCli(requireValue(args, ++i, "--role"));
                    case "--user" -> opts.user = requireValue(args, ++i, "--user");
                    default -> throw new IllegalArgumentException("Argumento desconocido: " + arg);
                }
            }
            return opts;
        }

        private static String requireValue(String[] args, int index, String flag) {
            if (index >= args.length) {
                throw new IllegalArgumentException("Falta valor para " + flag);
            }
            return args[index];
        }

        private static int parsePort(String raw) {
            try {
                int p = Integer.parseInt(raw);
                if (p <= 0 || p > 65535) {
                    throw new IllegalArgumentException("Puerto fuera de rango (1-65535): " + raw);
                }
                return p;
            } catch (NumberFormatException ex) {
                throw new IllegalArgumentException("Puerto inválido: " + raw);
            }
        }
    }
}
