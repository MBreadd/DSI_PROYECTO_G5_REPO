package pe.edu.unmsm.fisi.servicedesk.presentation.view;

import pe.edu.unmsm.fisi.servicedesk.application.dto.TicketDTO;
import pe.edu.unmsm.fisi.servicedesk.domain.chain.EscalationResult;
import pe.edu.unmsm.fisi.servicedesk.domain.observer.SlaAlertType;
import pe.edu.unmsm.fisi.servicedesk.domain.observer.SlaBreachEvent;
import pe.edu.unmsm.fisi.servicedesk.presentation.controller.DesktopTicketController;
import pe.edu.unmsm.fisi.servicedesk.presentation.controller.DesktopTicketController.UserRole;
import pe.edu.unmsm.fisi.servicedesk.presentation.view.components.BadgeLabel;
import pe.edu.unmsm.fisi.servicedesk.presentation.view.components.UiTheme;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.Timer;
import javax.swing.WindowConstants;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * Shell principal Swing MVC del Service Desk de TI (OGTI).
 * Aloja las 3 vistas especializadas por rol mediante {@link CardLayout}:
 * Portal del Solicitante, Consola de Misiones de Soporte (N1/N2/N3) y Centro de Control Global.
 */
public class MainDashboardFrame extends JFrame implements DesktopTicketController.ViewListener {

    private static final String CARD_REQUESTER = "REQUESTER";
    private static final String CARD_SUPPORT = "SUPPORT";
    private static final String CARD_GLOBAL = "GLOBAL";

    private final DesktopTicketController controller;
    private final String endpointLabel;

    // Cabecera moderna con acento dinámico
    private final JPanel accentStrip = new JPanel();
    private final BadgeLabel roleIdentityBadge = new BadgeLabel("", UiTheme.rolePrimary(UserRole.GLOBAL_VIEW), Color.WHITE);
    private final BadgeLabel connectionBadge = new BadgeLabel("", UiTheme.COLOR_SUCCESS_BG, UiTheme.COLOR_SUCCESS);
    private final JLabel roleTitleLabel = new JLabel();
    private final JComboBox<UserRole> roleCombo = new JComboBox<>(UserRole.values());
    private final JTextField userField = new JTextField(13);
    private final JButton refreshButton = new JButton("Refrescar");

    // Workspaces especializados por rol
    private final CardLayout workspaceCardLayout = new CardLayout();
    private final JPanel workspaceContainer = new JPanel(workspaceCardLayout);
    private final RequesterWorkspacePanel requesterPanel;
    private final SupportWorkspacePanel supportPanel;
    private final SupervisorWorkspacePanel supervisorPanel;

    // Barra de estado
    private final JLabel statusBarLabel = new JLabel("Listo");
    private final JLabel roleSummaryLabel = new JLabel();

    private final Timer slaTickTimer;
    private String activeCard = CARD_GLOBAL;

    public MainDashboardFrame(DesktopTicketController controller, String host, int port) {
        this(controller, host, port, null);
    }

