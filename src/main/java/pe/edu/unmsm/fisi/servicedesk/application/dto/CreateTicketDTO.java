package pe.edu.unmsm.fisi.servicedesk.application.dto;

/** DTO de entrada para registro de incidencias desde la capa de presentación o red TCP. */
public record CreateTicketDTO(
        String title,
        String description,
        String category,
        String impact,
        String urgency,
        String requesterId,
        Long simulationSlaSeconds
) {
    public CreateTicketDTO(
            String title,
            String description,
            String category,
            String impact,
            String urgency,
            String requesterId
    ) {
        this(title, description, category, impact, urgency, requesterId, null);
    }
}
