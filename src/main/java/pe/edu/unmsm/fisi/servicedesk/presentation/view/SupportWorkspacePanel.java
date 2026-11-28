package pe.edu.unmsm.fisi.servicedesk.presentation.view;

import pe.edu.unmsm.fisi.servicedesk.application.dto.TicketDTO;
import pe.edu.unmsm.fisi.servicedesk.domain.chain.EscalationResult;
import pe.edu.unmsm.fisi.servicedesk.domain.entities.EscalationRecord;
import pe.edu.unmsm.fisi.servicedesk.domain.enums.PriorityLevel;
import pe.edu.unmsm.fisi.servicedesk.domain.enums.SupportLevel;
import pe.edu.unmsm.fisi.servicedesk.domain.enums.TicketStatus;
import pe.edu.unmsm.fisi.servicedesk.domain.observer.SlaAlertType;
import pe.edu.unmsm.fisi.servicedesk.domain.observer.SlaBreachEvent;
import pe.edu.unmsm.fisi.servicedesk.presentation.controller.DesktopTicketController;
import pe.edu.unmsm.fisi.servicedesk.presentation.controller.DesktopTicketController.UserRole;
import pe.edu.unmsm.fisi.servicedesk.presentation.view.components.BadgeLabel;
import pe.edu.unmsm.fisi.servicedesk.presentation.view.components.KpiCardPanel;
import pe.edu.unmsm.fisi.servicedesk.presentation.view.components.RoundedCardPanel;
import pe.edu.unmsm.fisi.servicedesk.presentation.view.components.SlaProgressBar;
import pe.edu.unmsm.fisi.servicedesk.presentation.view.components.SlaTimeFormatter;
import pe.edu.unmsm.fisi.servicedesk.presentation.view.components.TicketCardCellRenderer;
import pe.edu.unmsm.fisi.servicedesk.presentation.view.components.UiTheme;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.ListSelectionModel;
import javax.swing.border.EmptyBorder;
import javax.swing.table.AbstractTableModel;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.RenderingHints;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Consola de Misiones Soporte N1 / N2 / N3 estilo IT Simulator.
 * Se reconfigura dinámicamente según el perfil activo mediante applyRoleProfile(UserRole).
 */
public class SupportWorkspacePanel extends JPanel {

