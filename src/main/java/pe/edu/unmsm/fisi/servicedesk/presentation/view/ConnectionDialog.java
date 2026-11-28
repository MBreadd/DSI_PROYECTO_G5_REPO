package pe.edu.unmsm.fisi.servicedesk.presentation.view;

import pe.edu.unmsm.fisi.servicedesk.infrastructure.network.ServiceDeskTcpClient;
import pe.edu.unmsm.fisi.servicedesk.presentation.ServiceDeskApplication;
import pe.edu.unmsm.fisi.servicedesk.presentation.ServiceDeskApplication.ServerRuntime;
import pe.edu.unmsm.fisi.servicedesk.presentation.controller.DesktopTicketController.UserRole;
import pe.edu.unmsm.fisi.servicedesk.presentation.view.components.RoundedCardPanel;
import pe.edu.unmsm.fisi.servicedesk.presentation.view.components.UiTheme;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JTabbedPane;
import javax.swing.JTextField;
import javax.swing.SwingWorker;
import javax.swing.WindowConstants;
import javax.swing.border.EmptyBorder;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;

/**
 * Diálogo modal inicial para seleccionar el modo de ejecución:
 * Modo Demo (1 PC), Servidor LAN (PC Central OGTI) o Cliente LAN (Equipo TI).
 */
public class ConnectionDialog extends JDialog {

    private static final Color HEADER_BG = new Color(30, 41, 59); // #1E293B
    private static final Color HEADER_SUBTITLE = new Color(203, 213, 225);

    private final JTabbedPane modeTabs = new JTabbedPane();
    private final JLabel statusLabel = new JLabel("Seleccione un modo de inicio para continuar.");

    // Modo Demo
    private final JComboBox<UserRole> demoRoleCombo = new JComboBox<>(UserRole.values());
    private final JLabel demoRoleNoteLabel = new JLabel();
    private final JTextField demoUserField = new JTextField("Usuario Demo", 18);
    private final JButton startDemoButton = new JButton("Iniciar Modo Demo (Puerto 5050)");

    // Servidor LAN
    private final JTextField serverPortField = new JTextField(String.valueOf(ServiceDeskApplication.DEFAULT_PORT), 10);
    private final JTextField serverDbField = new JTextField(ServiceDeskApplication.DEFAULT_SERVER_DB, 22);
    private final JButton startServerButton = new JButton("Iniciar Servidor LAN");

    // Cliente LAN
    private final JTextField clientHostField = new JTextField(ServiceDeskApplication.DEFAULT_HOST, 18);
    private final JTextField clientPortField = new JTextField(String.valueOf(ServiceDeskApplication.DEFAULT_PORT), 10);
    private final JTextField clientUserField = new JTextField("Agente N1", 18);
    private final JComboBox<UserRole> clientRoleCombo = new JComboBox<>(UserRole.values());
    private final JLabel clientRoleNoteLabel = new JLabel();
    private final JButton connectClientButton = new JButton("Conectar a Servidor LAN");

    private final JButton cancelButton = new JButton("Salir");
    private boolean launched = false;

