package pe.edu.unmsm.fisi.servicedesk.presentation.view;

import pe.edu.unmsm.fisi.servicedesk.application.dto.TicketDTO;
import pe.edu.unmsm.fisi.servicedesk.domain.chain.EscalationResult;
import pe.edu.unmsm.fisi.servicedesk.domain.entities.Ticket;
import pe.edu.unmsm.fisi.servicedesk.domain.enums.ImpactLevel;
import pe.edu.unmsm.fisi.servicedesk.domain.enums.PriorityLevel;
import pe.edu.unmsm.fisi.servicedesk.domain.enums.TicketCategory;
import pe.edu.unmsm.fisi.servicedesk.domain.enums.TicketStatus;
import pe.edu.unmsm.fisi.servicedesk.domain.enums.UrgencyLevel;
import pe.edu.unmsm.fisi.servicedesk.domain.factory.CreateTicketData;
import pe.edu.unmsm.fisi.servicedesk.domain.factory.TicketFactory;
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
import javax.swing.DefaultListCellRenderer;
import javax.swing.DefaultListModel;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.ListSelectionModel;
import javax.swing.border.EmptyBorder;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.RenderingHints;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * Portal del Trabajador / Solicitante (Azul #1D4ED8).
 * Enfoque ciudadano/usuario final: reporte guiado con vista previa ITIL,
 * seguimiento visual en 4 pasos y confirmación de solución sin controles técnicos de soporte.
 */
public class RequesterWorkspacePanel extends JPanel {

    private static final Color ROLE_COLOR = UiTheme.rolePrimary(UserRole.REQUESTER);
    private static final Color ROLE_BG = UiTheme.roleLightBg(UserRole.REQUESTER);

    private final DesktopTicketController controller;
    private volatile Instant lastSyncInstant = Instant.now();

    // KPIs
    private final KpiCardPanel activeKpi = new KpiCardPanel("Mis Solicitudes Activas", ROLE_COLOR);
    private final KpiCardPanel inProgressKpi = new KpiCardPanel("En Atención por TI", UiTheme.COLOR_WARNING);
    private final KpiCardPanel readyToConfirmKpi = new KpiCardPanel("Listas para Confirmar", UiTheme.COLOR_SUCCESS);

    // Formulario izquierdo
    private final JTextField titleField = new JTextField();
    private final JTextArea descriptionArea = new JTextArea(4, 20);
    private final JComboBox<TicketCategory> categoryCombo = new JComboBox<>(TicketCategory.values());
    private final JComboBox<ImpactLevel> impactCombo = new JComboBox<>(ImpactLevel.values());
    private final JComboBox<UrgencyLevel> urgencyCombo = new JComboBox<>(UrgencyLevel.values());
    private final BadgeLabel previewPriorityBadge = BadgeLabel.priorityBadge(PriorityLevel.P3_MEDIUM);
    private final JLabel previewSlaLabel = new JLabel();
    private final JCheckBox demoFastCheck = new JCheckBox("Modo demo rápido (SLA en seg)");
    private final JComboBox<Integer> demoSecondsCombo = new JComboBox<>(new Integer[]{10, 20, 30, 60});
    private final JButton submitButton = new JButton("Enviar Reporte de Incidencia");

    // Lista derecha superior
    private final JCheckBox showAllOfficeCheck = new JCheckBox("Ver todas las de mi oficina");
    private final JLabel listCountLabel = new JLabel("0 solicitudes");
    private final DefaultListModel<TicketDTO> ticketListModel = new DefaultListModel<>();
    private final JList<TicketDTO> ticketList = new JList<>(ticketListModel);

    // Seguimiento derecho inferior
    private final JLabel detailCodeTitleLabel = new JLabel("Seleccione una solicitud para ver su progreso");
    private final BadgeLabel detailCategoryBadge = BadgeLabel.custom("—", UiTheme.BG_SUBTLE, UiTheme.TEXT_MUTED);
    private final BadgeLabel detailPriorityBadge = BadgeLabel.custom("—", UiTheme.BG_SUBTLE, UiTheme.TEXT_MUTED);
    private final BadgeLabel detailLevelBadge = BadgeLabel.custom("—", UiTheme.BG_SUBTLE, UiTheme.TEXT_MUTED);
    private final JLabel assignedAgentLabel = new JLabel("Agente asignado: —");
    private final StepProgressPanel stepTracker = new StepProgressPanel();
    private final SlaProgressBar slaProgressBar = new SlaProgressBar();
    private final JTextArea reportedDescriptionArea = new JTextArea(3, 20);

    // Tarjeta de confirmación (solo visible cuando status == RESOLVED)
    private final RoundedCardPanel resolutionCard = new RoundedCardPanel(
            new BorderLayout(8, 8), 12, UiTheme.COLOR_SUCCESS_BG, UiTheme.COLOR_SUCCESS);
    private final JTextArea resolutionNotesArea = new JTextArea(2, 20);
    private final JButton confirmCloseButton = new JButton("Confirmar Solución y Cerrar");
    private final JButton reopenButton = new JButton("Aún falla (Reabrir)");

    public RequesterWorkspacePanel(DesktopTicketController controller) {
        this.controller = Objects.requireNonNull(controller, "controller requerido");
        setLayout(new BorderLayout(10, 10));
        setBackground(UiTheme.BG_CANVAS);
        setBorder(new EmptyBorder(10, 12, 10, 12));

        configureComponents();
        layoutComponents();
        wireEvents();
        refreshItilPreview();
        renderSelectedTicket(null);
    }

    private void configureComponents() {
        titleField.setFont(UiTheme.fontBody());
        titleField.putClientProperty("JTextField.placeholderText", "Ej.: No carga el sistema de trámite documentario");

        descriptionArea.setFont(UiTheme.fontBody());
        descriptionArea.setLineWrap(true);
        descriptionArea.setWrapStyleWord(true);

        categoryCombo.setFont(UiTheme.fontBody());
        categoryCombo.setRenderer(new FriendlyEnumRenderer<TicketCategory>(c -> switch (c) {
            case HARDWARE -> "Hardware (PC, impresora, periféricos)";
            case SOFTWARE -> "Software (Aplicativos, sistemas web/escritorio)";
            case NETWORK -> "Redes (Internet, WiFi, cableado)";
            case ACCESS -> "Accesos (Usuario, clave, permisos)";
        }));

        impactCombo.setFont(UiTheme.fontBody());
        impactCombo.setSelectedItem(ImpactLevel.MEDIUM);
        impactCombo.setRenderer(new FriendlyEnumRenderer<ImpactLevel>(i -> switch (i) {
            case HIGH -> "Alto (Afecta a toda mi área)";
            case MEDIUM -> "Medio (Afecta a varios compañeros)";
            case LOW -> "Bajo (Solo a mi equipo)";
        }));

        urgencyCombo.setFont(UiTheme.fontBody());
        urgencyCombo.setSelectedItem(UrgencyLevel.MEDIUM);
        urgencyCombo.setRenderer(new FriendlyEnumRenderer<UrgencyLevel>(u -> switch (u) {
            case HIGH -> "Alta (No puedo continuar trabajando)";
            case MEDIUM -> "Media (Trabajo con dificultad)";
            case LOW -> "Baja (Puedo esperar atención programada)";
        }));

        previewSlaLabel.setFont(UiTheme.fontBold(12f));
        previewSlaLabel.setForeground(UiTheme.TEXT_PRIMARY);

        demoFastCheck.setFont(UiTheme.fontSmall());
        demoFastCheck.setForeground(UiTheme.TEXT_MUTED);
        demoFastCheck.setOpaque(false);
        demoSecondsCombo.setFont(UiTheme.fontSmall());
        demoSecondsCombo.setSelectedItem(20);
        demoSecondsCombo.setEnabled(false);

        UiTheme.stylePrimaryButton(submitButton, ROLE_COLOR);
        submitButton.setPreferredSize(new Dimension(220, 38));

        showAllOfficeCheck.setFont(UiTheme.fontSmall());
        showAllOfficeCheck.setForeground(UiTheme.TEXT_MUTED);
        showAllOfficeCheck.setOpaque(false);
        showAllOfficeCheck.setSelected(controller.isShowAllForRequester());

        listCountLabel.setFont(UiTheme.fontSmall());
        listCountLabel.setForeground(UiTheme.TEXT_MUTED);

        ticketList.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        ticketList.setCellRenderer(new TicketCardCellRenderer(() -> lastSyncInstant));
        ticketList.setBackground(UiTheme.BG_CANVAS);
        ticketList.setFixedCellHeight(100);

        detailCodeTitleLabel.setFont(UiTheme.fontTitle());
        detailCodeTitleLabel.setForeground(UiTheme.TEXT_PRIMARY);
        assignedAgentLabel.setFont(UiTheme.fontBody());
        assignedAgentLabel.setForeground(UiTheme.TEXT_MUTED);

        reportedDescriptionArea.setEditable(false);
        reportedDescriptionArea.setLineWrap(true);
        reportedDescriptionArea.setWrapStyleWord(true);
        reportedDescriptionArea.setFont(UiTheme.fontBody());
        reportedDescriptionArea.setBackground(UiTheme.BG_SUBTLE);
        reportedDescriptionArea.setForeground(UiTheme.TEXT_PRIMARY);
        reportedDescriptionArea.setBorder(new EmptyBorder(8, 10, 8, 10));

        resolutionNotesArea.setEditable(false);
        resolutionNotesArea.setLineWrap(true);
        resolutionNotesArea.setWrapStyleWord(true);
        resolutionNotesArea.setFont(UiTheme.fontBody());
        resolutionNotesArea.setBackground(Color.WHITE);
        resolutionNotesArea.setForeground(UiTheme.TEXT_PRIMARY);
        resolutionNotesArea.setBorder(new EmptyBorder(6, 8, 6, 8));

        UiTheme.stylePrimaryButton(confirmCloseButton, UiTheme.COLOR_SUCCESS);
        confirmCloseButton.setPreferredSize(new Dimension(220, 36));
        UiTheme.styleDangerButton(reopenButton);
        reopenButton.setPreferredSize(new Dimension(175, 36));
    }

    private void layoutComponents() {
        add(buildBannerPanel(), BorderLayout.NORTH);

        JPanel leftPanel = buildReportFormCard();
        JSplitPane rightSplit = buildRightTrackingSplit();

        JSplitPane mainSplit = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, leftPanel, rightSplit);
        mainSplit.setResizeWeight(0.38);
        mainSplit.setDividerLocation(460);
        mainSplit.setContinuousLayout(true);
        mainSplit.setBorder(null);
        add(mainSplit, BorderLayout.CENTER);
    }

    private JPanel buildBannerPanel() {
        RoundedCardPanel banner = new RoundedCardPanel(new BorderLayout(16, 8), 14, ROLE_BG, ROLE_COLOR) {
            @Override
            protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g2.setColor(ROLE_COLOR);
                    g2.fillRoundRect(1, 6, 6, getHeight() - 12, 6, 6);
                } finally {
                    g2.dispose();
                }
            }
        };
        banner.setBorder(new EmptyBorder(12, 18, 12, 16));

        JPanel leftInfo = new JPanel();
        leftInfo.setLayout(new BoxLayout(leftInfo, BoxLayout.Y_AXIS));
        leftInfo.setOpaque(false);

        BadgeLabel roleTag = BadgeLabel.custom(UiTheme.roleShortTag(UserRole.REQUESTER), ROLE_COLOR, Color.WHITE);
        roleTag.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel title = new JLabel(UiTheme.roleTitle(UserRole.REQUESTER));
        title.setFont(UiTheme.fontTitle());
        title.setForeground(UiTheme.TEXT_PRIMARY);
        title.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel objective = new JLabel(UiTheme.roleObjective(UserRole.REQUESTER));
        objective.setFont(UiTheme.fontSubtitle());
        objective.setForeground(UiTheme.TEXT_MUTED);
        objective.setAlignmentX(Component.LEFT_ALIGNMENT);

        leftInfo.add(roleTag);
        leftInfo.add(Box.createVerticalStrut(4));
        leftInfo.add(title);
        leftInfo.add(Box.createVerticalStrut(2));
        leftInfo.add(objective);

        JPanel kpiRow = new JPanel(new GridLayout(1, 3, 10, 0));
        kpiRow.setOpaque(false);
        kpiRow.add(activeKpi);
        kpiRow.add(inProgressKpi);
        kpiRow.add(readyToConfirmKpi);

        banner.add(leftInfo, BorderLayout.CENTER);
        banner.add(kpiRow, BorderLayout.EAST);
        return banner;
    }

    private JPanel buildReportFormCard() {
        RoundedCardPanel card = new RoundedCardPanel(new BorderLayout(0, 10));

        JPanel header = new JPanel(new BorderLayout(0, 2));
        header.setOpaque(false);
        JLabel formTitle = new JLabel("Reportar un Problema de TI");
        formTitle.setFont(UiTheme.fontSection());
        formTitle.setForeground(ROLE_COLOR);
        JLabel formHint = new JLabel("Cuéntanos qué sucede para asignarte al especialista adecuado.");
        formHint.setFont(UiTheme.fontSmall());
        formHint.setForeground(UiTheme.TEXT_MUTED);
        header.add(formTitle, BorderLayout.NORTH);
        header.add(formHint, BorderLayout.SOUTH);
        card.add(header, BorderLayout.NORTH);

        JPanel form = new JPanel(new GridBagLayout());
        form.setOpaque(false);
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(4, 2, 4, 2);
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.anchor = GridBagConstraints.NORTHWEST;
        gbc.weightx = 1.0;

        int row = 0;
        gbc.gridx = 0;
        gbc.gridy = row++;
        form.add(fieldLabel("¿Qué problema presentas? (Título) *"), gbc);

        gbc.gridy = row++;
        form.add(titleField, gbc);

        gbc.gridy = row++;
        form.add(fieldLabel("Detalle del incidente (Descripción) *"), gbc);

        gbc.gridy = row++;
        gbc.weighty = 0.45;
        gbc.fill = GridBagConstraints.BOTH;
        JScrollPane descScroll = new JScrollPane(descriptionArea);
        descScroll.setPreferredSize(new Dimension(280, 96));
        form.add(descScroll, gbc);

        gbc.weighty = 0.0;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.gridy = row++;
        form.add(fieldLabel("Categoría del servicio afectado"), gbc);

        gbc.gridy = row++;
        form.add(categoryCombo, gbc);

        gbc.gridy = row++;
        form.add(fieldLabel("¿A cuántas personas afecta? (Impacto)"), gbc);

        gbc.gridy = row++;
        form.add(impactCombo, gbc);

        gbc.gridy = row++;
        form.add(fieldLabel("¿Qué tan urgente es? (Urgencia)"), gbc);

        gbc.gridy = row++;
        form.add(urgencyCombo, gbc);

        // Vista previa ITIL
        RoundedCardPanel itilCard = new RoundedCardPanel(
                new BorderLayout(6, 4), 10, ROLE_BG, new Color(191, 219, 254));
        itilCard.setBorder(new EmptyBorder(8, 12, 8, 12));
        JPanel itilTop = new JPanel(new BorderLayout());
        itilTop.setOpaque(false);
        JLabel itilTitle = new JLabel("Vista Previa ITIL");
        itilTitle.setFont(UiTheme.fontBold(12f));
        itilTitle.setForeground(ROLE_COLOR);
        itilTop.add(itilTitle, BorderLayout.WEST);
        itilTop.add(previewPriorityBadge, BorderLayout.EAST);
        itilCard.add(itilTop, BorderLayout.NORTH);
        itilCard.add(previewSlaLabel, BorderLayout.SOUTH);

        gbc.gridy = row++;
        gbc.insets = new Insets(8, 2, 4, 2);
        form.add(itilCard, gbc);

        // Panel discreto modo demo
        JPanel demoPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        demoPanel.setOpaque(false);
        demoPanel.add(demoFastCheck);
        demoPanel.add(demoSecondsCombo);
        gbc.gridy = row++;
        gbc.insets = new Insets(2, 0, 4, 0);
        form.add(demoPanel, gbc);

        gbc.gridy = row;
        gbc.insets = new Insets(6, 2, 2, 2);
        form.add(submitButton, gbc);

        JScrollPane formScroll = new JScrollPane(form);
        formScroll.setBorder(null);
        formScroll.setOpaque(false);
        formScroll.getViewport().setOpaque(false);
        card.add(formScroll, BorderLayout.CENTER);
        return card;
    }

    private JSplitPane buildRightTrackingSplit() {
        // Arriba: Lista de solicitudes
        RoundedCardPanel listCard = new RoundedCardPanel(new BorderLayout(0, 8));
        JPanel listHeader = new JPanel(new BorderLayout(8, 0));
        listHeader.setOpaque(false);

        JPanel titleLeft = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        titleLeft.setOpaque(false);
        JLabel listTitle = new JLabel("Mis Solicitudes");
        listTitle.setFont(UiTheme.fontSection());
        listTitle.setForeground(UiTheme.TEXT_PRIMARY);
        titleLeft.add(listTitle);
        titleLeft.add(listCountLabel);

        listHeader.add(titleLeft, BorderLayout.WEST);
        listHeader.add(showAllOfficeCheck, BorderLayout.EAST);
        listCard.add(listHeader, BorderLayout.NORTH);

        JScrollPane listScroll = new JScrollPane(ticketList);
        listScroll.setBorder(BorderFactory.createLineBorder(UiTheme.BORDER_SUBTLE));
        listCard.add(listScroll, BorderLayout.CENTER);

        // Abajo: Panel de seguimiento visual
        RoundedCardPanel trackingCard = buildTrackingPanel();

        JSplitPane rightSplit = new JSplitPane(JSplitPane.VERTICAL_SPLIT, listCard, trackingCard);
        rightSplit.setResizeWeight(0.46);
        rightSplit.setDividerLocation(270);
        rightSplit.setContinuousLayout(true);
        rightSplit.setBorder(null);
        return rightSplit;
    }

    private RoundedCardPanel buildTrackingPanel() {
        RoundedCardPanel card = new RoundedCardPanel(new BorderLayout(0, 10));

        // Cabecera del ticket seleccionado
        JPanel topHeader = new JPanel(new BorderLayout(8, 4));
        topHeader.setOpaque(false);

        JPanel badgeBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        badgeBar.setOpaque(false);
        badgeBar.add(detailCategoryBadge);
        badgeBar.add(detailPriorityBadge);
        badgeBar.add(detailLevelBadge);

        topHeader.add(detailCodeTitleLabel, BorderLayout.NORTH);
        topHeader.add(badgeBar, BorderLayout.WEST);
        topHeader.add(assignedAgentLabel, BorderLayout.EAST);

        // Cuerpo de seguimiento
        JPanel centerBody = new JPanel();
        centerBody.setLayout(new BoxLayout(centerBody, BoxLayout.Y_AXIS));
        centerBody.setOpaque(false);

        stepTracker.setAlignmentX(Component.LEFT_ALIGNMENT);
        slaProgressBar.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel descHeader = new JLabel("Descripción reportada:");
        descHeader.setFont(UiTheme.fontBold(12f));
        descHeader.setForeground(UiTheme.TEXT_MUTED);
        descHeader.setAlignmentX(Component.LEFT_ALIGNMENT);

        JScrollPane descScroll = new JScrollPane(reportedDescriptionArea);
        descScroll.setBorder(BorderFactory.createLineBorder(UiTheme.BORDER_SUBTLE));
        descScroll.setAlignmentX(Component.LEFT_ALIGNMENT);
        descScroll.setPreferredSize(new Dimension(400, 68));
        descScroll.setMaximumSize(new Dimension(Integer.MAX_VALUE, 90));

        centerBody.add(stepTracker);
        centerBody.add(Box.createVerticalStrut(8));
        centerBody.add(slaProgressBar);
        centerBody.add(Box.createVerticalStrut(10));
        centerBody.add(descHeader);
        centerBody.add(Box.createVerticalStrut(4));
        centerBody.add(descScroll);

        // Tarjeta verde de confirmación de solución
        JLabel resTitle = new JLabel("¡Solución lista! Confirma si tu problema fue resuelto");
        resTitle.setFont(UiTheme.fontBold(13.5f));
        resTitle.setForeground(UiTheme.COLOR_SUCCESS);

        JScrollPane notesScroll = new JScrollPane(resolutionNotesArea);
        notesScroll.setBorder(BorderFactory.createLineBorder(new Color(134, 239, 172)));
        notesScroll.setPreferredSize(new Dimension(400, 52));

        JPanel resActions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        resActions.setOpaque(false);
        resActions.add(reopenButton);
        resActions.add(confirmCloseButton);

        resolutionCard.add(resTitle, BorderLayout.NORTH);
        resolutionCard.add(notesScroll, BorderLayout.CENTER);
        resolutionCard.add(resActions, BorderLayout.SOUTH);
        resolutionCard.setVisible(false);

        card.add(topHeader, BorderLayout.NORTH);
        card.add(centerBody, BorderLayout.CENTER);
        card.add(resolutionCard, BorderLayout.SOUTH);
        return card;
    }

    private void wireEvents() {
        categoryCombo.addActionListener(e -> refreshItilPreview());
        impactCombo.addActionListener(e -> refreshItilPreview());
        urgencyCombo.addActionListener(e -> refreshItilPreview());
        demoFastCheck.addActionListener(e -> {
            demoSecondsCombo.setEnabled(demoFastCheck.isSelected());
            refreshItilPreview();
        });
        demoSecondsCombo.addActionListener(e -> refreshItilPreview());

        submitButton.addActionListener(e -> onSubmitReport());

        showAllOfficeCheck.addActionListener(e ->
                controller.setShowAllForRequester(showAllOfficeCheck.isSelected()));

        ticketList.addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                renderSelectedTicket(ticketList.getSelectedValue());
            }
        });

        confirmCloseButton.addActionListener(e -> {
            TicketDTO selected = ticketList.getSelectedValue();
            if (selected != null && selected.status() == TicketStatus.RESOLVED) {
                controller.closeTicket(selected.id());
            }
        });

        reopenButton.addActionListener(e -> {
            TicketDTO selected = ticketList.getSelectedValue();
            if (selected != null && selected.status() == TicketStatus.RESOLVED) {
                controller.reopenTicket(selected.id());
            }
        });
    }

    private void refreshItilPreview() {
        TicketCategory category = (TicketCategory) categoryCombo.getSelectedItem();
        ImpactLevel impact = (ImpactLevel) impactCombo.getSelectedItem();
        UrgencyLevel urgency = (UrgencyLevel) urgencyCombo.getSelectedItem();
        if (category == null || impact == null || urgency == null) {
            return;
        }
        PriorityLevel priority = TicketFactory.resolvePriority(impact, urgency);
        previewPriorityBadge.setBadge(
                UiTheme.priorityLabel(priority),
                UiTheme.priorityBg(priority),
                UiTheme.priorityColor(priority)
        );
        Ticket template = TicketFactory.forCategory(category).createTicket(
                new CreateTicketData("Preview", "Preview", category, impact, urgency, "preview", null),
                Instant.EPOCH,
                0
        );
        double slaHours = template.calculateDefaultSlaHours();
        if (demoFastCheck.isSelected()) {
            Integer sec = (Integer) demoSecondsCombo.getSelectedItem();
            long simSec = sec != null ? sec : 20L;
            previewSlaLabel.setText("SLA Demo: " + SlaTimeFormatter.formatCompactDuration(simSec)
                    + " (Normal: " + formatHours(slaHours) + ")");
        } else {
            previewSlaLabel.setText("Tiempo estimado de atención SLA: " + formatHours(slaHours));
        }
    }

    private void onSubmitReport() {
        String title = titleField.getText() != null ? titleField.getText().trim() : "";
        String desc = descriptionArea.getText() != null ? descriptionArea.getText().trim() : "";
        if (title.isEmpty()) {
            JOptionPane.showMessageDialog(
                    this,
                    "Por favor, ingresa un título breve para tu reporte.",
                    "Campo obligatorio",
                    JOptionPane.WARNING_MESSAGE
            );
            titleField.requestFocusInWindow();
            return;
        }
        if (desc.isEmpty()) {
            JOptionPane.showMessageDialog(
                    this,
                    "Por favor, describe el problema que estás experimentando.",
                    "Campo obligatorio",
                    JOptionPane.WARNING_MESSAGE
            );
            descriptionArea.requestFocusInWindow();
            return;
        }
        Long simSeconds = null;
        if (demoFastCheck.isSelected()) {
            Integer val = (Integer) demoSecondsCombo.getSelectedItem();
            simSeconds = val != null ? val.longValue() : 20L;
        }
        controller.createTicket(
                title,
                desc,
                (TicketCategory) categoryCombo.getSelectedItem(),
                (ImpactLevel) impactCombo.getSelectedItem(),
                (UrgencyLevel) urgencyCombo.getSelectedItem(),
                simSeconds
        );
    }

    private void renderSelectedTicket(TicketDTO ticket) {
        if (ticket == null) {
            detailCodeTitleLabel.setText("Seleccione una solicitud para ver su progreso");
            detailCategoryBadge.setBadge("—", UiTheme.BG_SUBTLE, UiTheme.TEXT_MUTED);
            detailPriorityBadge.setBadge("—", UiTheme.BG_SUBTLE, UiTheme.TEXT_MUTED);
            detailLevelBadge.setBadge("—", UiTheme.BG_SUBTLE, UiTheme.TEXT_MUTED);
            assignedAgentLabel.setText("Agente asignado: —");
            stepTracker.setTicket(null);
            slaProgressBar.clear();
            reportedDescriptionArea.setText("Haga clic en cualquiera de sus solicitudes de la lista para visualizar su avance paso a paso.");
            resolutionCard.setVisible(false);
            confirmCloseButton.setEnabled(false);
            reopenButton.setEnabled(false);
            revalidate();
            repaint();
            return;
        }

        detailCodeTitleLabel.setText(ticket.code() + " · " + ticket.title());
        detailCategoryBadge.setBadge(UiTheme.categoryLabel(ticket.category()), UiTheme.BG_SUBTLE, UiTheme.TEXT_PRIMARY);
        detailPriorityBadge.setBadge(
                UiTheme.priorityLabel(ticket.priority()),
                UiTheme.priorityBg(ticket.priority()),
                UiTheme.priorityColor(ticket.priority())
        );
        detailLevelBadge.setBadge(
                "Atiende " + UiTheme.levelShort(ticket.currentLevel()),
                UiTheme.levelBg(ticket.currentLevel()),
                UiTheme.levelColor(ticket.currentLevel())
        );

        String agentText = ticket.assignedAgent() != null && !ticket.assignedAgent().isBlank()
                ? ticket.assignedAgent() + " (" + UiTheme.levelShort(ticket.currentLevel()) + ")"
                : "En espera de técnico (" + UiTheme.levelShort(ticket.currentLevel()) + ")";
        assignedAgentLabel.setText("Agente asignado: " + agentText);

        stepTracker.setTicket(ticket);
        slaProgressBar.updateState(ticket, lastSyncInstant);
        reportedDescriptionArea.setText(ticket.description());
        reportedDescriptionArea.setCaretPosition(0);

        boolean resolved = ticket.status() == TicketStatus.RESOLVED;
        resolutionCard.setVisible(resolved);
        confirmCloseButton.setEnabled(resolved);
        reopenButton.setEnabled(resolved);
        if (resolved) {
            String notes = ticket.resolutionNotes() != null && !ticket.resolutionNotes().isBlank()
                    ? ticket.resolutionNotes()
                    : "El equipo técnico registró la atención como completada.";
            resolutionNotesArea.setText("Notas del especialista: " + notes);
            resolutionNotesArea.setCaretPosition(0);
        }
        revalidate();
        repaint();
    }

    // ==================== API Pública para MainDashboardFrame ====================

    public void updateTickets(List<TicketDTO> visibleTickets, List<TicketDTO> allTickets, Instant syncInstant) {
        this.lastSyncInstant = syncInstant != null ? syncInstant : Instant.now();
        List<TicketDTO> list = visibleTickets != null ? visibleTickets : List.of();

        String selectedId = ticketList.getSelectedValue() != null ? ticketList.getSelectedValue().id() : null;
        ticketListModel.clear();
        for (TicketDTO t : list) {
            ticketListModel.addElement(t);
        }

        long activeCount = list.stream().filter(t -> t.status() != TicketStatus.CLOSED).count();
        long inAttentionCount = list.stream()
                .filter(t -> t.status() == TicketStatus.IN_PROGRESS || t.status() == TicketStatus.ESCALATED)
                .count();
        long resolvedCount = list.stream().filter(t -> t.status() == TicketStatus.RESOLVED).count();

        activeKpi.setValue(String.valueOf(activeCount));
        inProgressKpi.setValue(String.valueOf(inAttentionCount));
        readyToConfirmKpi.setValue(String.valueOf(resolvedCount));
        listCountLabel.setText(list.size() + (list.size() == 1 ? " solicitud" : " solicitudes"));

        showAllOfficeCheck.setSelected(controller.isShowAllForRequester());

        if (selectedId != null) {
            selectTicketById(selectedId);
        } else if (!list.isEmpty()) {
            ticketList.setSelectedIndex(0);
        } else {
            renderSelectedTicket(null);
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
        // El Portal del Trabajador omite alertas técnicas de consola;
        // actualiza el progreso si la alerta corresponde a la solicitud visible.
        if (event == null) {
            return;
        }
        TicketDTO selected = ticketList.getSelectedValue();
        if (selected != null && selected.id().equals(event.ticketId())) {
            slaProgressBar.updateState(selected, lastSyncInstant);
        }
    }

    public void appendEscalationResult(EscalationResult result) {
        if (result != null && result.escalated()) {
            selectTicketById(result.ticketId());
        }
    }

    public void setBusy(boolean busy) {
        submitButton.setEnabled(!busy);
        showAllOfficeCheck.setEnabled(!busy);
        TicketDTO selected = ticketList.getSelectedValue();
        boolean resolved = selected != null && selected.status() == TicketStatus.RESOLVED;
        confirmCloseButton.setEnabled(!busy && resolved);
        reopenButton.setEnabled(!busy && resolved);
    }

    public void clearRegistrationForm() {
        titleField.setText("");
        descriptionArea.setText("");
        titleField.requestFocusInWindow();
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
                renderSelectedTicket(item);
                return;
            }
        }
        renderSelectedTicket(null);
    }

    // ==================== Auxiliares ====================

    private static JLabel fieldLabel(String text) {
        JLabel label = new JLabel(text);
        label.setFont(UiTheme.fontBold(12f));
        label.setForeground(UiTheme.TEXT_PRIMARY);
        return label;
    }

    private static String formatHours(double hours) {
        if (hours == Math.floor(hours)) {
            return String.format("%.0f horas", hours);
        }
        int whole = (int) hours;
        int min = (int) Math.round((hours - whole) * 60);
        return whole + "h " + min + "m";
    }

    private static final class FriendlyEnumRenderer<T> extends DefaultListCellRenderer {
        private final java.util.function.Function<T, String> mapper;

        private FriendlyEnumRenderer(java.util.function.Function<T, String> mapper) {
            this.mapper = mapper;
        }

        @Override
        @SuppressWarnings("unchecked")
        public Component getListCellRendererComponent(
                JList<?> list, Object value, int index, boolean isSelected, boolean cellHasFocus
        ) {
            JLabel label = (JLabel) super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
            if (value != null) {
                label.setText(mapper.apply((T) value));
            }
            label.setBorder(BorderFactory.createEmptyBorder(2, 4, 2, 4));
            return label;
        }
    }

    /** Barra visual de 4 pasos: 1. Registrado -> 2. En Atención -> 3. Resuelto -> 4. Cerrado. */
    private static final class StepProgressPanel extends JPanel {
        private static final String[] LABELS = {
                "1. Registrado", "2. En Atención", "3. Resuelto", "4. Cerrado"
        };
        private TicketDTO ticket;

        private StepProgressPanel() {
            setOpaque(false);
            setPreferredSize(new Dimension(420, 62));
            setMinimumSize(new Dimension(320, 62));
            setMaximumSize(new Dimension(Integer.MAX_VALUE, 64));
        }

        private void setTicket(TicketDTO ticket) {
            this.ticket = ticket;
            repaint();
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                int w = getWidth();
                int activeStep = resolveStepIndex(ticket);
                boolean escalated = ticket != null && ticket.status() == TicketStatus.ESCALATED;

                int marginX = 56;
                int usableW = Math.max(120, w - marginX * 2);
                int stepGap = usableW / 3;
                int circleY = 20;
                int r = 13;

                // Líneas conectoras
                g2.setStroke(new BasicStroke(3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                for (int i = 0; i < 3; i++) {
                    int x1 = marginX + i * stepGap;
                    int x2 = marginX + (i + 1) * stepGap;
                    boolean completedLine = activeStep > (i + 1);
                    g2.setColor(completedLine ? ROLE_COLOR : UiTheme.BORDER_SUBTLE);
                    g2.drawLine(x1 + r, circleY, x2 - r, circleY);
                }

                // Nodos y etiquetas
                for (int i = 0; i < 4; i++) {
                    int stepNum = i + 1;
                    int cx = marginX + i * stepGap;
                    boolean reached = activeStep >= stepNum;
                    boolean isCurrent = activeStep == stepNum;

                    Color circleBg;
                    if (!reached) {
                        circleBg = UiTheme.BG_SUBTLE;
                    } else if (stepNum >= 3) {
                        circleBg = UiTheme.COLOR_SUCCESS;
                    } else if (isCurrent && escalated) {
                        circleBg = UiTheme.COLOR_WARNING;
                    } else {
                        circleBg = ROLE_COLOR;
                    }

                    g2.setColor(circleBg);
                    g2.fillOval(cx - r, circleY - r, r * 2, r * 2);

                    if (!reached) {
                        g2.setColor(UiTheme.BORDER_SUBTLE);
                        g2.setStroke(new BasicStroke(1.5f));
                        g2.drawOval(cx - r, circleY - r, r * 2, r * 2);
                    }

                    String numText = (activeStep > stepNum || (stepNum == 4 && activeStep == 4)) ? "✓" : String.valueOf(stepNum);
                    g2.setFont(UiTheme.fontBold(11.5f));
                    FontMetrics fmNum = g2.getFontMetrics();
                    g2.setColor(reached ? Color.WHITE : UiTheme.TEXT_MUTED);
                    g2.drawString(numText, cx - fmNum.stringWidth(numText) / 2, circleY + fmNum.getAscent() / 2 - 1);

                    String caption = LABELS[i];
                    if (i == 1 && escalated) {
                        caption = "2. En Atención (Escalado)";
                    } else if (i == 1 && ticket != null && activeStep >= 2) {
                        caption = "2. En Atención (" + UiTheme.levelShort(ticket.currentLevel()) + ")";
                    }
                    g2.setFont(isCurrent ? UiTheme.fontBold(11.5f) : UiTheme.fontSmall());
                    FontMetrics fmCap = g2.getFontMetrics();
                    g2.setColor(reached ? UiTheme.TEXT_PRIMARY : UiTheme.TEXT_MUTED);
                    g2.drawString(caption, cx - fmCap.stringWidth(caption) / 2, circleY + r + 16);
                }
            } finally {
                g2.dispose();
            }
        }

        private static int resolveStepIndex(TicketDTO ticket) {
            if (ticket == null || ticket.status() == null) {
                return 0;
            }
            return switch (ticket.status()) {
                case OPEN -> 1;
                case IN_PROGRESS, ESCALATED -> 2;
                case RESOLVED -> 3;
                case CLOSED -> 4;
            };
        }
    }
}
