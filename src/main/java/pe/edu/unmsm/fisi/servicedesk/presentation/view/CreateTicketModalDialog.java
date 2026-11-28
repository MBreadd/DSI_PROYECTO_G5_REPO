package pe.edu.unmsm.fisi.servicedesk.presentation.view;

import pe.edu.unmsm.fisi.servicedesk.domain.entities.Ticket;
import pe.edu.unmsm.fisi.servicedesk.domain.enums.ImpactLevel;
import pe.edu.unmsm.fisi.servicedesk.domain.enums.PriorityLevel;
import pe.edu.unmsm.fisi.servicedesk.domain.enums.TicketCategory;
import pe.edu.unmsm.fisi.servicedesk.domain.enums.UrgencyLevel;
import pe.edu.unmsm.fisi.servicedesk.domain.factory.CreateTicketData;
import pe.edu.unmsm.fisi.servicedesk.domain.factory.TicketFactory;
import pe.edu.unmsm.fisi.servicedesk.presentation.controller.DesktopTicketController;
import pe.edu.unmsm.fisi.servicedesk.presentation.view.components.BadgeLabel;
import pe.edu.unmsm.fisi.servicedesk.presentation.view.components.RoundedCardPanel;
import pe.edu.unmsm.fisi.servicedesk.presentation.view.components.SlaTimeFormatter;
import pe.edu.unmsm.fisi.servicedesk.presentation.view.components.UiTheme;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.WindowConstants;
import javax.swing.border.EmptyBorder;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Frame;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.time.Instant;
import java.util.Objects;

/**
 * Diálogo modal de registro rápido de incidencias para Soporte N1 y Supervisión OGTI.
 * Calcula en vivo la prioridad ITIL y el SLA contractual mediante TicketFactory.
 */
public class CreateTicketModalDialog extends JDialog {

    private final DesktopTicketController controller;

    private final JTextField titleField = new JTextField();
    private final JTextArea descriptionArea = new JTextArea(4, 24);
    private final JComboBox<TicketCategory> categoryCombo = new JComboBox<>(TicketCategory.values());
    private final JComboBox<ImpactLevel> impactCombo = new JComboBox<>(ImpactLevel.values());
    private final JComboBox<UrgencyLevel> urgencyCombo = new JComboBox<>(UrgencyLevel.values());

    private final JCheckBox simCheck = new JCheckBox("SLA rápido de simulación (seg)");
    private final JComboBox<Integer> simSecondsCombo = new JComboBox<>(new Integer[]{10, 20, 30, 60});

    private final BadgeLabel previewPriorityBadge = BadgeLabel.priorityBadge(PriorityLevel.P3_MEDIUM);
    private final JLabel previewSlaValueLabel = new JLabel();
    private final JLabel previewResponseLabel = new JLabel();

    private final JButton submitButton = new JButton("Registrar Incidencia");
    private final JButton cancelButton = new JButton("Cancelar");

    public CreateTicketModalDialog(Frame owner, DesktopTicketController controller) {
        super(owner, "Registrar Nueva Incidencia TI", true);
        this.controller = Objects.requireNonNull(controller, "controller requerido");

        setDefaultCloseOperation(WindowConstants.DISPOSE_ON_CLOSE);
        setSize(520, 560);
        setMinimumSize(new Dimension(500, 540));
        setResizable(false);
        setLocationRelativeTo(owner);

        configureComponents();
        layoutComponents();
        wireEvents();
        refreshItilPreview();
    }

    private void configureComponents() {
        titleField.setFont(UiTheme.fontBody());
        titleField.putClientProperty("JTextField.placeholderText", "Ej.: Caída de enlace en Mesa de Partes");

        descriptionArea.setFont(UiTheme.fontBody());
        descriptionArea.setLineWrap(true);
        descriptionArea.setWrapStyleWord(true);

        categoryCombo.setFont(UiTheme.fontBody());
        categoryCombo.setRenderer(new EnumLabelRenderer<TicketCategory>(val -> switch (val) {
            case HARDWARE -> "Hardware (Equipos / Periféricos)";
            case SOFTWARE -> "Software (Sistemas / Aplicativos)";
            case NETWORK -> "Redes (LAN / WiFi / Firewall)";
            case ACCESS -> "Accesos (Cuentas / Permisos)";
        }));

        impactCombo.setFont(UiTheme.fontBody());
        impactCombo.setSelectedItem(ImpactLevel.MEDIUM);
        impactCombo.setRenderer(new EnumLabelRenderer<ImpactLevel>(val -> switch (val) {
            case HIGH -> "Alto (Toda una oficina / servicio crítico)";
            case MEDIUM -> "Medio (Grupo de usuarios)";
            case LOW -> "Bajo (Usuario individual)";
        }));

        urgencyCombo.setFont(UiTheme.fontBody());
        urgencyCombo.setSelectedItem(UrgencyLevel.MEDIUM);
        urgencyCombo.setRenderer(new EnumLabelRenderer<UrgencyLevel>(val -> switch (val) {
            case HIGH -> "Alta (Operación detenida)";
            case MEDIUM -> "Media (Operación degradada)";
            case LOW -> "Baja (Sin bloqueo inmediato)";
        }));

        simCheck.setFont(UiTheme.fontSmall());
        simCheck.setForeground(UiTheme.TEXT_MUTED);
        simCheck.setOpaque(false);

        simSecondsCombo.setFont(UiTheme.fontSmall());
        simSecondsCombo.setSelectedItem(20);
        simSecondsCombo.setEnabled(false);

        previewSlaValueLabel.setFont(UiTheme.fontBold(13f));
        previewSlaValueLabel.setForeground(UiTheme.TEXT_PRIMARY);
        previewResponseLabel.setFont(UiTheme.fontSmall());
        previewResponseLabel.setForeground(UiTheme.TEXT_MUTED);

        UiTheme.stylePrimaryButton(submitButton, UiTheme.rolePrimary(controller.getActiveRole()));
        UiTheme.styleSecondaryButton(cancelButton);
    }

