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
import pe.edu.unmsm.fisi.servicedesk.presentation.view.components.UiTheme;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.ButtonGroup;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JToggleButton;
import javax.swing.ListSelectionModel;
import javax.swing.SwingConstants;
import javax.swing.border.EmptyBorder;
import javax.swing.event.TableModelEvent;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.RenderingHints;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Centro de Control Global OGTI (Slate #1E293B).
 * Supervisión integral de colas N1/N2/N3, filtros rápidos locales,
 * acciones administrativas y consola Observer TCP en tiempo real.
 */
public class SupervisorWorkspacePanel extends JPanel {

    private static final Color ROLE_COLOR = UiTheme.rolePrimary(UserRole.GLOBAL_VIEW);
    private static final Color ROLE_BG = UiTheme.roleLightBg(UserRole.GLOBAL_VIEW);
    private static final DateTimeFormatter DATE_TIME_FMT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.systemDefault());
    private static final DateTimeFormatter SHORT_TIME_FMT =
            DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault());

    private enum QuickFilter {
        ALL("Todos"),
        N1("Nivel 1"),
        N2("Nivel 2"),
        N3("Nivel 3"),
        ESCALATED("Escalados"),
        CRITICAL_P1("Críticos P1");

        private final String label;

        QuickFilter(String label) {
            this.label = label;
        }
    }

    private final DesktopTicketController controller;
    private final JFrame ownerFrame;

    private List<TicketDTO> cachedAllTickets = List.of();
    private QuickFilter activeFilter = QuickFilter.ALL;
    private volatile Instant lastSyncInstant = Instant.now();
    private boolean isBusy = false;

    // Banner y KPIs
    private final JButton newTicketButton = new JButton("+ Nueva Incidencia");
    private final KpiCardPanel totalActiveKpi = new KpiCardPanel("Activos Totales", ROLE_COLOR);
    private final KpiCardPanel queueN1Kpi = new KpiCardPanel("Cola N1", UiTheme.levelColor(SupportLevel.LEVEL_1));
    private final KpiCardPanel queueN2Kpi = new KpiCardPanel("Cola N2", UiTheme.levelColor(SupportLevel.LEVEL_2));
    private final KpiCardPanel queueN3Kpi = new KpiCardPanel("Cola N3", UiTheme.levelColor(SupportLevel.LEVEL_3));
    private final KpiCardPanel escalatedBreachedKpi = new KpiCardPanel("Escalados / Vencidos", UiTheme.COLOR_DANGER);

    // Filtros rápidos y tabla global
    private final List<JToggleButton> filterButtons = new ArrayList<>();
    private final JLabel tableCountLabel = new JLabel("0 incidencias");
    private final SupervisorTableModel ticketTableModel = new SupervisorTableModel();
    private final JTable ticketTable = new JTable(ticketTableModel);

    // Botones de supervisión
    private final JButton takeButton = new JButton("Tomar");
    private final JButton escalateButton = new JButton("Escalar");
    private final JButton resolveButton = new JButton("Resolver");
    private final JButton closeButton = new JButton("Confirmar Cierre");
    private final JButton reopenButton = new JButton("Reabrir");
    private final JButton verifySlaButton = new JButton("Verificar SLA");
    private final JButton simulateExpireButton = new JButton("Simular Vencimiento");

    // Split inferior: Detalle + Historial (izq) | Consola Observer (der)
    private final SlaProgressBar detailSlaBar = new SlaProgressBar();
    private final JTextArea detailTextArea = new JTextArea(4, 30);
    private final EscalationHistoryTableModel historyTableModel = new EscalationHistoryTableModel();
    private final JTable historyTable = new JTable(historyTableModel);
    private final JTextArea observerConsoleArea = new JTextArea(8, 36);
    private final JButton clearConsoleButton = new JButton("Limpiar consola");

    public SupervisorWorkspacePanel(DesktopTicketController controller, JFrame ownerFrame) {
        this.controller = Objects.requireNonNull(controller, "controller requerido");
        this.ownerFrame = ownerFrame;

        setLayout(new BorderLayout(10, 10));
        setBackground(UiTheme.BG_CANVAS);
        setBorder(new EmptyBorder(10, 12, 10, 12));

        configureComponents();
        layoutComponents();
        wireEvents();
        renderSelectedDetails(null);
        updateActionButtons(null);
    }

    private void configureComponents() {
        UiTheme.stylePrimaryButton(newTicketButton, ROLE_COLOR);
        newTicketButton.setPreferredSize(new Dimension(175, 36));

        tableCountLabel.setFont(UiTheme.fontSmall());
        tableCountLabel.setForeground(UiTheme.TEXT_MUTED);

        ticketTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        ticketTable.setRowHeight(30);
        ticketTable.setAutoCreateRowSorter(false);
        ticketTable.getTableHeader().setReorderingAllowed(false);
        ticketTable.getTableHeader().setFont(UiTheme.fontBold(12f));
        ticketTable.setFont(UiTheme.fontBody());
        ticketTable.setShowHorizontalLines(true);
        ticketTable.setGridColor(UiTheme.BORDER_SUBTLE);

        SupervisorCellRenderer renderer = new SupervisorCellRenderer();
        for (int i = 0; i < ticketTable.getColumnCount(); i++) {
            ticketTable.getColumnModel().getColumn(i).setCellRenderer(renderer);
        }
        int[] widths = {95, 250, 95, 105, 115, 70, 130, 135};
        for (int i = 0; i < widths.length; i++) {
            ticketTable.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        }

        UiTheme.stylePrimaryButton(takeButton, UiTheme.levelColor(SupportLevel.LEVEL_1));
        UiTheme.stylePrimaryButton(escalateButton, UiTheme.COLOR_WARNING);
        UiTheme.stylePrimaryButton(resolveButton, UiTheme.COLOR_SUCCESS);
        UiTheme.stylePrimaryButton(closeButton, ROLE_COLOR);
        UiTheme.styleDangerButton(reopenButton);
        UiTheme.styleSecondaryButton(verifySlaButton);
        UiTheme.styleSecondaryButton(simulateExpireButton);

        detailTextArea.setEditable(false);
        detailTextArea.setLineWrap(true);
        detailTextArea.setWrapStyleWord(true);
        detailTextArea.setFont(UiTheme.fontBody());
        detailTextArea.setBackground(UiTheme.BG_SUBTLE);
        detailTextArea.setForeground(UiTheme.TEXT_PRIMARY);
        detailTextArea.setBorder(new EmptyBorder(6, 8, 6, 8));

        historyTable.setRowHeight(24);
        historyTable.getTableHeader().setReorderingAllowed(false);

        observerConsoleArea.setEditable(false);
        observerConsoleArea.setFont(UiTheme.fontMono(12f));
        observerConsoleArea.setBackground(UiTheme.CONSOLE_BG);
        observerConsoleArea.setForeground(UiTheme.CONSOLE_FG);
        observerConsoleArea.setBorder(new EmptyBorder(8, 10, 8, 10));
        observerConsoleArea.setText("[" + SHORT_TIME_FMT.format(Instant.now())
                + "] Consola Observer TCP conectada. Monitoreando eventos SLA en tiempo real...\n");

        UiTheme.styleSecondaryButton(clearConsoleButton);
        clearConsoleButton.setFont(UiTheme.fontSmall());
    }

    private void layoutComponents() {
        // Norte: Banner + 5 KPIs globales
        JPanel northPanel = new JPanel(new BorderLayout(0, 8));
        northPanel.setOpaque(false);

        RoundedCardPanel banner = new RoundedCardPanel(new BorderLayout(12, 6), 14, ROLE_BG, ROLE_COLOR) {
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

        JPanel bannerLeft = new JPanel();
        bannerLeft.setLayout(new BoxLayout(bannerLeft, BoxLayout.Y_AXIS));
        bannerLeft.setOpaque(false);

        BadgeLabel roleTag = BadgeLabel.custom(UiTheme.roleShortTag(UserRole.GLOBAL_VIEW), ROLE_COLOR, Color.WHITE);
        roleTag.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel title = new JLabel(UiTheme.roleTitle(UserRole.GLOBAL_VIEW));
        title.setFont(UiTheme.fontTitle());
        title.setForeground(UiTheme.TEXT_PRIMARY);
        title.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel objective = new JLabel(UiTheme.roleObjective(UserRole.GLOBAL_VIEW));
        objective.setFont(UiTheme.fontSubtitle());
        objective.setForeground(UiTheme.TEXT_MUTED);
        objective.setAlignmentX(Component.LEFT_ALIGNMENT);

        bannerLeft.add(roleTag);
        bannerLeft.add(Box.createVerticalStrut(4));
        bannerLeft.add(title);
        bannerLeft.add(Box.createVerticalStrut(2));
        bannerLeft.add(objective);

        JPanel bannerRight = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 8));
        bannerRight.setOpaque(false);
        bannerRight.add(newTicketButton);

        banner.add(bannerLeft, BorderLayout.CENTER);
        banner.add(bannerRight, BorderLayout.EAST);

        JPanel kpiGrid = new JPanel(new GridLayout(1, 5, 10, 0));
        kpiGrid.setOpaque(false);
        kpiGrid.add(totalActiveKpi);
        kpiGrid.add(queueN1Kpi);
        kpiGrid.add(queueN2Kpi);
        kpiGrid.add(queueN3Kpi);
        kpiGrid.add(escalatedBreachedKpi);

        northPanel.add(banner, BorderLayout.NORTH);
        northPanel.add(kpiGrid, BorderLayout.SOUTH);
        add(northPanel, BorderLayout.NORTH);

        // Centro: Tabla + Filtros rápidos + Botones supervisión | Split inferior: Detalle + Observer
        RoundedCardPanel topTableCard = buildTableCard();
        JSplitPane bottomSplit = buildBottomSplit();

        JSplitPane mainVerticalSplit = new JSplitPane(JSplitPane.VERTICAL_SPLIT, topTableCard, bottomSplit);
        mainVerticalSplit.setResizeWeight(0.56);
        mainVerticalSplit.setDividerLocation(340);
        mainVerticalSplit.setContinuousLayout(true);
        mainVerticalSplit.setBorder(null);
        add(mainVerticalSplit, BorderLayout.CENTER);
    }

    private RoundedCardPanel buildTableCard() {
        RoundedCardPanel card = new RoundedCardPanel(new BorderLayout(0, 8));

        // Barra superior de filtros rápidos
        JPanel filterBar = new JPanel(new BorderLayout(8, 0));
        filterBar.setOpaque(false);

        JPanel filterGroupPanel = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        filterGroupPanel.setOpaque(false);

        JLabel filterCaption = new JLabel("Vista rápida:");
        filterCaption.setFont(UiTheme.fontBold(12f));
        filterCaption.setForeground(UiTheme.TEXT_MUTED);
        filterGroupPanel.add(filterCaption);

        ButtonGroup group = new ButtonGroup();
        for (QuickFilter f : QuickFilter.values()) {
            JToggleButton btn = new JToggleButton(f.label);
            styleFilterButton(btn, f == activeFilter);
            btn.addActionListener(e -> {
                this.activeFilter = f;
                updateFilterButtonStyles(btn);
                applyFilterAndRefreshTable();
            });
            group.add(btn);
            filterButtons.add(btn);
            filterGroupPanel.add(btn);
        }

        filterBar.add(filterGroupPanel, BorderLayout.WEST);
        filterBar.add(tableCountLabel, BorderLayout.EAST);

        JScrollPane tableScroll = new JScrollPane(ticketTable);
        tableScroll.setBorder(BorderFactory.createLineBorder(UiTheme.BORDER_SUBTLE));

        // Barra inferior de acciones de supervisión
        JPanel actionsBar = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        actionsBar.setOpaque(false);
        actionsBar.add(takeButton);
        actionsBar.add(escalateButton);
        actionsBar.add(resolveButton);
        actionsBar.add(closeButton);
        actionsBar.add(reopenButton);
        actionsBar.add(Box.createHorizontalStrut(8));
        actionsBar.add(verifySlaButton);
        actionsBar.add(simulateExpireButton);

        card.add(filterBar, BorderLayout.NORTH);
        card.add(tableScroll, BorderLayout.CENTER);
        card.add(actionsBar, BorderLayout.SOUTH);
        return card;
    }

    private JSplitPane buildBottomSplit() {
        // Izquierda: Detalle + Historial
        RoundedCardPanel detailCard = new RoundedCardPanel(new BorderLayout(0, 8));

        JPanel detailTop = new JPanel(new BorderLayout(0, 6));
        detailTop.setOpaque(false);
        JLabel detailHeading = new JLabel("Detalle Técnico e Historial de Escalamientos");
        detailHeading.setFont(UiTheme.fontSection());
        detailHeading.setForeground(UiTheme.TEXT_PRIMARY);
        detailTop.add(detailHeading, BorderLayout.NORTH);
        detailTop.add(detailSlaBar, BorderLayout.SOUTH);

        JScrollPane detailScroll = new JScrollPane(detailTextArea);
        detailScroll.setBorder(BorderFactory.createLineBorder(UiTheme.BORDER_SUBTLE));
        detailScroll.setPreferredSize(new Dimension(420, 88));

        JScrollPane historyScroll = new JScrollPane(historyTable);
        historyScroll.setBorder(BorderFactory.createLineBorder(UiTheme.BORDER_SUBTLE));
        historyScroll.setPreferredSize(new Dimension(420, 90));

        JSplitPane innerSplit = new JSplitPane(JSplitPane.VERTICAL_SPLIT, detailScroll, historyScroll);
        innerSplit.setResizeWeight(0.55);
        innerSplit.setContinuousLayout(true);
        innerSplit.setBorder(null);

        detailCard.add(detailTop, BorderLayout.NORTH);
        detailCard.add(innerSplit, BorderLayout.CENTER);

        // Derecha: Consola Observer TCP en Tiempo Real
        RoundedCardPanel consoleCard = new RoundedCardPanel(new BorderLayout(0, 8), 14, UiTheme.CONSOLE_BG, ROLE_COLOR);

        JPanel consoleHeader = new JPanel(new BorderLayout());
        consoleHeader.setOpaque(false);
        JLabel consoleTitle = new JLabel("Consola Observer TCP en Tiempo Real (Eventos SLA & Escalamientos)");
        consoleTitle.setFont(UiTheme.fontBold(13f));
        consoleTitle.setForeground(Color.WHITE);

        BadgeLabel livePill = BadgeLabel.custom("LIVE TCP PUSH", UiTheme.COLOR_SUCCESS, Color.WHITE);
        JPanel consoleRight = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        consoleRight.setOpaque(false);
        consoleRight.add(livePill);
        consoleRight.add(clearConsoleButton);

        consoleHeader.add(consoleTitle, BorderLayout.WEST);
        consoleHeader.add(consoleRight, BorderLayout.EAST);

        JScrollPane consoleScroll = new JScrollPane(observerConsoleArea);
        consoleScroll.setBorder(BorderFactory.createLineBorder(new Color(51, 65, 85)));

        consoleCard.add(consoleHeader, BorderLayout.NORTH);
        consoleCard.add(consoleScroll, BorderLayout.CENTER);

        JSplitPane bottomSplit = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, detailCard, consoleCard);
        bottomSplit.setResizeWeight(0.52);
        bottomSplit.setContinuousLayout(true);
        bottomSplit.setBorder(null);
        return bottomSplit;
    }

    private void wireEvents() {
        newTicketButton.addActionListener(e -> {
            CreateTicketModalDialog dialog = new CreateTicketModalDialog(ownerFrame, controller);
            dialog.setVisible(true);
        });

        ticketTable.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) {
                TicketDTO selected = getSelectedTicket();
                renderSelectedDetails(selected);
                updateActionButtons(selected);
            }
        });

        takeButton.addActionListener(e -> {
            TicketDTO selected = getSelectedTicket();
            if (selected != null) {
                controller.takeTicket(selected.id());
            }
        });

        escalateButton.addActionListener(e -> {
            TicketDTO selected = getSelectedTicket();
            if (selected == null) {
                return;
            }
            String reason = JOptionPane.showInputDialog(
                    this,
                    "Ingrese el motivo de escalamiento para " + selected.code() + ":",
                    "Escalar Incidencia",
                    JOptionPane.QUESTION_MESSAGE
            );
            if (reason != null && !reason.isBlank()) {
                controller.manualEscalate(selected.id(), reason);
            }
        });

        resolveButton.addActionListener(e -> {
            TicketDTO selected = getSelectedTicket();
            if (selected == null) {
                return;
            }
            String notes = JOptionPane.showInputDialog(
                    this,
                    "Ingrese las notas de solución técnica para " + selected.code() + ":",
                    "Resolver Incidencia",
                    JOptionPane.QUESTION_MESSAGE
            );
            if (notes != null && !notes.isBlank()) {
                controller.resolveTicket(selected.id(), notes);
            }
        });

        closeButton.addActionListener(e -> {
            TicketDTO selected = getSelectedTicket();
            if (selected != null) {
                controller.closeTicket(selected.id());
            }
        });

        reopenButton.addActionListener(e -> {
            TicketDTO selected = getSelectedTicket();
            if (selected != null) {
                controller.reopenTicket(selected.id());
            }
        });

        verifySlaButton.addActionListener(e -> {
            TicketDTO selected = getSelectedTicket();
            if (selected != null) {
                controller.verifySla(selected.id());
            }
        });

        simulateExpireButton.addActionListener(e -> {
            TicketDTO selected = getSelectedTicket();
            if (selected != null) {
                controller.simulateSlaExpiration(selected.id());
            }
        });

        clearConsoleButton.addActionListener(e -> observerConsoleArea.setText(""));
    }

    private void applyFilterAndRefreshTable() {
        String previousId = getSelectedTicket() != null ? getSelectedTicket().id() : null;
        List<TicketDTO> filtered = cachedAllTickets.stream()
                .filter(this::matchesActiveFilter)
                .toList();
        ticketTableModel.setTickets(filtered, lastSyncInstant);
        tableCountLabel.setText("Mostrando " + filtered.size() + " de " + cachedAllTickets.size() + " incidencias");

        if (previousId != null) {
            selectTicketById(previousId);
        } else if (!filtered.isEmpty()) {
            ticketTable.setRowSelectionInterval(0, 0);
        } else {
            renderSelectedDetails(null);
            updateActionButtons(null);
        }
    }

    private boolean matchesActiveFilter(TicketDTO ticket) {
        return switch (activeFilter) {
            case ALL -> true;
            case N1 -> ticket.currentLevel() == SupportLevel.LEVEL_1;
            case N2 -> ticket.currentLevel() == SupportLevel.LEVEL_2;
            case N3 -> ticket.currentLevel() == SupportLevel.LEVEL_3;
            case ESCALATED -> ticket.status() == TicketStatus.ESCALATED
                    || (ticket.escalationHistory() != null && !ticket.escalationHistory().isEmpty());
            case CRITICAL_P1 -> ticket.priority() == PriorityLevel.P1_CRITICAL;
        };
    }

    private TicketDTO getSelectedTicket() {
        int row = ticketTable.getSelectedRow();
        if (row < 0) {
            return null;
        }
        int modelRow = ticketTable.convertRowIndexToModel(row);
        return ticketTableModel.getTicketAt(modelRow);
    }

    private void renderSelectedDetails(TicketDTO ticket) {
        if (ticket == null) {
            detailSlaBar.clear();
            detailTextArea.setText("Seleccione una incidencia de la tabla global para inspeccionar su detalle, protocolo e historial.");
            historyTableModel.setRecords(List.of());
            return;
        }

        detailSlaBar.updateState(ticket, lastSyncInstant);
        StringBuilder sb = new StringBuilder();
        sb.append(ticket.code()).append(" · ").append(ticket.title()).append('\n');
        sb.append("Solicitante: ").append(ticket.requesterId())
                .append("  |  Agente: ").append(ticket.assignedAgent() != null ? ticket.assignedAgent() : "Sin asignar")
                .append("  |  Creado: ").append(DATE_TIME_FMT.format(ticket.createdAt()))
                .append("  |  Vence SLA: ").append(DATE_TIME_FMT.format(ticket.dueAt())).append('\n');
        if (ticket.resolutionNotes() != null && !ticket.resolutionNotes().isBlank()) {
            sb.append("Notas de resolución: ").append(ticket.resolutionNotes()).append('\n');
        }
        sb.append("Protocolo: ").append(ticket.supportProtocol()).append('\n');
        sb.append("Descripción: ").append(ticket.description());

        detailTextArea.setText(sb.toString());
        detailTextArea.setCaretPosition(0);
        historyTableModel.setRecords(ticket.escalationHistory());
    }

    private void updateActionButtons(TicketDTO ticket) {
        if (ticket == null || isBusy) {
            boolean enabled = false;
            takeButton.setEnabled(enabled);
            escalateButton.setEnabled(enabled);
            resolveButton.setEnabled(enabled);
            closeButton.setEnabled(enabled);
            reopenButton.setEnabled(enabled);
            verifySlaButton.setEnabled(enabled);
            simulateExpireButton.setEnabled(enabled);
            return;
        }

        TicketStatus status = ticket.status();
        boolean isActive = status != TicketStatus.RESOLVED && status != TicketStatus.CLOSED;
        boolean isResolved = status == TicketStatus.RESOLVED;

        takeButton.setEnabled(isActive);
        escalateButton.setEnabled(isActive && ticket.currentLevel() != SupportLevel.LEVEL_3);
        resolveButton.setEnabled(isActive);
        closeButton.setEnabled(isResolved);
        reopenButton.setEnabled(isResolved);
        verifySlaButton.setEnabled(isActive);
        simulateExpireButton.setEnabled(isActive);
    }

    private void updateKpis(List<TicketDTO> all, Instant syncInstant) {
        long active = all.stream().filter(t -> t.status() != TicketStatus.CLOSED).count();
        long n1 = all.stream().filter(t -> isActive(t) && t.currentLevel() == SupportLevel.LEVEL_1).count();
        long n2 = all.stream().filter(t -> isActive(t) && t.currentLevel() == SupportLevel.LEVEL_2).count();
        long n3 = all.stream().filter(t -> isActive(t) && t.currentLevel() == SupportLevel.LEVEL_3).count();
        long escalatedOrBreached = all.stream()
                .filter(t -> isActive(t) && (t.status() == TicketStatus.ESCALATED
                        || t.slaBreached()
                        || SlaTimeFormatter.computeLiveRemainingSeconds(t, syncInstant) <= 0))
                .count();

        totalActiveKpi.setValue(String.valueOf(active));
        queueN1Kpi.setValue(String.valueOf(n1));
        queueN2Kpi.setValue(String.valueOf(n2));
        queueN3Kpi.setValue(String.valueOf(n3));
        escalatedBreachedKpi.setValue(String.valueOf(escalatedOrBreached));
    }

    // ==================== API Pública para MainDashboardFrame ====================

    public void updateTickets(List<TicketDTO> visibleTickets, List<TicketDTO> allTickets, Instant syncInstant) {
        this.lastSyncInstant = syncInstant != null ? syncInstant : Instant.now();
        List<TicketDTO> source = (allTickets != null && !allTickets.isEmpty())
                ? allTickets
                : (visibleTickets != null ? visibleTickets : List.of());
        this.cachedAllTickets = List.copyOf(source);

        updateKpis(this.cachedAllTickets, this.lastSyncInstant);
        applyFilterAndRefreshTable();
    }

    public void tickSlaTimers() {
        if (ticketTableModel.getRowCount() > 0) {
            ticketTableModel.fireTableColumnUpdated(7);
        }
        TicketDTO selected = getSelectedTicket();
        if (selected != null) {
            detailSlaBar.updateState(selected, lastSyncInstant);
        }
    }

    public void appendSlaAlert(SlaBreachEvent event) {
        if (event == null) {
            return;
        }
        String tag = event.alertType() == SlaAlertType.BREACHED ? "SLA VENCIDO" : "SLA POR VENCER";
        observerConsoleArea.append(String.format(
                "[%s] [%s] %s (%s | %s | %s): %s%n",
                SHORT_TIME_FMT.format(event.detectedAt()),
                tag,
                event.ticketCode(),
                event.priority(),
                UiTheme.levelShort(event.currentLevel()),
                UiTheme.categoryLabel(event.category()),
                event.reason()
        ));
        observerConsoleArea.setCaretPosition(observerConsoleArea.getDocument().getLength());
    }

    public void appendEscalationResult(EscalationResult result) {
        if (result == null) {
            return;
        }
        String prefix = result.escalated() ? "ESCALADO" : "SLA OK";
        observerConsoleArea.append(String.format(
                "[%s] [%s] %s (%s -> %s): %s%n",
                SHORT_TIME_FMT.format(result.timestamp()),
                prefix,
                result.ticketCode(),
                UiTheme.levelShort(result.previousLevel()),
                UiTheme.levelShort(result.newLevel()),
                result.message()
        ));
        observerConsoleArea.setCaretPosition(observerConsoleArea.getDocument().getLength());
        selectTicketById(result.ticketId());
    }

    public void setBusy(boolean busy) {
        this.isBusy = busy;
        newTicketButton.setEnabled(!busy);
        updateActionButtons(getSelectedTicket());
    }

    public void selectTicketById(String ticketId) {
        if (ticketId == null) {
            return;
        }
        for (int i = 0; i < ticketTableModel.getRowCount(); i++) {
            TicketDTO row = ticketTableModel.getTicketAt(i);
            if (row != null && row.id().equals(ticketId)) {
                ticketTable.setRowSelectionInterval(i, i);
                ticketTable.scrollRectToVisible(ticketTable.getCellRect(i, 0, true));
                renderSelectedDetails(row);
                updateActionButtons(row);
                return;
            }
        }
        renderSelectedDetails(null);
        updateActionButtons(null);
    }

    // ==================== Auxiliares ====================

    private static boolean isActive(TicketDTO ticket) {
        return ticket.status() != TicketStatus.RESOLVED && ticket.status() != TicketStatus.CLOSED;
    }

    private void updateFilterButtonStyles(JToggleButton activeBtn) {
        for (JToggleButton btn : filterButtons) {
            styleFilterButton(btn, btn == activeBtn);
        }
    }

    private static void styleFilterButton(JToggleButton btn, boolean selected) {
        btn.setSelected(selected);
        btn.setFocusPainted(false);
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        btn.setFont(UiTheme.fontBold(11.5f));
        btn.putClientProperty("JButton.buttonType", "roundRect");
        if (selected) {
            btn.setBackground(ROLE_COLOR);
            btn.setForeground(Color.WHITE);
            btn.setBorder(BorderFactory.createEmptyBorder(5, 11, 5, 11));
        } else {
            btn.setBackground(Color.WHITE);
            btn.setForeground(UiTheme.TEXT_PRIMARY);
            btn.setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createLineBorder(UiTheme.BORDER_SUBTLE, 1, true),
                    BorderFactory.createEmptyBorder(4, 10, 4, 10)
            ));
        }
    }

    private final class SupervisorTableModel extends AbstractTableModel {
        private static final String[] COLUMNS = {
                "Código", "Título", "Categoría", "Prioridad", "Estado", "Nivel", "Agente", "SLA Restante"
        };
        private List<TicketDTO> rows = List.of();

        public void setTickets(List<TicketDTO> tickets, Instant syncTime) {
            this.rows = tickets != null ? new ArrayList<>(tickets) : List.of();
            lastSyncInstant = syncTime;
            fireTableDataChanged();
        }

        public void fireTableColumnUpdated(int columnIndex) {
            if (!rows.isEmpty()) {
                fireTableChanged(new TableModelEvent(
                        this, 0, rows.size() - 1, columnIndex, TableModelEvent.UPDATE));
            }
        }

        public TicketDTO getTicketAt(int rowIndex) {
            if (rowIndex < 0 || rowIndex >= rows.size()) {
                return null;
            }
            return rows.get(rowIndex);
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
            TicketDTO t = rows.get(rowIndex);
            return switch (columnIndex) {
                case 0 -> t.code();
                case 1 -> t.title();
                case 2 -> UiTheme.categoryLabel(t.category());
                case 3 -> t.priority();
                case 4 -> t.status();
                case 5 -> t.currentLevel();
                case 6 -> t.assignedAgent() != null ? t.assignedAgent() : "—";
                case 7 -> SlaTimeFormatter.formatRemaining(
                        t, SlaTimeFormatter.computeLiveRemainingSeconds(t, lastSyncInstant));
                default -> "";
            };
        }
    }

    private final class SupervisorCellRenderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(
                JTable table, Object value, boolean isSelected, boolean hasFocus, int row, int column
        ) {
            int modelRow = table.convertRowIndexToModel(row);
            TicketDTO ticket = ticketTableModel.getTicketAt(modelRow);

            Color rowBg = computeRowBackground(table, ticket, isSelected);

            // Columnas tipo píldora (Prioridad, Estado, Nivel)
            if (ticket != null && (column == 3 || column == 4 || column == 5)) {
                JPanel wrapper = new JPanel(new FlowLayout(FlowLayout.CENTER, 0, 4));
                wrapper.setOpaque(true);
                wrapper.setBackground(rowBg);
                BadgeLabel badge = switch (column) {
                    case 3 -> BadgeLabel.priorityBadge(ticket.priority());
                    case 4 -> BadgeLabel.statusBadge(ticket.status());
                    case 5 -> BadgeLabel.levelBadge(ticket.currentLevel());
                    default -> BadgeLabel.custom("—", UiTheme.BG_SUBTLE, UiTheme.TEXT_MUTED);
                };
                wrapper.add(badge);
                return wrapper;
            }

            JLabel label = (JLabel) super.getTableCellRendererComponent(
                    table, value, isSelected, hasFocus, row, column);
            label.setBackground(rowBg);
            label.setBorder(new EmptyBorder(0, 8, 0, 8));
            label.setHorizontalAlignment(column == 0 || column == 7 ? SwingConstants.CENTER : SwingConstants.LEFT);

            if (isSelected) {
                label.setForeground(table.getSelectionForeground());
            } else if (column == 0) {
                label.setFont(UiTheme.fontBold(12f));
                label.setForeground(UiTheme.TEXT_PRIMARY);
            } else if (column == 7 && ticket != null) {
                label.setFont(UiTheme.fontBold(12f));
                long remaining = SlaTimeFormatter.computeLiveRemainingSeconds(ticket, lastSyncInstant);
                if (ticket.status() == TicketStatus.RESOLVED || ticket.status() == TicketStatus.CLOSED) {
                    label.setForeground(UiTheme.COLOR_SUCCESS);
                } else if (remaining <= 0) {
                    label.setForeground(UiTheme.COLOR_DANGER);
                } else {
                    label.setForeground(UiTheme.COLOR_SUCCESS);
                }
            } else {
                label.setFont(UiTheme.fontBody());
                label.setForeground(UiTheme.TEXT_PRIMARY);
            }
            return label;
        }

        private Color computeRowBackground(JTable table, TicketDTO ticket, boolean isSelected) {
            if (isSelected) {
                return table.getSelectionBackground();
            }
            if (ticket != null) {
                if (ticket.status() == TicketStatus.ESCALATED) {
                    return new Color(255, 251, 235);
                }
                if (ticket.priority() == PriorityLevel.P1_CRITICAL && isActive(ticket)) {
                    return new Color(254, 242, 242);
                }
            }
            return table.getBackground();
        }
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
