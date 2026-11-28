package pe.edu.unmsm.fisi.servicedesk.presentation.view.components;

import pe.edu.unmsm.fisi.servicedesk.domain.enums.PriorityLevel;
import pe.edu.unmsm.fisi.servicedesk.domain.enums.SupportLevel;
import pe.edu.unmsm.fisi.servicedesk.domain.enums.TicketCategory;
import pe.edu.unmsm.fisi.servicedesk.domain.enums.TicketStatus;
import pe.edu.unmsm.fisi.servicedesk.presentation.controller.DesktopTicketController.UserRole;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Font;
import java.awt.Insets;

/** Paleta visual, tipografía y utilidades de estilo compartidas para la UI Swing con FlatLaf. */
public final class UiTheme {

    public static final Color BG_CANVAS = new Color(248, 250, 252);
    public static final Color BG_CARD = Color.WHITE;
    public static final Color BG_SUBTLE = new Color(241, 245, 249);
    public static final Color BORDER_SUBTLE = new Color(226, 232, 240);
    public static final Color TEXT_PRIMARY = new Color(15, 23, 42);
    public static final Color TEXT_MUTED = new Color(71, 85, 105);

    public static final Color CONSOLE_BG = new Color(15, 23, 42);
    public static final Color CONSOLE_FG = new Color(226, 232, 240);

    public static final Color COLOR_SUCCESS = new Color(21, 128, 61);
    public static final Color COLOR_SUCCESS_BG = new Color(220, 252, 231);
    public static final Color COLOR_WARNING = new Color(180, 83, 9);
    public static final Color COLOR_WARNING_BG = new Color(254, 243, 199);
    public static final Color COLOR_DANGER = new Color(185, 28, 28);
    public static final Color COLOR_DANGER_BG = new Color(254, 226, 226);
    public static final Color COLOR_INFO = new Color(29, 78, 216);
    public static final Color COLOR_INFO_BG = new Color(219, 234, 254);

    private static final String FONT_FAMILY = "Segoe UI";

    private UiTheme() {
    }

    public static Color rolePrimary(UserRole role) {
        if (role == null) {
            return new Color(30, 41, 59);
        }
        return switch (role) {
            case REQUESTER -> new Color(29, 78, 216);    // #1D4ED8 Azul
            case SUPPORT_N1 -> new Color(15, 118, 110);  // #0F766E Teal
            case SUPPORT_N2 -> new Color(180, 83, 9);    // #B45309 Ámbar
            case SUPPORT_N3 -> new Color(109, 40, 217);  // #6D28D9 Púrpura
            case GLOBAL_VIEW -> new Color(30, 41, 59);   // #1E293B Slate
        };
    }

    public static Color roleLightBg(UserRole role) {
        if (role == null) {
            return new Color(241, 245, 249);
        }
        return switch (role) {
            case REQUESTER -> new Color(239, 246, 255);
            case SUPPORT_N1 -> new Color(240, 253, 250);
            case SUPPORT_N2 -> new Color(255, 251, 235);
            case SUPPORT_N3 -> new Color(245, 243, 255);
            case GLOBAL_VIEW -> new Color(241, 245, 249);
        };
    }

    public static String roleShortTag(UserRole role) {
        if (role == null) {
            return "OGTI";
        }
        return switch (role) {
            case REQUESTER -> "PORTAL TRABAJADOR";
            case SUPPORT_N1 -> "SOPORTE N1 · MESA DE AYUDA";
            case SUPPORT_N2 -> "SOPORTE N2 · INFRAESTRUCTURA";
            case SUPPORT_N3 -> "SOPORTE N3 · ESPECIALIZADO";
            case GLOBAL_VIEW -> "SUPERVISOR OGTI · GLOBAL";
        };
    }

    public static String roleTitle(UserRole role) {
        if (role == null) {
            return "Mesa de Ayuda TI";
        }
        return switch (role) {
            case REQUESTER -> "Portal del Trabajador — Reporte y Seguimiento de Incidencias TI";
            case SUPPORT_N1 -> "Consola de Misiones N1 — Triaje y Primer Contacto";
            case SUPPORT_N2 -> "Consola de Misiones N2 — Soporte Técnico de Campo e Infraestructura";
            case SUPPORT_N3 -> "Consola de Misiones N3 — Especialistas, DBA, Seguridad y Proveedores";
            case GLOBAL_VIEW -> "Centro de Control Global OGTI — Supervisión de SLA y Niveles";
        };
    }

    public static String roleObjective(UserRole role) {
        if (role == null) {
            return "";
        }
        return switch (role) {
            case REQUESTER -> "Objetivo: Reporta fallas tecnológicas con detalle claro y confirma la solución cuando TI resuelva tu solicitud.";
            case SUPPORT_N1 -> "Misión N1: Atender el triaje inicial, resolver incidentes básicos dentro del SLA o escalar a N2 antes del vencimiento.";
            case SUPPORT_N2 -> "Misión N2: Resolver incidencias escaladas desde N1 (hardware, redes o software de campo) o escalar a N3 ante fallos core.";
            case SUPPORT_N3 -> "Misión N3: Resolver incidencias críticas y especializadas de último nivel (DBA, redes core, seguridad y enlace proveedor).";
            case GLOBAL_VIEW -> "Supervisión Global: Monitorear colas N1/N2/N3, alertas SLA en tiempo real y cumplimiento de acuerdos ITIL.";
        };
    }

