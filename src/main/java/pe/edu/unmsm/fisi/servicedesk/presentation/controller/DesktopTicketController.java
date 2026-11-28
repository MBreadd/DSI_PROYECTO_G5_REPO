package pe.edu.unmsm.fisi.servicedesk.presentation.controller;

import pe.edu.unmsm.fisi.servicedesk.application.dto.CreateTicketDTO;
import pe.edu.unmsm.fisi.servicedesk.application.dto.TicketDTO;
import pe.edu.unmsm.fisi.servicedesk.domain.chain.EscalationResult;
import pe.edu.unmsm.fisi.servicedesk.domain.enums.ImpactLevel;
import pe.edu.unmsm.fisi.servicedesk.domain.enums.SupportLevel;
import pe.edu.unmsm.fisi.servicedesk.domain.enums.TicketCategory;
import pe.edu.unmsm.fisi.servicedesk.domain.enums.UrgencyLevel;
import pe.edu.unmsm.fisi.servicedesk.domain.observer.SlaBreachEvent;
import pe.edu.unmsm.fisi.servicedesk.infrastructure.network.ServiceDeskTcpClient;

import javax.swing.SwingUtilities;
import javax.swing.SwingWorker;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;

/**
 * Controlador MVC de escritorio conectado al cliente TCP del Service Desk.
 * Gestiona el rol activo, el filtrado por nivel de soporte y las operaciones asíncronas fuera del EDT.
 */
public class DesktopTicketController {

    /** Roles operativos disponibles en el cliente de escritorio multi-rol. */
    public enum UserRole {
        REQUESTER("Solicitante", null),
        SUPPORT_N1("Soporte N1", SupportLevel.LEVEL_1),
        SUPPORT_N2("Soporte N2", SupportLevel.LEVEL_2),
        SUPPORT_N3("Soporte N3", SupportLevel.LEVEL_3),
        GLOBAL_VIEW("Vista Global OGTI", null);

        private final String displayName;
        private final SupportLevel supportLevel;

        UserRole(String displayName, SupportLevel supportLevel) {
            this.displayName = displayName;
            this.supportLevel = supportLevel;
        }

        public String getDisplayName() {
            return displayName;
        }

        public SupportLevel getSupportLevel() {
            return supportLevel;
        }

        public boolean isSupportRole() {
            return supportLevel != null;
        }

        @Override
        public String toString() {
            return displayName;
        }

        public static UserRole fromCli(String raw) {
            if (raw == null || raw.isBlank()) {
                return SUPPORT_N1;
            }
            return switch (raw.trim().toUpperCase(Locale.ROOT)) {
                case "REQUESTER", "SOLICITANTE", "USER" -> REQUESTER;
                case "N1", "LEVEL_1", "L1", "SUPPORT_N1" -> SUPPORT_N1;
                case "N2", "LEVEL_2", "L2", "SUPPORT_N2" -> SUPPORT_N2;
                case "N3", "LEVEL_3", "L3", "SUPPORT_N3" -> SUPPORT_N3;
                case "GLOBAL", "GLOBAL_VIEW", "OGTI", "ADMIN" -> GLOBAL_VIEW;
                default -> throw new IllegalArgumentException("Rol no reconocido: " + raw);
            };
        }
    }

    /** Contrato de eventos del controlador hacia la vista Swing. */
    public interface ViewListener {
        void onTicketsUpdated(List<TicketDTO> visibleTickets, List<TicketDTO> allTickets);
        void onOperationSuccess(String message, TicketDTO updatedTicket);
        void onEscalationResult(EscalationResult result);
        void onSlaAlert(SlaBreachEvent event);
        void onError(String title, String message);
        void onConnectionLost(String reason);
        void onBusyChanged(boolean busy, String statusMessage);
    }

    private final ServiceDeskTcpClient client;
    private UserRole activeRole;
    private String activeUser;
    private boolean showAllForRequester;
    private List<TicketDTO> allTickets = List.of();
    private ViewListener listener;

    public DesktopTicketController(ServiceDeskTcpClient client, UserRole initialRole, String initialUser) {
        this.client = Objects.requireNonNull(client, "client requerido");
        this.activeRole = initialRole != null ? initialRole : UserRole.SUPPORT_N1;
        this.activeUser = sanitizeUser(initialUser, this.activeRole);
        this.showAllForRequester = false;
        wireClientCallbacks();
    }