    public MainDashboardFrame(
            DesktopTicketController controller,
            String host,
            int port,
            Runnable onWindowClosedCallback
    ) {
        this.controller = Objects.requireNonNull(controller, "controller requerido");
        this.endpointLabel = host + ":" + port;

        this.requesterPanel = new RequesterWorkspacePanel(controller);
        this.supportPanel = new SupportWorkspacePanel(controller, this);
        this.supervisorPanel = new SupervisorWorkspacePanel(controller, this);

        setTitle("Mesa de Ayuda TI (OGTI) - Service Desk [" + endpointLabel + "]");
        setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        setMinimumSize(new Dimension(1260, 780));
        setSize(1360, 860);
        setLocationRelativeTo(null);

        initComponents();
        layoutComponents();
        wireEvents();

        this.controller.setViewListener(this);
        this.slaTickTimer = new Timer(1000, e -> tickActiveWorkspace());
        this.slaTickTimer.start();

        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosed(WindowEvent e) {
                slaTickTimer.stop();
                controller.closeConnection();
                if (onWindowClosedCallback != null) {
                    onWindowClosedCallback.run();
                }
            }
        });

        updateConnectionBadge(controller.isConnected());
        switchWorkspaceForRole(controller.getActiveRole(), false);
        this.controller.refreshTickets();
    }

    private void initComponents() {
        roleIdentityBadge.setFont(UiTheme.fontBold(12.5f));
        roleIdentityBadge.setBorder(new EmptyBorder(6, 13, 6, 13));

        connectionBadge.setFont(UiTheme.fontBold(11.5f));
        connectionBadge.setBorder(new EmptyBorder(5, 11, 5, 11));

        roleTitleLabel.setFont(UiTheme.fontSubtitle());
        roleTitleLabel.setForeground(UiTheme.TEXT_MUTED);

        roleCombo.setSelectedItem(controller.getActiveRole());
        roleCombo.setFont(UiTheme.fontBody());

        userField.setText(controller.getActiveUser());
        userField.setFont(UiTheme.fontBody());

        UiTheme.styleSecondaryButton(refreshButton);

        statusBarLabel.setFont(UiTheme.fontBody());
        statusBarLabel.setForeground(UiTheme.TEXT_PRIMARY);
        roleSummaryLabel.setFont(UiTheme.fontSmall());
        roleSummaryLabel.setForeground(UiTheme.TEXT_MUTED);
    }

    private void layoutComponents() {
        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(UiTheme.BG_CANVAS);
        setContentPane(root);

        root.add(buildHeaderPanel(), BorderLayout.NORTH);

        workspaceContainer.setOpaque(false);
        workspaceContainer.add(requesterPanel, CARD_REQUESTER);
        workspaceContainer.add(supportPanel, CARD_SUPPORT);
        workspaceContainer.add(supervisorPanel, CARD_GLOBAL);
        root.add(workspaceContainer, BorderLayout.CENTER);

        root.add(buildStatusBar(), BorderLayout.SOUTH);
    }

    private JPanel buildHeaderPanel() {
        JPanel wrapper = new JPanel(new BorderLayout());
        wrapper.setBackground(UiTheme.BG_CARD);
        wrapper.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, UiTheme.BORDER_SUBTLE));

        accentStrip.setPreferredSize(new Dimension(0, 4));
        wrapper.add(accentStrip, BorderLayout.NORTH);

        JPanel content = new JPanel(new BorderLayout(16, 6));
        content.setOpaque(false);
        content.setBorder(new EmptyBorder(10, 16, 10, 16));

        JPanel leftHeader = new JPanel(new BorderLayout(0, 4));
        leftHeader.setOpaque(false);

        JPanel badgesRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        badgesRow.setOpaque(false);
        badgesRow.add(roleIdentityBadge);
        badgesRow.add(connectionBadge);

        leftHeader.add(badgesRow, BorderLayout.NORTH);
        leftHeader.add(roleTitleLabel, BorderLayout.SOUTH);

        JPanel rightHeader = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 4));
        rightHeader.setOpaque(false);

        JLabel roleLabel = new JLabel("Cambiar vista (Demo):");
        roleLabel.setFont(UiTheme.fontBold(12f));
        roleLabel.setForeground(UiTheme.TEXT_MUTED);

        JLabel operatorLabel = new JLabel("Operador:");
        operatorLabel.setFont(UiTheme.fontBold(12f));
        operatorLabel.setForeground(UiTheme.TEXT_MUTED);

        rightHeader.add(roleLabel);
        rightHeader.add(roleCombo);
        rightHeader.add(Box.createHorizontalStrut(4));
        rightHeader.add(operatorLabel);
        rightHeader.add(userField);
        rightHeader.add(Box.createHorizontalStrut(4));
        rightHeader.add(refreshButton);

        content.add(leftHeader, BorderLayout.WEST);
        content.add(rightHeader, BorderLayout.EAST);
        wrapper.add(content, BorderLayout.CENTER);
        return wrapper;
    }

    private JPanel buildStatusBar() {
        JPanel bar = new JPanel();
        bar.setLayout(new BoxLayout(bar, BoxLayout.X_AXIS));
        bar.setBackground(UiTheme.BG_CARD);
        bar.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, UiTheme.BORDER_SUBTLE),
                new EmptyBorder(7, 16, 7, 16)
        ));
        bar.add(statusBarLabel);
        bar.add(Box.createHorizontalGlue());
        bar.add(roleSummaryLabel);
        return bar;
    }

    private void wireEvents() {
        roleCombo.addActionListener(e -> {
            UserRole selectedRole = (UserRole) roleCombo.getSelectedItem();
            if (selectedRole != null) {
                switchWorkspaceForRole(selectedRole, true);
            }
        });

        userField.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                syncUser();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                syncUser();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                syncUser();
            }

            private void syncUser() {
                controller.setActiveUser(userField.getText());
            }
        });

        refreshButton.addActionListener(e -> controller.refreshTickets());
    }

    private void switchWorkspaceForRole(UserRole role, boolean syncController) {
        if (role == null) {
            return;
        }
        updateHeaderAccent(role);
        String nextCard = switch (role) {
            case REQUESTER -> CARD_REQUESTER;
            case SUPPORT_N1, SUPPORT_N2, SUPPORT_N3 -> {
                supportPanel.applyRoleProfile(role);
                yield CARD_SUPPORT;
            }
            case GLOBAL_VIEW -> CARD_GLOBAL;
        };
        this.activeCard = nextCard;
        workspaceCardLayout.show(workspaceContainer, nextCard);

        if (syncController) {
            boolean roleChanged = controller.getActiveRole() != role;
            controller.setActiveRole(role);
            if (!roleChanged) {
                syncVisibleTicketsToWorkspaces(controller.getVisibleTickets(), controller.getAllTickets());
            }
        } else {
            syncVisibleTicketsToWorkspaces(controller.getVisibleTickets(), controller.getAllTickets());
        }
        roleSummaryLabel.setText("Vista activa: " + role.getDisplayName() + " | Endpoint: " + endpointLabel);
    }

    private void updateHeaderAccent(UserRole role) {
        Color accent = UiTheme.rolePrimary(role);
        accentStrip.setBackground(accent);
        roleIdentityBadge.setBadge(UiTheme.roleShortTag(role), accent, Color.WHITE);
        roleTitleLabel.setText(UiTheme.roleTitle(role));
    }

    private void updateConnectionBadge(boolean connected) {
        if (connected) {
            connectionBadge.setBadge("● CONECTADO " + endpointLabel, UiTheme.COLOR_SUCCESS_BG, UiTheme.COLOR_SUCCESS);
        } else {
            connectionBadge.setBadge("● DESCONECTADO " + endpointLabel, UiTheme.COLOR_DANGER_BG, UiTheme.COLOR_DANGER);
        }
    }

    private void tickActiveWorkspace() {
        switch (activeCard) {
            case CARD_REQUESTER -> requesterPanel.tickSlaTimers();
            case CARD_SUPPORT -> supportPanel.tickSlaTimers();
            case CARD_GLOBAL -> supervisorPanel.tickSlaTimers();
            default -> {
            }
        }
    }

    private void syncVisibleTicketsToWorkspaces(List<TicketDTO> visibleTickets, List<TicketDTO> allTickets) {
        Instant syncInstant = Instant.now();
        requesterPanel.updateTickets(visibleTickets, allTickets, syncInstant);
        supportPanel.updateTickets(visibleTickets, allTickets, syncInstant);
        supervisorPanel.updateTickets(visibleTickets, allTickets, syncInstant);
    }

    private void selectTicketInActiveWorkspace(String ticketId) {
        if (ticketId == null || ticketId.isBlank()) {
            return;
        }
        switch (activeCard) {
            case CARD_REQUESTER -> requesterPanel.selectTicketById(ticketId);
            case CARD_SUPPORT -> supportPanel.selectTicketById(ticketId);
            case CARD_GLOBAL -> supervisorPanel.selectTicketById(ticketId);
            default -> {
            }
        }
    }

    // ==================== DesktopTicketController.ViewListener ====================

    @Override
    public void onTicketsUpdated(List<TicketDTO> visibleTickets, List<TicketDTO> allTickets) {
        syncVisibleTicketsToWorkspaces(visibleTickets, allTickets);
        statusBarLabel.setForeground(UiTheme.TEXT_PRIMARY);
        statusBarLabel.setText("Mostrando " + visibleTickets.size() + " de " + allTickets.size()
                + " incidencias | Rol: " + controller.getActiveRole().getDisplayName());
    }

    @Override
    public void onOperationSuccess(String message, TicketDTO updatedTicket) {
        statusBarLabel.setForeground(UiTheme.COLOR_SUCCESS);
        statusBarLabel.setText(message);
        if (updatedTicket != null && message != null && message.startsWith("Incidencia registrada:")) {
            requesterPanel.clearRegistrationForm();
        }
        if (updatedTicket != null) {
            selectTicketInActiveWorkspace(updatedTicket.id());
        }
    }

    @Override
    public void onEscalationResult(EscalationResult result) {
        if (result == null) {
            return;
        }
        String prefix = result.escalated() ? "[ESCALADO] " : "[SLA OK] ";
        statusBarLabel.setForeground(result.escalated() ? UiTheme.COLOR_WARNING : UiTheme.COLOR_SUCCESS);
        statusBarLabel.setText(prefix + result.ticketCode() + ": " + result.message());

        requesterPanel.appendEscalationResult(result);
        supportPanel.appendEscalationResult(result);
        supervisorPanel.appendEscalationResult(result);
        selectTicketInActiveWorkspace(result.ticketId());
    }

    @Override
    public void onSlaAlert(SlaBreachEvent event) {
        if (event == null) {
            return;
        }
        String tag = event.alertType() == SlaAlertType.BREACHED ? "SLA VENCIDO" : "SLA POR VENCER";
        statusBarLabel.setForeground(
                event.alertType() == SlaAlertType.BREACHED ? UiTheme.COLOR_DANGER : UiTheme.COLOR_WARNING
        );
        statusBarLabel.setText("[" + tag + "] " + event.ticketCode() + " (" + event.currentLevel() + "): " + event.reason());

        requesterPanel.appendSlaAlert(event);
        supportPanel.appendSlaAlert(event);
        supervisorPanel.appendSlaAlert(event);
    }

    @Override
    public void onError(String title, String message) {
        statusBarLabel.setForeground(UiTheme.COLOR_DANGER);
        statusBarLabel.setText("Error: " + message);
        JOptionPane.showMessageDialog(this, message, title, JOptionPane.ERROR_MESSAGE);
    }

    @Override
    public void onConnectionLost(String reason) {
        updateConnectionBadge(false);
        statusBarLabel.setForeground(UiTheme.COLOR_DANGER);
        statusBarLabel.setText("Desconectado: " + reason);
        JOptionPane.showMessageDialog(this, reason, "Conexión perdida", JOptionPane.WARNING_MESSAGE);
    }

    @Override
    public void onBusyChanged(boolean busy, String statusMessage) {
        if (statusMessage != null && !statusMessage.isBlank()) {
            statusBarLabel.setForeground(UiTheme.TEXT_MUTED);
            statusBarLabel.setText(statusMessage);
        }
        refreshButton.setEnabled(!busy);
        requesterPanel.setBusy(busy);
        supportPanel.setBusy(busy);
        supervisorPanel.setBusy(busy);
    }
}