    public static Color priorityColor(PriorityLevel priority) {
        if (priority == null) {
            return TEXT_MUTED;
        }
        return switch (priority) {
            case P1_CRITICAL -> new Color(185, 28, 28);
            case P2_HIGH -> new Color(194, 65, 12);
            case P3_MEDIUM -> new Color(29, 78, 216);
            case P4_LOW -> new Color(71, 85, 105);
        };
    }

    public static Color priorityBg(PriorityLevel priority) {
        if (priority == null) {
            return BG_SUBTLE;
        }
        return switch (priority) {
            case P1_CRITICAL -> new Color(254, 226, 226);
            case P2_HIGH -> new Color(255, 237, 213);
            case P3_MEDIUM -> new Color(219, 234, 254);
            case P4_LOW -> new Color(241, 245, 249);
        };
    }

    public static String priorityLabel(PriorityLevel priority) {
        if (priority == null) {
            return "—";
        }
        return switch (priority) {
            case P1_CRITICAL -> "P1 CRÍTICA";
            case P2_HIGH -> "P2 ALTA";
            case P3_MEDIUM -> "P3 MEDIA";
            case P4_LOW -> "P4 BAJA";
        };
    }

    public static Color statusColor(TicketStatus status) {
        if (status == null) {
            return TEXT_MUTED;
        }
        return switch (status) {
            case OPEN -> new Color(29, 78, 216);
            case IN_PROGRESS -> new Color(15, 118, 110);
            case ESCALATED -> new Color(180, 83, 9);
            case RESOLVED -> new Color(21, 128, 61);
            case CLOSED -> new Color(71, 85, 105);
        };
    }

    public static Color statusBg(TicketStatus status) {
        if (status == null) {
            return BG_SUBTLE;
        }
        return switch (status) {
            case OPEN -> new Color(219, 234, 254);
            case IN_PROGRESS -> new Color(204, 251, 241);
            case ESCALATED -> new Color(254, 243, 199);
            case RESOLVED -> new Color(220, 252, 231);
            case CLOSED -> new Color(226, 232, 240);
        };
    }

    public static String statusLabel(TicketStatus status) {
        if (status == null) {
            return "—";
        }
        return switch (status) {
            case OPEN -> "ABIERTO";
            case IN_PROGRESS -> "EN ATENCIÓN";
            case ESCALATED -> "ESCALADO";
            case RESOLVED -> "RESUELTO";
            case CLOSED -> "CERRADO";
        };
    }

    public static Color levelColor(SupportLevel level) {
        if (level == null) {
            return TEXT_MUTED;
        }
        return switch (level) {
            case LEVEL_1 -> new Color(15, 118, 110);
            case LEVEL_2 -> new Color(180, 83, 9);
            case LEVEL_3 -> new Color(109, 40, 217);
        };
    }

    public static Color levelBg(SupportLevel level) {
        if (level == null) {
            return BG_SUBTLE;
        }
        return switch (level) {
            case LEVEL_1 -> new Color(204, 251, 241);
            case LEVEL_2 -> new Color(254, 243, 199);
            case LEVEL_3 -> new Color(237, 233, 254);
        };
    }

    public static String levelShort(SupportLevel level) {
        if (level == null) {
            return "—";
        }
        return switch (level) {
            case LEVEL_1 -> "N1";
            case LEVEL_2 -> "N2";
            case LEVEL_3 -> "N3";
        };
    }

    public static String categoryLabel(TicketCategory category) {
        if (category == null) {
            return "—";
        }
        return switch (category) {
            case HARDWARE -> "Hardware";
            case SOFTWARE -> "Software";
            case NETWORK -> "Redes";
            case ACCESS -> "Accesos";
        };
    }

    public static Font fontTitle() {
        return new Font(FONT_FAMILY, Font.BOLD, 17);
    }

    public static Font fontSubtitle() {
        return new Font(FONT_FAMILY, Font.PLAIN, 12);
    }

    public static Font fontSection() {
        return new Font(FONT_FAMILY, Font.BOLD, 14);
    }

    public static Font fontBody() {
        return new Font(FONT_FAMILY, Font.PLAIN, 13);
    }

    public static Font fontSmall() {
        return new Font(FONT_FAMILY, Font.PLAIN, 11);
    }

    public static Font fontBold(float size) {
        return new Font(FONT_FAMILY, Font.BOLD, Math.round(size));
    }

    public static Font fontMono(float size) {
        return new Font(Font.MONOSPACED, Font.PLAIN, Math.round(size));
    }

    public static void stylePrimaryButton(JButton btn, Color bgColor) {
        btn.setBackground(bgColor);
        btn.setForeground(Color.WHITE);
        btn.setFont(fontBold(13f));
        btn.setFocusPainted(false);
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        btn.setMargin(new Insets(7, 14, 7, 14));
        btn.putClientProperty("JButton.buttonType", "roundRect");
    }

    public static void styleSecondaryButton(JButton btn) {
        btn.setBackground(Color.WHITE);
        btn.setForeground(TEXT_PRIMARY);
        btn.setFont(fontBold(12f));
        btn.setFocusPainted(false);
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        btn.setMargin(new Insets(6, 12, 6, 12));
        btn.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(BORDER_SUBTLE, 1, true),
                BorderFactory.createEmptyBorder(5, 11, 5, 11)
        ));
    }

    public static void styleDangerButton(JButton btn) {
        stylePrimaryButton(btn, COLOR_DANGER);
    }
}