    private void wireClientCallbacks() {
        client.setOnSlaAlert(event -> SwingUtilities.invokeLater(() -> {
            if (listener != null && event != null) {
                listener.onSlaAlert(event);
            }
        }));
        client.setOnTicketsChanged(() -> SwingUtilities.invokeLater(this::refreshTickets));
        client.setOnDisconnected(reason -> SwingUtilities.invokeLater(() -> {
            if (listener != null) {
                listener.onConnectionLost(reason != null && !reason.isBlank()
                        ? reason
                        : "Conexión cerrada con el servidor TCP.");
            }
        }));
    }

    public void setViewListener(ViewListener listener) {
        this.listener = listener;
    }

    public UserRole getActiveRole() {
        return activeRole;
    }

    public void setActiveRole(UserRole role) {
        if (role == null || role == this.activeRole) {
            return;
        }
        this.activeRole = role;
        notifyTicketsUpdated();
    }

    public String getActiveUser() {
        return activeUser;
    }

    public void setActiveUser(String activeUser) {
        this.activeUser = sanitizeUser(activeUser, this.activeRole);
        if (this.activeRole == UserRole.REQUESTER) {
            notifyTicketsUpdated();
        }
    }

    public boolean isShowAllForRequester() {
        return showAllForRequester;
    }

    public void setShowAllForRequester(boolean showAllForRequester) {
        this.showAllForRequester = showAllForRequester;
        if (this.activeRole == UserRole.REQUESTER) {
            notifyTicketsUpdated();
        }
    }

    public List<TicketDTO> getAllTickets() {
        return allTickets;
    }

    public List<TicketDTO> getVisibleTickets() {
        return filterTicketsForRole(allTickets);
    }

    public boolean isConnected() {
        return client.isConnected();
    }

    public void refreshTickets() {
        runAsync("Actualizando incidencias...", client::listTickets, tickets -> {
            this.allTickets = tickets != null ? List.copyOf(tickets) : List.of();
            notifyTicketsUpdated();
        });
    }

    public void createTicket(
            String title,
            String description,
            TicketCategory category,
            ImpactLevel impact,
            UrgencyLevel urgency,
            Long simulationSlaSeconds
    ) {
        if (title == null || title.isBlank()) {
            notifyError("Validación", "El título de la incidencia es obligatorio.");
            return;
        }
        if (description == null || description.isBlank()) {
            notifyError("Validación", "La descripción de la incidencia es obligatoria.");
            return;
        }
        String requester = (activeUser != null && !activeUser.isBlank()) ? activeUser : "Solicitante OGTI";
        CreateTicketDTO dto = new CreateTicketDTO(
                title.trim(),
                description.trim(),
                category.name(),
                impact.name(),
                urgency.name(),
                requester,
                simulationSlaSeconds
        );
        runAsync("Registrando incidencia...", () -> {
            TicketDTO created = client.createTicket(dto);
            List<TicketDTO> updatedList = client.listTickets();
            return new OperationSnapshot(created, updatedList);
        }, snapshot -> {
            this.allTickets = snapshot.allTickets();
            notifyTicketsUpdated();
            if (listener != null) {
                listener.onOperationSuccess(
                        "Incidencia registrada: " + snapshot.ticket().code()
                                + " (" + snapshot.ticket().priority() + ")",
                        snapshot.ticket()
                );
            }
        });
    }

    public void takeTicket(String ticketId) {
        String agent = (activeUser != null && !activeUser.isBlank())
                ? activeUser
                : activeRole.getDisplayName();
        runTicketMutation("Asignando ticket a " + agent + "...",
                () -> client.takeTicket(ticketId, agent),
                ticket -> "Ticket " + ticket.code() + " tomado por " + agent + ".");
    }

    public void verifySla(String ticketId) {
        runEscalationAction("Verificando SLA...", () -> client.verifySla(ticketId));
    }

    public void manualEscalate(String ticketId, String reason) {
        if (reason == null || reason.isBlank()) {
            notifyError("Validación", "Debe indicar un motivo para escalar manualmente.");
            return;
        }
        runEscalationAction("Escalando incidencia...", () -> client.manualEscalate(ticketId, reason.trim()));
    }

    public void resolveTicket(String ticketId, String notes) {
        if (notes == null || notes.isBlank()) {
            notifyError("Validación", "Debe ingresar las notas de solución técnica.");
            return;
        }
        runTicketMutation("Resolviendo incidencia...",
                () -> client.resolveTicket(ticketId, notes.trim()),
                ticket -> "Ticket " + ticket.code() + " marcado como RESUELTO.");
    }

    public void closeTicket(String ticketId) {
        runTicketMutation("Confirmando cierre de ticket...",
                () -> client.closeTicket(ticketId),
                ticket -> "Ticket " + ticket.code() + " CERRADO por conformidad.");
    }