    public ConnectionDialog(JFrame owner) {
        super(owner, "Mesa de Ayuda de TI (OGTI) - Modo de Conexión", ModalityType.APPLICATION_MODAL);
        setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        setSize(650, 500);
        setResizable(false);
        setLocationRelativeTo(owner);

        demoRoleCombo.setSelectedItem(UserRole.GLOBAL_VIEW);
        clientRoleCombo.setSelectedItem(UserRole.SUPPORT_N1);

        styleComponents();
        buildLayout();
        wireEvents();
        updateRoleNote(demoRoleCombo, demoRoleNoteLabel);
        updateRoleNote(clientRoleCombo, clientRoleNoteLabel);

        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosed(WindowEvent e) {
                if (!launched && owner == null) {
                    System.exit(0);
                }
            }
        });
    }

    private void styleComponents() {
        modeTabs.setFont(UiTheme.fontBold(12.5f));
        statusLabel.setFont(UiTheme.fontBody());
        statusLabel.setForeground(UiTheme.TEXT_MUTED);

        demoRoleCombo.setFont(UiTheme.fontBody());
        demoUserField.setFont(UiTheme.fontBody());
        UiTheme.stylePrimaryButton(startDemoButton, UiTheme.COLOR_INFO);

        serverPortField.setFont(UiTheme.fontBody());
        serverDbField.setFont(UiTheme.fontBody());
        UiTheme.stylePrimaryButton(startServerButton, new Color(15, 118, 110));

        clientHostField.setFont(UiTheme.fontBody());
        clientPortField.setFont(UiTheme.fontBody());
        clientUserField.setFont(UiTheme.fontBody());
        clientRoleCombo.setFont(UiTheme.fontBody());
        UiTheme.stylePrimaryButton(connectClientButton, UiTheme.COLOR_INFO);

        UiTheme.styleSecondaryButton(cancelButton);
    }

    private void buildLayout() {
        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(UiTheme.BG_CANVAS);
        setContentPane(root);

        root.add(buildHeaderBanner(), BorderLayout.NORTH);

        JPanel centerWrapper = new JPanel(new BorderLayout(0, 10));
        centerWrapper.setOpaque(false);
        centerWrapper.setBorder(new EmptyBorder(14, 16, 10, 16));

        modeTabs.addTab("1. Modo Demo (1 PC)", buildDemoPanel());
        modeTabs.addTab("2. Servidor LAN (PC Central OGTI)", buildServerPanel());
        modeTabs.addTab("3. Cliente LAN (Equipo TI)", buildClientPanel());
        centerWrapper.add(modeTabs, BorderLayout.CENTER);

        root.add(centerWrapper, BorderLayout.CENTER);
        root.add(buildFooter(), BorderLayout.SOUTH);
    }

    private JPanel buildHeaderBanner() {
        JPanel header = new JPanel(new BorderLayout(4, 4));
        header.setBackground(HEADER_BG);
        header.setBorder(new EmptyBorder(16, 20, 16, 20));

        JLabel title = new JLabel("Sistema de Mesa de Ayuda de TI — OGTI");
        title.setFont(UiTheme.fontTitle());
        title.setForeground(Color.WHITE);

        JLabel subtitle = new JLabel("Arquitectura Cliente-Servidor TCP (NDJSON) + Swing MVC + SQLite · UNMSM FISI");
        subtitle.setFont(UiTheme.fontSubtitle());
        subtitle.setForeground(HEADER_SUBTITLE);

        header.add(title, BorderLayout.NORTH);
        header.add(subtitle, BorderLayout.SOUTH);
        return header;
    }

    private JPanel buildFooter() {
        JPanel footer = new JPanel(new BorderLayout(10, 0));
        footer.setBackground(UiTheme.BG_CARD);
        footer.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, UiTheme.BORDER_SUBTLE),
                new EmptyBorder(10, 16, 10, 16)
        ));
        footer.add(statusLabel, BorderLayout.CENTER);

        JPanel rightBtns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        rightBtns.setOpaque(false);
        rightBtns.add(cancelButton);
        footer.add(rightBtns, BorderLayout.EAST);
        return footer;
    }

    private JPanel buildDemoPanel() {
        JPanel container = new JPanel(new BorderLayout(0, 10));
        container.setBackground(UiTheme.BG_CANVAS);
        container.setBorder(new EmptyBorder(12, 4, 4, 4));

        RoundedCardPanel infoCard = createInfoCard(
                "Modo Demo / Pruebas Rápidas (1 PC)",
                "Levanta un servidor TCP embebido en 127.0.0.1:5050 con SQLite local (servicedesk-demo.db) "
                        + "y monitoreo SLA cada 2 segundos. Ideal para validar el flujo multi-rol en un solo equipo."
        );

        RoundedCardPanel formCard = new RoundedCardPanel(new GridBagLayout());
        GridBagConstraints gbc = baseGbc();
        addFormRow(formCard, gbc, 0, "Rol inicial:", demoRoleCombo);
        addNoteRow(formCard, gbc, 1, demoRoleNoteLabel);
        addFormRow(formCard, gbc, 2, "Usuario / Agente:", demoUserField);

        JPanel actionRow = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        actionRow.setOpaque(false);
        actionRow.add(startDemoButton);

        container.add(infoCard, BorderLayout.NORTH);
        container.add(formCard, BorderLayout.CENTER);
        container.add(actionRow, BorderLayout.SOUTH);
        return container;
    }

    private JPanel buildServerPanel() {
        JPanel container = new JPanel(new BorderLayout(0, 10));
        container.setBackground(UiTheme.BG_CANVAS);
        container.setBorder(new EmptyBorder(12, 4, 4, 4));

        RoundedCardPanel infoCard = createInfoCard(
                "Servidor LAN (PC Central OGTI)",
                "Expone el Service Desk por Sockets TCP en todas las interfaces IPv4 de la red local. "
                        + "Abre la consola visual mostrando IPs disponibles, clientes conectados y eventos SLA en vivo."
        );

        RoundedCardPanel formCard = new RoundedCardPanel(new GridBagLayout());
        GridBagConstraints gbc = baseGbc();
        addFormRow(formCard, gbc, 0, "Puerto TCP:", serverPortField);
        addFormRow(formCard, gbc, 1, "Ruta Base SQLite:", serverDbField);

        JPanel actionRow = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        actionRow.setOpaque(false);
        actionRow.add(startServerButton);

        container.add(infoCard, BorderLayout.NORTH);
        container.add(formCard, BorderLayout.CENTER);
        container.add(actionRow, BorderLayout.SOUTH);
        return container;
    }

    private JPanel buildClientPanel() {
        JPanel container = new JPanel(new BorderLayout(0, 10));
        container.setBackground(UiTheme.BG_CANVAS);
        container.setBorder(new EmptyBorder(12, 4, 4, 4));

        RoundedCardPanel infoCard = createInfoCard(
                "Cliente LAN (Equipo TI / Trabajador)",
                "Conecta este equipo mediante Sockets TCP a la PC Central OGTI para registrar o atender "
                        + "incidencias y recibir alertas SLA push en tiempo real."
        );

        RoundedCardPanel formCard = new RoundedCardPanel(new GridBagLayout());
        GridBagConstraints gbc = baseGbc();
        addFormRow(formCard, gbc, 0, "IP Servidor:", clientHostField);
        addFormRow(formCard, gbc, 1, "Puerto TCP:", clientPortField);
        addFormRow(formCard, gbc, 2, "Nombre Agente / Usuario:", clientUserField);
        addFormRow(formCard, gbc, 3, "Rol inicial:", clientRoleCombo);
        addNoteRow(formCard, gbc, 4, clientRoleNoteLabel);

        JPanel actionRow = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        actionRow.setOpaque(false);
        actionRow.add(connectClientButton);

        container.add(infoCard, BorderLayout.NORTH);
        container.add(formCard, BorderLayout.CENTER);
        container.add(actionRow, BorderLayout.SOUTH);
        return container;
    }

    private void wireEvents() {
        cancelButton.addActionListener(e -> dispose());
        startDemoButton.addActionListener(e -> onLaunchDemo());
        startServerButton.addActionListener(e -> onLaunchServer());
        connectClientButton.addActionListener(e -> onLaunchClient());

        demoRoleCombo.addActionListener(e -> updateRoleNote(demoRoleCombo, demoRoleNoteLabel));
        clientRoleCombo.addActionListener(e -> updateRoleNote(clientRoleCombo, clientRoleNoteLabel));
    }

    private void updateRoleNote(JComboBox<UserRole> combo, JLabel noteLabel) {
        UserRole role = (UserRole) combo.getSelectedItem();
        String note = switch (role) {
            case REQUESTER -> "Abrirá el Portal del Trabajador: reporte guiado de fallas, mis solicitudes y cierre.";
            case SUPPORT_N1 -> "Abrirá la Consola de Misiones N1: triaje inicial, atención básica y escalamiento a N2.";
            case SUPPORT_N2 -> "Abrirá la Consola de Misiones N2: diagnóstico de campo/redes e infraestructura y escalamiento a N3.";
            case SUPPORT_N3 -> "Abrirá la Consola de Misiones N3: casos críticos de último nivel (DBA, core, seguridad).";
            case GLOBAL_VIEW -> "Abrirá el Centro de Control Global OGTI: KPIs SLA, vista N1/N2/N3 y monitor Observer.";
            case null -> "";
        };
        noteLabel.setText("<html><body style='width:310px'>" + note + "</body></html>");
        noteLabel.setFont(UiTheme.fontSmall());
        noteLabel.setForeground(role != null ? UiTheme.rolePrimary(role) : UiTheme.TEXT_MUTED);
    }

    private void onLaunchDemo() {
        UserRole role = (UserRole) demoRoleCombo.getSelectedItem();
        String user = demoUserField.getText();
        runTransition("Iniciando servidor embebido y dashboard demo...", () -> {
            ServerRuntime runtime = ServiceDeskApplication.startServerRuntime(
                    ServiceDeskApplication.DEFAULT_PORT,
                    ServiceDeskApplication.DEFAULT_DEMO_DB
            );
            try {
                ServiceDeskTcpClient client = ServiceDeskApplication.connectClient(
                        ServiceDeskApplication.DEFAULT_HOST,
                        runtime.server().getPort()
                );
                return new DemoSession(runtime, client);
            } catch (Exception ex) {
                runtime.stop();
                throw ex;
            }
        }, session -> {
            launched = true;
            dispose();
            ServiceDeskApplication.openClientDashboard(
                    session.client(),
                    ServiceDeskApplication.DEFAULT_HOST,
                    session.runtime().server().getPort(),
                    role,
                    user,
                    () -> {
                        session.runtime().stop();
                        System.exit(0);
                    }
            );
        });
    }

    private void onLaunchServer() {
        int port;
        try {
            port = parsePort(serverPortField.getText());
        } catch (IllegalArgumentException ex) {
            JOptionPane.showMessageDialog(this, ex.getMessage(), "Validación", JOptionPane.WARNING_MESSAGE);
            return;
        }
        String dbPath = serverDbField.getText() != null && !serverDbField.getText().isBlank()
                ? serverDbField.getText().trim()
                : ServiceDeskApplication.DEFAULT_SERVER_DB;

        runTransition("Iniciando Servidor TCP LAN en puerto " + port + "...", () ->
                ServiceDeskApplication.startServerRuntime(port, dbPath), runtime -> {
            launched = true;
            dispose();
            ServiceDeskApplication.openServerConsoleWindow(runtime, dbPath);
        });
    }

    private void onLaunchClient() {
        String host = clientHostField.getText() != null ? clientHostField.getText().trim() : "";
        if (host.isBlank()) {
            JOptionPane.showMessageDialog(this, "Ingrese la IP o hostname del servidor.", "Validación", JOptionPane.WARNING_MESSAGE);
            return;
        }
        int port;
        try {
            port = parsePort(clientPortField.getText());
        } catch (IllegalArgumentException ex) {
            JOptionPane.showMessageDialog(this, ex.getMessage(), "Validación", JOptionPane.WARNING_MESSAGE);
            return;
        }
        UserRole role = (UserRole) clientRoleCombo.getSelectedItem();
        String user = clientUserField.getText();

        runTransition("Conectando a " + host + ":" + port + "...", () ->
                ServiceDeskApplication.connectClient(host, port), client -> {
            launched = true;
            dispose();
            ServiceDeskApplication.openClientDashboard(
                    client,
                    host,
                    port,
                    role,
                    user,
                    () -> System.exit(0)
            );
        });
    }

    private <T> void runTransition(String statusMessage, Callable<T> task, Consumer<T> onSuccess) {
        setControlsEnabled(false);
        statusLabel.setForeground(UiTheme.COLOR_INFO);
        statusLabel.setText(statusMessage);
        SwingWorker<T, Void> worker = new SwingWorker<>() {
            @Override
            protected T doInBackground() throws Exception {
                return task.call();
            }

            @Override
            protected void done() {
                try {
                    T result = get();
                    onSuccess.accept(result);
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    setControlsEnabled(true);
                    statusLabel.setForeground(UiTheme.TEXT_MUTED);
                    statusLabel.setText("Operación cancelada.");
                } catch (ExecutionException ex) {
                    setControlsEnabled(true);
                    Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
                    String msg = cause.getMessage() != null ? cause.getMessage() : cause.toString();
                    statusLabel.setForeground(UiTheme.COLOR_DANGER);
                    statusLabel.setText("Error: " + msg);
                    JOptionPane.showMessageDialog(ConnectionDialog.this, msg, "Error de inicio", JOptionPane.ERROR_MESSAGE);
                }
            }
        };
        worker.execute();
    }

    private void setControlsEnabled(boolean enabled) {
        modeTabs.setEnabled(enabled);
        startDemoButton.setEnabled(enabled);
        startServerButton.setEnabled(enabled);
        connectClientButton.setEnabled(enabled);
        cancelButton.setEnabled(enabled);
    }

    private static int parsePort(String raw) {
        try {
            int p = Integer.parseInt(raw != null ? raw.trim() : "");
            if (p <= 0 || p > 65535) {
                throw new IllegalArgumentException("El puerto debe estar entre 1 y 65535.");
            }
            return p;
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("Puerto TCP inválido: " + raw);
        }
    }

    private static RoundedCardPanel createInfoCard(String heading, String body) {
        RoundedCardPanel card = new RoundedCardPanel(new BorderLayout(0, 4), 12, UiTheme.BG_SUBTLE, UiTheme.BORDER_SUBTLE);
        JLabel title = new JLabel(heading);
        title.setFont(UiTheme.fontBold(13f));
        title.setForeground(UiTheme.TEXT_PRIMARY);

        JLabel text = new JLabel("<html><body style='width:520px'>" + body + "</body></html>");
        text.setFont(UiTheme.fontSubtitle());
        text.setForeground(UiTheme.TEXT_MUTED);

        card.add(title, BorderLayout.NORTH);
        card.add(text, BorderLayout.CENTER);
        return card;
    }

    private static GridBagConstraints baseGbc() {
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(5, 6, 5, 6);
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.anchor = GridBagConstraints.WEST;
        return gbc;
    }

    private static void addFormRow(JPanel panel, GridBagConstraints gbc, int row, String labelText, Component comp) {
        gbc.gridy = row;
        gbc.gridx = 0;
        gbc.weightx = 0.34;
        JLabel label = new JLabel(labelText);
        label.setFont(UiTheme.fontBold(12.5f));
        label.setForeground(UiTheme.TEXT_PRIMARY);
        panel.add(label, gbc);

        gbc.gridx = 1;
        gbc.weightx = 0.66;
        panel.add(comp, gbc);
    }

    private static void addNoteRow(JPanel panel, GridBagConstraints gbc, int row, JLabel noteLabel) {
        gbc.gridy = row;
        gbc.gridx = 1;
        gbc.weightx = 0.66;
        gbc.insets = new Insets(0, 6, 6, 6);
        noteLabel.setPreferredSize(new Dimension(320, 32));
        panel.add(noteLabel, gbc);
        gbc.insets = new Insets(5, 6, 5, 6);
    }

    private record DemoSession(ServerRuntime runtime, ServiceDeskTcpClient client) {
    }
}