    private static final DateTimeFormatter DATE_TIME_FMT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.systemDefault());
    private static final DateTimeFormatter SHORT_TIME_FMT =
            DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault());

    private final DesktopTicketController controller;
    private final JFrame ownerFrame;

    private UserRole currentProfile = UserRole.SUPPORT_N1;
    private Color currentRoleColor = UiTheme.rolePrimary(UserRole.SUPPORT_N1);
    private Color currentRoleBg = UiTheme.roleLightBg(UserRole.SUPPORT_N1);
    private volatile Instant lastSyncInstant = Instant.now();
    private boolean isBusy = false;

    // Banner de misión
    private final RoundedCardPanel bannerPanel;
    private final BadgeLabel roleTagBadge = BadgeLabel.custom(
            UiTheme.roleShortTag(UserRole.SUPPORT_N1),
            UiTheme.rolePrimary(UserRole.SUPPORT_N1),
            Color.WHITE
    );
    private final JLabel missionTitleLabel = new JLabel(UiTheme.roleTitle(UserRole.SUPPORT_N1));
    private final JLabel missionObjectiveLabel = new JLabel(UiTheme.roleObjective(UserRole.SUPPORT_N1));
    private final JButton newTicketButton = new JButton("+ Registrar Incidencia");

    // 4 KPIs de la cola del nivel
    private final KpiCardPanel pendingKpi = new KpiCardPanel("Pendientes en Cola", UiTheme.COLOR_INFO);
    private final KpiCardPanel inProgressKpi = new KpiCardPanel("En Atención", UiTheme.rolePrimary(UserRole.SUPPORT_N1));
    private final KpiCardPanel criticalKpi = new KpiCardPanel("Críticos / Por Vencer", UiTheme.COLOR_DANGER);
    private final KpiCardPanel escalatedKpi = new KpiCardPanel("Escalados Recibidos", UiTheme.COLOR_WARNING);

    // Master izquierda
    private final JLabel queueCountBadge = new JLabel("0 tickets");
    private final DefaultListModel<TicketDTO> ticketListModel = new DefaultListModel<>();
    private final JList<TicketDTO> ticketList = new JList<>(ticketListModel);

    // Detail derecha - Expediente de Misión
    private final JLabel dossierCodeLabel = new JLabel("SIN SELECCIÓN");
    private final JLabel dossierTitleLabel = new JLabel("Seleccione una incidencia de la bandeja");
    private final BadgeLabel priorityBadge = BadgeLabel.custom("—", UiTheme.BG_SUBTLE, UiTheme.TEXT_MUTED);
    private final BadgeLabel categoryBadge = BadgeLabel.custom("—", UiTheme.BG_SUBTLE, UiTheme.TEXT_MUTED);
    private final BadgeLabel statusBadge = BadgeLabel.custom("—", UiTheme.BG_SUBTLE, UiTheme.TEXT_MUTED);
    private final BadgeLabel levelBadge = BadgeLabel.custom("—", UiTheme.BG_SUBTLE, UiTheme.TEXT_MUTED);

    private final RoundedCardPanel escalationBannerCard = new RoundedCardPanel(
            new BorderLayout(8, 2), 10, UiTheme.COLOR_WARNING_BG, UiTheme.COLOR_WARNING);
    private final JLabel escalationBannerLabel = new JLabel();

    private final SlaProgressBar slaProgressBar = new SlaProgressBar();
    private final JLabel slaTimestampsLabel = new JLabel("Creado: —  |  Vence SLA: —");

    private final JLabel requestMetaLabel = new JLabel("Solicitante: —  |  Impacto/Urgencia: —  |  Agente: —");
    private final JTextArea requestDescriptionArea = new JTextArea(4, 24);

    private final JTextArea protocolArea = new JTextArea(2, 24);
    private final JLabel step1CheckLabel = new JLabel("• Incidencia ingresada");
    private final JLabel step2CheckLabel = new JLabel("• Tomar ticket y asignar técnico");
    private final JLabel step3CheckLabel = new JLabel("• Aplicar protocolo y resolver antes del vencimiento SLA");

    // Acciones
    private final JButton takeButton = new JButton("Tomar Ticket");
    private final JButton resolveButton = new JButton("Resolver Incidencia");
    private final JButton escalateButton = new JButton("Escalar a N2 (o N3 si P1)");
    private final BadgeLabel maxLevelPill = BadgeLabel.custom(
            "Nivel Máximo Especializado (N3)",
            UiTheme.levelBg(SupportLevel.LEVEL_3),
            UiTheme.levelColor(SupportLevel.LEVEL_3)
    );
    private final JButton verifySlaButton = new JButton("Verificar SLA");
    private final JButton simulateExpireButton = new JButton("Simular Vencimiento");

    // Pestañas inferiores
    private final EscalationHistoryTableModel historyTableModel = new EscalationHistoryTableModel();
    private final JTable historyTable = new JTable(historyTableModel);
    private final JTextArea liveAlertsArea = new JTextArea(5, 30);

    public SupportWorkspacePanel(DesktopTicketController controller, JFrame ownerFrame) {
        this.controller = Objects.requireNonNull(controller, "controller requerido");
        this.ownerFrame = ownerFrame;

        this.bannerPanel = new RoundedCardPanel(new BorderLayout(12, 6), 14, currentRoleBg, currentRoleColor) {
            @Override
            protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g2.setColor(currentRoleColor);
                    g2.fillRoundRect(1, 6, 6, getHeight() - 12, 6, 6);
                } finally {
                    g2.dispose();
                }
            }
        };

        setLayout(new BorderLayout(10, 10));
        setBackground(UiTheme.BG_CANVAS);
        setBorder(new EmptyBorder(10, 12, 10, 12));

        configureComponents();
        layoutComponents();
        wireEvents();
        applyRoleProfile(controller.getActiveRole());
        renderTicketDossier(null);
    }

    private void configureComponents() {
        missionTitleLabel.setFont(UiTheme.fontTitle());
        missionTitleLabel.setForeground(UiTheme.TEXT_PRIMARY);
        missionObjectiveLabel.setFont(UiTheme.fontSubtitle());
        missionObjectiveLabel.setForeground(UiTheme.TEXT_MUTED);

        UiTheme.stylePrimaryButton(newTicketButton, currentRoleColor);
        newTicketButton.setPreferredSize(new Dimension(180, 36));

        queueCountBadge.setFont(UiTheme.fontSmall());
        queueCountBadge.setForeground(UiTheme.TEXT_MUTED);

        ticketList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        ticketList.setCellRenderer(new TicketCardCellRenderer(() -> lastSyncInstant));
        ticketList.setBackground(UiTheme.BG_CANVAS);
        ticketList.setFixedCellHeight(100);

        dossierCodeLabel.setFont(UiTheme.fontBold(12f));
        dossierCodeLabel.setForeground(UiTheme.TEXT_MUTED);
        dossierTitleLabel.setFont(UiTheme.fontTitle());
        dossierTitleLabel.setForeground(UiTheme.TEXT_PRIMARY);

        escalationBannerCard.setBorder(new EmptyBorder(8, 12, 8, 12));
        escalationBannerLabel.setFont(UiTheme.fontBold(12f));
        escalationBannerLabel.setForeground(UiTheme.COLOR_WARNING);
        escalationBannerCard.add(escalationBannerLabel, BorderLayout.CENTER);
        escalationBannerCard.setVisible(false);

        slaTimestampsLabel.setFont(UiTheme.fontSmall());
        slaTimestampsLabel.setForeground(UiTheme.TEXT_MUTED);

        requestMetaLabel.setFont(UiTheme.fontSmall());
        requestMetaLabel.setForeground(UiTheme.TEXT_MUTED);

        requestDescriptionArea.setEditable(false);
        requestDescriptionArea.setLineWrap(true);
        requestDescriptionArea.setWrapStyleWord(true);
        requestDescriptionArea.setFont(UiTheme.fontBody());
        requestDescriptionArea.setBackground(UiTheme.BG_SUBTLE);
        requestDescriptionArea.setForeground(UiTheme.TEXT_PRIMARY);
        requestDescriptionArea.setBorder(new EmptyBorder(8, 10, 8, 10));

        protocolArea.setEditable(false);
        protocolArea.setLineWrap(true);
        protocolArea.setWrapStyleWord(true);
        protocolArea.setFont(UiTheme.fontBody());
        protocolArea.setBackground(UiTheme.BG_SUBTLE);
        protocolArea.setForeground(UiTheme.TEXT_PRIMARY);
        protocolArea.setBorder(new EmptyBorder(6, 8, 6, 8));

        step1CheckLabel.setFont(UiTheme.fontSmall());
        step2CheckLabel.setFont(UiTheme.fontSmall());
        step3CheckLabel.setFont(UiTheme.fontSmall());

        UiTheme.stylePrimaryButton(takeButton, currentRoleColor);
        UiTheme.stylePrimaryButton(resolveButton, UiTheme.COLOR_SUCCESS);
        UiTheme.stylePrimaryButton(escalateButton, UiTheme.COLOR_WARNING);
        UiTheme.styleSecondaryButton(verifySlaButton);
        UiTheme.styleSecondaryButton(simulateExpireButton);

        verifySlaButton.setFont(UiTheme.fontSmall());
        simulateExpireButton.setFont(UiTheme.fontSmall());

        maxLevelPill.setVisible(false);

        historyTable.setRowHeight(24);
        historyTable.getTableHeader().setReorderingAllowed(false);

        liveAlertsArea.setEditable(false);
        liveAlertsArea.setFont(UiTheme.fontMono(11.5f));
        liveAlertsArea.setBackground(UiTheme.CONSOLE_BG);
        liveAlertsArea.setForeground(UiTheme.CONSOLE_FG);
        liveAlertsArea.setText("[" + SHORT_TIME_FMT.format(Instant.now())
                + "] Monitor de alertas SLA del nivel activo.\n");
    }

    private void layoutComponents() {
        // Norte: Banner + Fila de 4 KPIs
        JPanel northContainer = new JPanel(new BorderLayout(0, 8));
        northContainer.setOpaque(false);

        bannerPanel.setBorder(new EmptyBorder(12, 18, 12, 16));
        JPanel bannerLeft = new JPanel();
        bannerLeft.setLayout(new BoxLayout(bannerLeft, BoxLayout.Y_AXIS));
        bannerLeft.setOpaque(false);
        roleTagBadge.setAlignmentX(Component.LEFT_ALIGNMENT);
        missionTitleLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        missionObjectiveLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        bannerLeft.add(roleTagBadge);
        bannerLeft.add(Box.createVerticalStrut(4));
        bannerLeft.add(missionTitleLabel);
        bannerLeft.add(Box.createVerticalStrut(2));
        bannerLeft.add(missionObjectiveLabel);

        JPanel bannerRight = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 8));
        bannerRight.setOpaque(false);
        bannerRight.add(newTicketButton);

        bannerPanel.add(bannerLeft, BorderLayout.CENTER);
        bannerPanel.add(bannerRight, BorderLayout.EAST);

        JPanel kpiStrip = new JPanel(new GridLayout(1, 4, 10, 0));
        kpiStrip.setOpaque(false);
        kpiStrip.add(pendingKpi);
        kpiStrip.add(inProgressKpi);
        kpiStrip.add(criticalKpi);
        kpiStrip.add(escalatedKpi);

        northContainer.add(bannerPanel, BorderLayout.NORTH);
        northContainer.add(kpiStrip, BorderLayout.SOUTH);
        add(northContainer, BorderLayout.NORTH);

        // Split Principal Master-Detail (38% izq / 62% der)
        JPanel leftMaster = buildMasterQueueCard();
        JPanel rightDetail = buildMissionDossierCard();

        JSplitPane mainSplit = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, leftMaster, rightDetail);
        mainSplit.setResizeWeight(0.38);
        mainSplit.setDividerLocation(460);
        mainSplit.setContinuousLayout(true);
        mainSplit.setBorder(null);
        add(mainSplit, BorderLayout.CENTER);
    }

    private JPanel buildMasterQueueCard() {
        RoundedCardPanel card = new RoundedCardPanel(new BorderLayout(0, 8));

        JPanel header = new JPanel(new BorderLayout());
        header.setOpaque(false);
        JLabel title = new JLabel("Bandeja de Tareas del Nivel");
        title.setFont(UiTheme.fontSection());
        title.setForeground(UiTheme.TEXT_PRIMARY);
        header.add(title, BorderLayout.WEST);
        header.add(queueCountBadge, BorderLayout.EAST);

        JScrollPane scroll = new JScrollPane(ticketList);
        scroll.setBorder(BorderFactory.createLineBorder(UiTheme.BORDER_SUBTLE));

        card.add(header, BorderLayout.NORTH);
        card.add(scroll, BorderLayout.CENTER);
        return card;
    }

    private JPanel buildMissionDossierCard() {
        RoundedCardPanel dossierCard = new RoundedCardPanel(new BorderLayout(0, 8));

        // Cabecera del expediente
        JPanel header = new JPanel(new BorderLayout(8, 4));
        header.setOpaque(false);

        JPanel titleBox = new JPanel();
        titleBox.setLayout(new BoxLayout(titleBox, BoxLayout.Y_AXIS));
        titleBox.setOpaque(false);
        dossierCodeLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        dossierTitleLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        titleBox.add(dossierCodeLabel);
        titleBox.add(dossierTitleLabel);

        JPanel pills = new JPanel(new FlowLayout(FlowLayout.RIGHT, 5, 2));
        pills.setOpaque(false);
        pills.add(priorityBadge);
        pills.add(categoryBadge);
        pills.add(levelBadge);
        pills.add(statusBadge);

        header.add(titleBox, BorderLayout.CENTER);
        header.add(pills, BorderLayout.EAST);

        // Contenido desplazable del expediente
        JPanel body = new JPanel();
        body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));
        body.setOpaque(false);

        escalationBannerCard.setAlignmentX(Component.LEFT_ALIGNMENT);
        escalationBannerCard.setMaximumSize(new Dimension(Integer.MAX_VALUE, 46));
        body.add(escalationBannerCard);
        body.add(Box.createVerticalStrut(6));

        // SLA en vivo
        JPanel slaRow = new JPanel(new BorderLayout(0, 4));
        slaRow.setOpaque(false);
        slaRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        slaRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, 52));
        slaRow.add(slaProgressBar, BorderLayout.CENTER);
        slaRow.add(slaTimestampsLabel, BorderLayout.SOUTH);
        body.add(slaRow);
        body.add(Box.createVerticalStrut(8));

        // Tarjeta Descripción de la Solicitud
        RoundedCardPanel descCard = new RoundedCardPanel(new BorderLayout(0, 6), 10, Color.WHITE, UiTheme.BORDER_SUBTLE);
        descCard.setBorder(new EmptyBorder(10, 12, 10, 12));
        descCard.setAlignmentX(Component.LEFT_ALIGNMENT);

        JPanel descHead = new JPanel(new BorderLayout(6, 2));
        descHead.setOpaque(false);
        JLabel descTitle = new JLabel("Descripción de la Solicitud");
        descTitle.setFont(UiTheme.fontBold(12.5f));
        descTitle.setForeground(UiTheme.TEXT_PRIMARY);
        descHead.add(descTitle, BorderLayout.NORTH);
        descHead.add(requestMetaLabel, BorderLayout.SOUTH);

        JScrollPane descScroll = new JScrollPane(requestDescriptionArea);
        descScroll.setBorder(BorderFactory.createLineBorder(UiTheme.BORDER_SUBTLE));
        descScroll.setPreferredSize(new Dimension(400, 74));

        descCard.add(descHead, BorderLayout.NORTH);
        descCard.add(descScroll, BorderLayout.CENTER);
        body.add(descCard);
        body.add(Box.createVerticalStrut(8));

        // Tarjeta Protocolo Técnico y Checklist de Objetivos
        RoundedCardPanel protocolCard = new RoundedCardPanel(new BorderLayout(0, 6), 10, Color.WHITE, UiTheme.BORDER_SUBTLE);
        protocolCard.setBorder(new EmptyBorder(10, 12, 10, 12));
        protocolCard.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel protocolTitle = new JLabel("Protocolo Técnico y Checklist de Objetivos");
        protocolTitle.setFont(UiTheme.fontBold(12.5f));
        protocolTitle.setForeground(UiTheme.TEXT_PRIMARY);

        JScrollPane protScroll = new JScrollPane(protocolArea);
        protScroll.setBorder(BorderFactory.createLineBorder(UiTheme.BORDER_SUBTLE));
        protScroll.setPreferredSize(new Dimension(400, 50));

        JPanel checklistPanel = new JPanel();
        checklistPanel.setLayout(new BoxLayout(checklistPanel, BoxLayout.Y_AXIS));
        checklistPanel.setOpaque(false);
        checklistPanel.add(step1CheckLabel);
        checklistPanel.add(Box.createVerticalStrut(2));
        checklistPanel.add(step2CheckLabel);
        checklistPanel.add(Box.createVerticalStrut(2));
        checklistPanel.add(step3CheckLabel);

        protocolCard.add(protocolTitle, BorderLayout.NORTH);
        protocolCard.add(protScroll, BorderLayout.CENTER);
        protocolCard.add(checklistPanel, BorderLayout.SOUTH);
        body.add(protocolCard);

        JScrollPane bodyScroll = new JScrollPane(body);
        bodyScroll.setBorder(null);
        bodyScroll.setOpaque(false);
        bodyScroll.getViewport().setOpaque(false);

        // Barra de acciones del nivel (siempre visible)
        JPanel actionsContainer = new JPanel(new BorderLayout(8, 4));
        actionsContainer.setOpaque(false);
        actionsContainer.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, UiTheme.BORDER_SUBTLE),
                new EmptyBorder(8, 0, 4, 0)
        ));

        JPanel primaryActions = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 2));
        primaryActions.setOpaque(false);
        primaryActions.add(takeButton);
        primaryActions.add(resolveButton);
        primaryActions.add(escalateButton);
        primaryActions.add(maxLevelPill);

        JPanel testActions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 2));
        testActions.setOpaque(false);
        JLabel testHint = new JLabel("Simulación:");
        testHint.setFont(UiTheme.fontSmall());
        testHint.setForeground(UiTheme.TEXT_MUTED);
        testActions.add(testHint);
        testActions.add(verifySlaButton);
        testActions.add(simulateExpireButton);

        actionsContainer.add(primaryActions, BorderLayout.WEST);
        actionsContainer.add(testActions, BorderLayout.EAST);

        // Pestañas inferiores
        JTabbedPane bottomTabs = new JTabbedPane();
        bottomTabs.setFont(UiTheme.fontBold(12f));
        bottomTabs.addTab("Historial de Escalamientos", new JScrollPane(historyTable));
        bottomTabs.addTab("Alertas SLA en Vivo", new JScrollPane(liveAlertsArea));
        bottomTabs.setPreferredSize(new Dimension(500, 140));

        JPanel topDossierSection = new JPanel(new BorderLayout(0, 6));
        topDossierSection.setOpaque(false);
        topDossierSection.add(header, BorderLayout.NORTH);
        topDossierSection.add(bodyScroll, BorderLayout.CENTER);
        topDossierSection.add(actionsContainer, BorderLayout.SOUTH);

        JSplitPane dossierSplit = new JSplitPane(JSplitPane.VERTICAL_SPLIT, topDossierSection, bottomTabs);
        dossierSplit.setResizeWeight(0.72);
        dossierSplit.setContinuousLayout(true);
        dossierSplit.setBorder(null);

        dossierCard.add(dossierSplit, BorderLayout.CENTER);
        return dossierCard;
    }

    private void wireEvents() {
        newTicketButton.addActionListener(e -> {
            CreateTicketModalDialog dialog = new CreateTicketModalDialog(ownerFrame, controller);
            dialog.setVisible(true);
        });

        ticketList.addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                TicketDTO selected = ticketList.getSelectedValue();
                renderTicketDossier(selected);
                updateActionStates(selected);
            }
        });

        takeButton.addActionListener(e -> {
            TicketDTO selected = ticketList.getSelectedValue();
            if (selected != null) {
                controller.takeTicket(selected.id());
            }
        });

        resolveButton.addActionListener(e -> {
            TicketDTO selected = ticketList.getSelectedValue();
            if (selected == null) {
                return;
            }
            String notes = JOptionPane.showInputDialog(
                    this,
                    "Ingrese las notas de solución técnica aplicadas para " + selected.code() + ":",
                    "Resolver Incidencia (" + UiTheme.levelShort(selected.currentLevel()) + ")",
                    JOptionPane.QUESTION_MESSAGE
            );
            if (notes != null && !notes.isBlank()) {
                controller.resolveTicket(selected.id(), notes);
            }
        });

        escalateButton.addActionListener(e -> {
            TicketDTO selected = ticketList.getSelectedValue();
            if (selected == null) {
                return;
            }
            String target = currentProfile == UserRole.SUPPORT_N1 ? "N2" : "N3";
            String reason = JOptionPane.showInputDialog(
                    this,
                    "Indique el motivo técnico para escalar " + selected.code() + " hacia " + target + ":",
                    "Escalar a Nivel Superior",
                    JOptionPane.QUESTION_MESSAGE
            );
            if (reason != null && !reason.isBlank()) {
                controller.manualEscalate(selected.id(), reason);
            }
        });

        verifySlaButton.addActionListener(e -> {
            TicketDTO selected = ticketList.getSelectedValue();
            if (selected != null) {
                controller.verifySla(selected.id());
            }
        });

        simulateExpireButton.addActionListener(e -> {
            TicketDTO selected = ticketList.getSelectedValue();
            if (selected != null) {
                controller.simulateSlaExpiration(selected.id());
            }
        });
    }

    private void renderTicketDossier(TicketDTO ticket) {
        if (ticket == null) {
            dossierCodeLabel.setText("EXPEDIENTE DE MISIÓN");
            dossierTitleLabel.setText("Seleccione una incidencia de la bandeja");
            priorityBadge.setBadge("—", UiTheme.BG_SUBTLE, UiTheme.TEXT_MUTED);
            categoryBadge.setBadge("—", UiTheme.BG_SUBTLE, UiTheme.TEXT_MUTED);
            statusBadge.setBadge("—", UiTheme.BG_SUBTLE, UiTheme.TEXT_MUTED);
            levelBadge.setBadge("—", UiTheme.BG_SUBTLE, UiTheme.TEXT_MUTED);
            escalationBannerCard.setVisible(false);
            slaProgressBar.clear();
            slaTimestampsLabel.setText("Creado: —  |  Vence SLA: —");
            requestMetaLabel.setText("Solicitante: —  |  Impacto/Urgencia: —  |  Agente: —");
            requestDescriptionArea.setText("Seleccione un ticket de la cola izquierda para revisar su detalle, protocolo y ejecutar acciones.");
            protocolArea.setText("—");
            updateChecklist(null);
            historyTableModel.setRecords(List.of());
            return;
        }

        dossierCodeLabel.setText("EXPEDIENTE " + ticket.code() + " · ID " + ticket.id().substring(0, Math.min(8, ticket.id().length())));
        dossierTitleLabel.setText(ticket.title());

        priorityBadge.setBadge(
                UiTheme.priorityLabel(ticket.priority()),
                UiTheme.priorityBg(ticket.priority()),
                UiTheme.priorityColor(ticket.priority())
        );
        categoryBadge.setBadge(UiTheme.categoryLabel(ticket.category()), UiTheme.BG_SUBTLE, UiTheme.TEXT_PRIMARY);
        statusBadge.setBadge(
                UiTheme.statusLabel(ticket.status()),
                UiTheme.statusBg(ticket.status()),
                UiTheme.statusColor(ticket.status())
        );
        levelBadge.setBadge(
                UiTheme.levelShort(ticket.currentLevel()),
                UiTheme.levelBg(ticket.currentLevel()),
                UiTheme.levelColor(ticket.currentLevel())
        );

        List<EscalationRecord> history = ticket.escalationHistory() != null ? ticket.escalationHistory() : List.of();
        if (!history.isEmpty()) {
            EscalationRecord latest = history.get(history.size() - 1);
            escalationBannerLabel.setText("ESCALADO DESDE "
                    + UiTheme.levelShort(latest.fromLevel())
                    + " -> " + UiTheme.levelShort(latest.toLevel())
                    + " | Motivo: " + latest.reason());
            escalationBannerCard.setVisible(true);
        } else {
            escalationBannerCard.setVisible(false);
        }

        slaProgressBar.updateState(ticket, lastSyncInstant);
        slaTimestampsLabel.setText("Creado: " + DATE_TIME_FMT.format(ticket.createdAt())
                + "  |  Vence SLA: " + DATE_TIME_FMT.format(ticket.dueAt()));

        String agent = ticket.assignedAgent() != null && !ticket.assignedAgent().isBlank()
                ? ticket.assignedAgent()
                : "Sin asignar";
        requestMetaLabel.setText("Solicitante: " + ticket.requesterId()
                + "  |  Impacto: " + ticket.impact()
                + " · Urgencia: " + ticket.urgency()
                + "  |  Agente: " + agent);
        requestDescriptionArea.setText(ticket.description());
        requestDescriptionArea.setCaretPosition(0);

        protocolArea.setText(ticket.supportProtocol());
        protocolArea.setCaretPosition(0);
        updateChecklist(ticket);
        historyTableModel.setRecords(history);
    }

    private void updateChecklist(TicketDTO ticket) {
        if (ticket == null) {
            step1CheckLabel.setText("• Incidencia ingresada");
            step1CheckLabel.setForeground(UiTheme.TEXT_MUTED);
            step2CheckLabel.setText("• Tomar ticket y asignar técnico");
            step2CheckLabel.setForeground(UiTheme.TEXT_MUTED);
            step3CheckLabel.setText("• Aplicar protocolo y resolver antes del vencimiento SLA");
            step3CheckLabel.setForeground(UiTheme.TEXT_MUTED);
            return;
        }
        step1CheckLabel.setText("✓ Incidencia ingresada (" + ticket.code() + " · " + UiTheme.priorityLabel(ticket.priority()) + ")");
        step1CheckLabel.setForeground(UiTheme.COLOR_SUCCESS);

        boolean assigned = ticket.assignedAgent() != null && !ticket.assignedAgent().isBlank();
        if (assigned) {
            step2CheckLabel.setText("✓ Ticket tomado por " + ticket.assignedAgent());
            step2CheckLabel.setForeground(UiTheme.COLOR_SUCCESS);
        } else {
            step2CheckLabel.setText("• Tomar ticket y asignar técnico de " + UiTheme.levelShort(ticket.currentLevel()));
            step2CheckLabel.setForeground(UiTheme.TEXT_PRIMARY);
        }

        boolean resolved = ticket.status() == TicketStatus.RESOLVED || ticket.status() == TicketStatus.CLOSED;
        if (resolved) {
            step3CheckLabel.setText("✓ Protocolo aplicado e incidencia resuelta");
            step3CheckLabel.setForeground(UiTheme.COLOR_SUCCESS);
        } else {
            step3CheckLabel.setText("• Aplicar protocolo y resolver antes del vencimiento SLA");
            step3CheckLabel.setForeground(UiTheme.TEXT_PRIMARY);
        }
    }

    private void updateActionStates(TicketDTO ticket) {
        boolean hasTicket = ticket != null;
        boolean isActive = hasTicket
                && ticket.status() != TicketStatus.RESOLVED
                && ticket.status() != TicketStatus.CLOSED;
        boolean matchesRoleLevel = hasTicket
                && currentProfile.isSupportRole()
                && currentProfile.getSupportLevel() == ticket.currentLevel();
        boolean canOperate = !isBusy && isActive && matchesRoleLevel;

        takeButton.setEnabled(canOperate);
        resolveButton.setEnabled(canOperate);
        escalateButton.setEnabled(canOperate && ticket.currentLevel() != SupportLevel.LEVEL_3);
        verifySlaButton.setEnabled(!isBusy && isActive);
        simulateExpireButton.setEnabled(!isBusy && isActive);
    }

    // ==================== API Pública para MainDashboardFrame ====================

    public void applyRoleProfile(UserRole role) {
        UserRole effective = (role != null && role.isSupportRole()) ? role : UserRole.SUPPORT_N1;
        this.currentProfile = effective;
        this.currentRoleColor = UiTheme.rolePrimary(effective);
        this.currentRoleBg = UiTheme.roleLightBg(effective);

        bannerPanel.setCardColors(currentRoleBg, currentRoleColor);
        roleTagBadge.setBadge(UiTheme.roleShortTag(effective), currentRoleColor, Color.WHITE);
        missionTitleLabel.setText(UiTheme.roleTitle(effective));
        missionObjectiveLabel.setText(UiTheme.roleObjective(effective));

        inProgressKpi.setAccentColor(currentRoleColor);
        UiTheme.stylePrimaryButton(newTicketButton, currentRoleColor);
        UiTheme.stylePrimaryButton(takeButton, currentRoleColor);

        newTicketButton.setVisible(effective == UserRole.SUPPORT_N1);

        switch (effective) {
            case SUPPORT_N1 -> {
                escalateButton.setText("Escalar a N2 (o N3 si P1)");
                escalateButton.setVisible(true);
                maxLevelPill.setVisible(false);
            }
            case SUPPORT_N2 -> {
                escalateButton.setText("Escalar a N3 (Especializado)");
                escalateButton.setVisible(true);
                maxLevelPill.setVisible(false);
            }
            case SUPPORT_N3 -> {
                escalateButton.setVisible(false);
                maxLevelPill.setVisible(true);
            }
            default -> {
            }
        }

        updateActionStates(ticketList.getSelectedValue());
        bannerPanel.repaint();
        revalidate();
        repaint();
    }

    public void updateTickets(List<TicketDTO> visibleTickets, List<TicketDTO> allTickets, Instant syncInstant) {
        this.lastSyncInstant = syncInstant != null ? syncInstant : Instant.now();
        List<TicketDTO> queue = visibleTickets != null ? visibleTickets : List.of();

        String previousId = ticketList.getSelectedValue() != null ? ticketList.getSelectedValue().id() : null;
        ticketListModel.clear();
        for (TicketDTO t : queue) {
            ticketListModel.addElement(t);
        }

        long pending = queue.stream()
                .filter(t -> t.status() == TicketStatus.OPEN || t.status() == TicketStatus.ESCALATED)
                .count();
        long inProgress = queue.stream()
                .filter(t -> t.status() == TicketStatus.IN_PROGRESS)
                .count();
        long criticalOrNear = queue.stream()
                .filter(t -> isActive(t) && isCriticalOrNearBreach(t, this.lastSyncInstant))
                .count();
        long escalatedCount = queue.stream()
                .filter(t -> t.status() == TicketStatus.ESCALATED
                        || (t.escalationHistory() != null && !t.escalationHistory().isEmpty()))
                .count();

        pendingKpi.setValue(String.valueOf(pending));
        inProgressKpi.setValue(String.valueOf(inProgress));
        criticalKpi.setValue(String.valueOf(criticalOrNear));
        escalatedKpi.setValue(String.valueOf(escalatedCount));
        queueCountBadge.setText(queue.size() + (queue.size() == 1 ? " ticket" : " tickets"));

        if (previousId != null) {
            selectTicketById(previousId);
        } else if (!queue.isEmpty()) {
            ticketList.setSelectedIndex(0);
        } else {
            renderTicketDossier(null);
            updateActionStates(null);
        }
    }

    public void tickSlaTimers() {
        ticketList.repaint();
        TicketDTO selected = ticketList.getSelectedValue();
        if (selected != null) {
            slaProgressBar.updateState(selected, lastSyncInstant);
        }
    }

    public void appendSlaAlert(SlaBreachEvent event) {
        if (event == null) {
            return;
        }
        String tag = event.alertType() == SlaAlertType.BREACHED ? "SLA VENCIDO" : "SLA POR VENCER";
        liveAlertsArea.append(String.format(
                "[%s] [%s] %s (%s | %s | %s): %s%n",
                SHORT_TIME_FMT.format(event.detectedAt()),
                tag,
                event.ticketCode(),
                event.priority(),
                UiTheme.levelShort(event.currentLevel()),
                UiTheme.categoryLabel(event.category()),
                event.reason()
        ));
        liveAlertsArea.setCaretPosition(liveAlertsArea.getDocument().getLength());
    }

    public void appendEscalationResult(EscalationResult result) {
        if (result == null) {
            return;
        }
        String tag = result.escalated() ? "ESCALADO" : "SLA OK";
        liveAlertsArea.append(String.format(
                "[%s] [%s] %s (%s -> %s): %s%n",
                SHORT_TIME_FMT.format(result.timestamp()),
                tag,
                result.ticketCode(),
                UiTheme.levelShort(result.previousLevel()),
                UiTheme.levelShort(result.newLevel()),
                result.message()
        ));
        liveAlertsArea.setCaretPosition(liveAlertsArea.getDocument().getLength());
        selectTicketById(result.ticketId());
    }

    public void setBusy(boolean busy) {
        this.isBusy = busy;
        newTicketButton.setEnabled(!busy);
        updateActionStates(ticketList.getSelectedValue());
    }

    public void selectTicketById(String ticketId) {
        if (ticketId == null) {
            return;
        }
        for (int i = 0; i < ticketListModel.size(); i++) {
            TicketDTO item = ticketListModel.getElementAt(i);
            if (item.id().equals(ticketId)) {
                ticketList.setSelectedIndex(i);
                ticketList.ensureIndexIsVisible(i);
                renderTicketDossier(item);
                updateActionStates(item);
                return;
            }
        }
        if (!ticketListModel.isEmpty()) {
            ticketList.setSelectedIndex(0);
        } else {
            renderTicketDossier(null);
            updateActionStates(null);
        }
    }

    // ==================== Auxiliares ====================

    private static boolean isActive(TicketDTO ticket) {
        return ticket.status() != TicketStatus.RESOLVED && ticket.status() != TicketStatus.CLOSED;
    }

    private static boolean isCriticalOrNearBreach(TicketDTO ticket, Instant syncInstant) {
        if (ticket.priority() == PriorityLevel.P1_CRITICAL) {
            return true;
        }
        long remaining = SlaTimeFormatter.computeLiveRemainingSeconds(ticket, syncInstant);
        if (remaining <= 0) {
            return true;
        }
        long total = Math.max(1L, Duration.between(ticket.createdAt(), ticket.dueAt()).getSeconds());
        double consumed = (double) (total - remaining) / (double) total;
        double threshold = ticket.priority() != null ? ticket.priority().getAlertThresholdRatio() : 0.75;
        return consumed >= threshold;
    }

    private static final class EscalationHistoryTableModel extends AbstractTableModel {
        private static final String[] COLUMNS = {"Fecha / Hora", "Desde", "Hacia", "Motivo del Escalamiento"};
        private List<EscalationRecord> rows = List.of();

        public void setRecords(List<EscalationRecord> records) {
            this.rows = records != null ? new ArrayList<>(records) : List.of();
            fireTableDataChanged();
        }

        @Override
        public int getRowCount() {
            return rows.size();
        }

        @Override
        public int getColumnCount() {
            return COLUMNS.length;
        }

        @Override
        public String getColumnName(int column) {
            return COLUMNS[column];
        }

        @Override
        public Object getValueAt(int rowIndex, int columnIndex) {
            EscalationRecord rec = rows.get(rowIndex);
            return switch (columnIndex) {
                case 0 -> DATE_TIME_FMT.format(rec.timestamp());
                case 1 -> UiTheme.levelShort(rec.fromLevel());
                case 2 -> UiTheme.levelShort(rec.toLevel());
                case 3 -> rec.reason();
                default -> "";
            };
        }
    }
}