    private void layoutComponents() {
        JPanel root = new JPanel(new BorderLayout(0, 12));
        root.setBackground(UiTheme.BG_CANVAS);
        root.setBorder(new EmptyBorder(14, 16, 14, 16));
        setContentPane(root);

        // Encabezado del diálogo
        JPanel headerPanel = new JPanel(new BorderLayout(4, 2));
        headerPanel.setOpaque(false);
        JLabel heading = new JLabel("Registro de Incidencia (Mesa de Ayuda OGTI)");
        heading.setFont(UiTheme.fontTitle());
        heading.setForeground(UiTheme.TEXT_PRIMARY);

        JLabel sub = new JLabel("Complete los datos reportados. El patrón Factory Method asignará el SLA inicial.");
        sub.setFont(UiTheme.fontSubtitle());
        sub.setForeground(UiTheme.TEXT_MUTED);

        headerPanel.add(heading, BorderLayout.NORTH);
        headerPanel.add(sub, BorderLayout.SOUTH);
        root.add(headerPanel, BorderLayout.NORTH);

        // Formulario central
        RoundedCardPanel formCard = new RoundedCardPanel(new GridBagLayout());
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(4, 2, 4, 2);
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.anchor = GridBagConstraints.NORTHWEST;
        gbc.weightx = 1.0;

        int row = 0;
        gbc.gridx = 0;
        gbc.gridwidth = 2;
        gbc.gridy = row++;
        formCard.add(createFieldLabel("Título de la incidencia *"), gbc);

        gbc.gridy = row++;
        formCard.add(titleField, gbc);

        gbc.gridy = row++;
        formCard.add(createFieldLabel("Descripción detallada *"), gbc);

        gbc.gridy = row++;
        gbc.weighty = 1.0;
        gbc.fill = GridBagConstraints.BOTH;
        JScrollPane descScroll = new JScrollPane(descriptionArea);
        descScroll.setPreferredSize(new Dimension(420, 88));
        formCard.add(descScroll, gbc);

        gbc.weighty = 0.0;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.gridy = row++;
        formCard.add(createFieldLabel("Categoría técnica"), gbc);

        gbc.gridy = row++;
        formCard.add(categoryCombo, gbc);

        // Impacto y Urgencia en 2 columnas
        gbc.gridwidth = 1;
        gbc.weightx = 0.5;
        gbc.gridy = row;
        gbc.gridx = 0;
        gbc.insets = new Insets(6, 2, 2, 6);
        formCard.add(createFieldLabel("Impacto"), gbc);

        gbc.gridx = 1;
        gbc.insets = new Insets(6, 6, 2, 2);
        formCard.add(createFieldLabel("Urgencia"), gbc);
        row++;

        gbc.gridy = row;
        gbc.gridx = 0;
        gbc.insets = new Insets(0, 2, 6, 6);
        formCard.add(impactCombo, gbc);

        gbc.gridx = 1;
        gbc.insets = new Insets(0, 6, 6, 2);
        formCard.add(urgencyCombo, gbc);
        row++;

        // Vista Previa ITIL en Vivo
        gbc.gridx = 0;
        gbc.gridwidth = 2;
        gbc.weightx = 1.0;
        gbc.insets = new Insets(4, 2, 6, 2);
        gbc.gridy = row++;
        formCard.add(buildItilPreviewCard(), gbc);

        // Simulación SLA
        JPanel simRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 0));
        simRow.setOpaque(false);
        simRow.add(simCheck);
        simRow.add(simSecondsCombo);
        gbc.gridy = row;
        gbc.insets = new Insets(2, 0, 0, 0);
        formCard.add(simRow, gbc);

        root.add(formCard, BorderLayout.CENTER);

        // Pie de botones
        JPanel footer = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        footer.setOpaque(false);
        footer.add(cancelButton);
        footer.add(submitButton);
        root.add(footer, BorderLayout.SOUTH);
    }

    private JPanel buildItilPreviewCard() {
        RoundedCardPanel card = new RoundedCardPanel(
                new BorderLayout(8, 6), 10, UiTheme.BG_SUBTLE, UiTheme.BORDER_SUBTLE);
        card.setBorder(new EmptyBorder(10, 12, 10, 12));

        JPanel top = new JPanel(new BorderLayout(6, 0));
        top.setOpaque(false);
        JLabel title = new JLabel("Vista Previa ITIL en Vivo");
        title.setFont(UiTheme.fontBold(12f));
        title.setForeground(UiTheme.TEXT_MUTED);
        top.add(title, BorderLayout.WEST);
        top.add(previewPriorityBadge, BorderLayout.EAST);

        JPanel bottom = new JPanel();
        bottom.setLayout(new BoxLayout(bottom, BoxLayout.Y_AXIS));
        bottom.setOpaque(false);
        previewSlaValueLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        previewResponseLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        bottom.add(previewSlaValueLabel);
        bottom.add(Box.createVerticalStrut(2));
        bottom.add(previewResponseLabel);

        card.add(top, BorderLayout.NORTH);
        card.add(bottom, BorderLayout.CENTER);
        return card;
    }

    private void wireEvents() {
        categoryCombo.addActionListener(e -> refreshItilPreview());
        impactCombo.addActionListener(e -> refreshItilPreview());
        urgencyCombo.addActionListener(e -> refreshItilPreview());
        simCheck.addActionListener(e -> {
            simSecondsCombo.setEnabled(simCheck.isSelected());
            refreshItilPreview();
        });
        simSecondsCombo.addActionListener(e -> refreshItilPreview());

        cancelButton.addActionListener(e -> dispose());
        submitButton.addActionListener(e -> onSubmit());
        getRootPane().setDefaultButton(submitButton);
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
        double defaultHours = template.calculateDefaultSlaHours();

        if (simCheck.isSelected()) {
            Integer sec = (Integer) simSecondsCombo.getSelectedItem();
            long simSec = sec != null ? sec : 20L;
            previewSlaValueLabel.setText("SLA Simulación activo: " + SlaTimeFormatter.formatCompactDuration(simSec)
                    + " (Contractual: " + formatHours(defaultHours) + ")");
        } else {
            previewSlaValueLabel.setText("SLA Contractual (" + UiTheme.categoryLabel(category) + "): "
                    + formatHours(defaultHours));
        }
        previewResponseLabel.setText("Tiempo máximo de primera respuesta: "
                + priority.getResponseMinutes() + " min · Cola inicial: Nivel 1 (N1)");
    }

    private void onSubmit() {
        String title = titleField.getText() != null ? titleField.getText().trim() : "";
        String description = descriptionArea.getText() != null ? descriptionArea.getText().trim() : "";

        if (title.isEmpty()) {
            JOptionPane.showMessageDialog(
                    this,
                    "Debe ingresar un título breve para la incidencia.",
                    "Campo obligatorio",
                    JOptionPane.WARNING_MESSAGE
            );
            titleField.requestFocusInWindow();
            return;
        }
        if (description.isEmpty()) {
            JOptionPane.showMessageDialog(
                    this,
                    "Debe ingresar la descripción del problema reportado.",
                    "Campo obligatorio",
                    JOptionPane.WARNING_MESSAGE
            );
            descriptionArea.requestFocusInWindow();
            return;
        }

        Long simSeconds = null;
        if (simCheck.isSelected()) {
            Integer selectedSec = (Integer) simSecondsCombo.getSelectedItem();
            simSeconds = selectedSec != null ? selectedSec.longValue() : 20L;
        }

        controller.createTicket(
                title,
                description,
                (TicketCategory) categoryCombo.getSelectedItem(),
                (ImpactLevel) impactCombo.getSelectedItem(),
                (UrgencyLevel) urgencyCombo.getSelectedItem(),
                simSeconds
        );
        dispose();
    }

    private static JLabel createFieldLabel(String text) {
        JLabel label = new JLabel(text);
        label.setFont(UiTheme.fontBold(12f));
        label.setForeground(UiTheme.TEXT_PRIMARY);
        return label;
    }

    private static String formatHours(double hours) {
        if (hours == Math.floor(hours)) {
            return String.format("%.0f horas", hours);
        }
        int wholeHours = (int) hours;
        int minutes = (int) Math.round((hours - wholeHours) * 60);
        return wholeHours + "h " + minutes + "m";
    }

    private static final class EnumLabelRenderer<T> extends DefaultListCellRenderer {
        private final java.util.function.Function<T, String> mapper;

        private EnumLabelRenderer(java.util.function.Function<T, String> mapper) {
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
}