    public void reopenTicket(String ticketId) {
        runTicketMutation("Reabriendo incidencia...",
                () -> client.reopenTicket(ticketId),
                ticket -> "Ticket " + ticket.code() + " reabierto en progreso.");
    }

    public void simulateSlaExpiration(String ticketId) {
        runTicketMutation("Simulando vencimiento de SLA...",
                () -> client.simulateSlaExpiration(ticketId),
                ticket -> "SLA de " + ticket.code() + " forzado a vencido para verificación/escalamiento.");
    }

    public void closeConnection() {
        try {
            client.close();
        } catch (Exception ignored) {
        }
    }

    private void runTicketMutation(
            String busyMessage,
            Callable<TicketDTO> mutation,
            java.util.function.Function<TicketDTO, String> successMessageBuilder
    ) {
        runAsync(busyMessage, () -> {
            TicketDTO updated = mutation.call();
            List<TicketDTO> list = client.listTickets();
            return new OperationSnapshot(updated, list);
        }, snapshot -> {
            this.allTickets = snapshot.allTickets();
            notifyTicketsUpdated();
            if (listener != null && snapshot.ticket() != null) {
                listener.onOperationSuccess(successMessageBuilder.apply(snapshot.ticket()), snapshot.ticket());
            }
        });
    }

    private void runEscalationAction(String busyMessage, Callable<EscalationResult> action) {
        runAsync(busyMessage, () -> {
            EscalationResult result = action.call();
            List<TicketDTO> list = client.listTickets();
            return new EscalationSnapshot(result, list);
        }, snapshot -> {
            this.allTickets = snapshot.allTickets();
            notifyTicketsUpdated();
            if (listener != null && snapshot.result() != null) {
                listener.onEscalationResult(snapshot.result());
            }
        });
    }

    private <T> void runAsync(String busyMessage, Callable<T> backgroundTask, Consumer<T> onSuccess) {
        notifyBusy(true, busyMessage);
        SwingWorker<T, Void> worker = new SwingWorker<>() {
            @Override
            protected T doInBackground() throws Exception {
                return backgroundTask.call();
            }

            @Override
            protected void done() {
                notifyBusy(false, "Conectado");
                try {
                    T result = get();
                    onSuccess.accept(result);
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    notifyError("Operación interrumpida", ex.getMessage());
                } catch (ExecutionException ex) {
                    Throwable cause = ex.getCause() != null ? ex.getCause() : ex;
                    notifyError("Error de operación", cause.getMessage() != null ? cause.getMessage() : cause.toString());
                }
            }
        };
        worker.execute();
    }

    private List<TicketDTO> filterTicketsForRole(List<TicketDTO> source) {
        if (source == null || source.isEmpty()) {
            return List.of();
        }
        return switch (activeRole) {
            case GLOBAL_VIEW -> source;
            case SUPPORT_N1 -> source.stream()
                    .filter(t -> t.currentLevel() == SupportLevel.LEVEL_1)
                    .toList();
            case SUPPORT_N2 -> source.stream()
                    .filter(t -> t.currentLevel() == SupportLevel.LEVEL_2)
                    .toList();
            case SUPPORT_N3 -> source.stream()
                    .filter(t -> t.currentLevel() == SupportLevel.LEVEL_3)
                    .toList();
            case REQUESTER -> {
                if (showAllForRequester || activeUser == null || activeUser.isBlank()) {
                    yield source;
                }
                String userTrimmed = activeUser.trim();
                yield source.stream()
                        .filter(t -> t.requesterId() != null && t.requesterId().equalsIgnoreCase(userTrimmed))
                        .toList();
            }
        };
    }

    private void notifyTicketsUpdated() {
        if (listener != null) {
            listener.onTicketsUpdated(getVisibleTickets(), allTickets);
        }
    }

    private void notifyError(String title, String message) {
        if (listener != null) {
            listener.onError(title, message);
        }
    }

    private void notifyBusy(boolean busy, String message) {
        if (listener != null) {
            listener.onBusyChanged(busy, message);
        }
    }

    private static String sanitizeUser(String user, UserRole role) {
        if (user != null && !user.isBlank()) {
            return user.trim();
        }
        return switch (role) {
            case REQUESTER -> "Solicitante OGTI";
            case SUPPORT_N1 -> "Agente N1";
            case SUPPORT_N2 -> "Especialista N2";
            case SUPPORT_N3 -> "Arquitecto N3";
            case GLOBAL_VIEW -> "Supervisor OGTI";
        };
    }

    private record OperationSnapshot(TicketDTO ticket, List<TicketDTO> allTickets) {
    }

    private record EscalationSnapshot(EscalationResult result, List<TicketDTO> allTickets) {
    }
}
