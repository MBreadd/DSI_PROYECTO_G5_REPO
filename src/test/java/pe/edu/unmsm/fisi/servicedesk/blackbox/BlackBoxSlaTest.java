package pe.edu.unmsm.fisi.servicedesk.blackbox;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import pe.edu.unmsm.fisi.servicedesk.application.dto.CreateTicketDTO;
import pe.edu.unmsm.fisi.servicedesk.application.services.TicketService;
import pe.edu.unmsm.fisi.servicedesk.domain.entities.AccessTicket;
import pe.edu.unmsm.fisi.servicedesk.domain.entities.HardwareTicket;
import pe.edu.unmsm.fisi.servicedesk.domain.entities.NetworkTicket;
import pe.edu.unmsm.fisi.servicedesk.domain.entities.SoftwareTicket;
import pe.edu.unmsm.fisi.servicedesk.domain.entities.Ticket;
import pe.edu.unmsm.fisi.servicedesk.domain.enums.ImpactLevel;
import pe.edu.unmsm.fisi.servicedesk.domain.enums.PriorityLevel;
import pe.edu.unmsm.fisi.servicedesk.domain.enums.SupportLevel;
import pe.edu.unmsm.fisi.servicedesk.domain.enums.TicketCategory;
import pe.edu.unmsm.fisi.servicedesk.domain.enums.TicketStatus;
import pe.edu.unmsm.fisi.servicedesk.domain.enums.UrgencyLevel;
import pe.edu.unmsm.fisi.servicedesk.domain.factory.CreateTicketData;
import pe.edu.unmsm.fisi.servicedesk.domain.factory.TicketFactory;
import pe.edu.unmsm.fisi.servicedesk.domain.observer.SlaBreachNotifier;
import pe.edu.unmsm.fisi.servicedesk.infrastructure.persistence.InMemoryTicketRepository;

import java.time.Duration;
import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Pruebas de Caja Negra sobre particiones de equivalencia de creación de tickets
 * y Análisis de Valores Límite (BVA) para vencimiento y alerta temprana de SLA.
 */
@DisplayName("Caja Negra: Particiones de Equivalencia y Valores Límite SLA")
class BlackBoxSlaTest {

    private static final Instant BASE_TIME = Instant.parse("2026-11-28T10:00:00Z");

    private TicketService ticketService;

    @BeforeEach
    void setUp() {
        ticketService = new TicketService(
                new InMemoryTicketRepository(),
                new SlaBreachNotifier(),
                TicketService.buildDefaultEscalationChain()
        );
    }

    @Nested
    @DisplayName("Particiones de equivalencia válidas de creación")
    class ValidEquivalencePartitions {

        @ParameterizedTest(name = "Categoría válida {0} -> {1}, SLA {2}h")
        @CsvSource({
                "HARDWARE, HardwareTicket, 8.0",
                "SOFTWARE, SoftwareTicket, 8.0",
                "NETWORK,  NetworkTicket,  6.0",
                "ACCESS,   AccessTicket,   4.0"
        })
        void shouldCreateTicketForAllValidCategories(String categoryRaw, String expectedClass, double expectedHours) {
            CreateTicketDTO dto = new CreateTicketDTO(
                    "Incidencia operativa en sede central",
                    "Detalle técnico de la falla reportada por usuario",
                    categoryRaw,
                    "MEDIUM",
                    "MEDIUM",
                    "usr-ogti-01"
            );

            Ticket created = ticketService.createTicket(dto, BASE_TIME);

            assertEquals(TicketCategory.valueOf(categoryRaw), created.getCategory());
            assertEquals(PriorityLevel.P3_MEDIUM, created.getPriority());
            assertEquals(SupportLevel.LEVEL_1, created.getCurrentLevel());
            assertEquals(TicketStatus.OPEN, created.getStatus());
            assertEquals("INC-0001", created.getCode());
            assertEquals(expectedHours, created.calculateDefaultSlaHours());
            assertEquals(
                    BASE_TIME.plus(Duration.ofMinutes(Math.round(expectedHours * 60))),
                    created.getDueAt()
            );

            switch (expectedClass) {
                case "HardwareTicket" -> assertInstanceOf(HardwareTicket.class, created);
                case "SoftwareTicket" -> assertInstanceOf(SoftwareTicket.class, created);
                case "NetworkTicket" -> assertInstanceOf(NetworkTicket.class, created);
                case "AccessTicket" -> assertInstanceOf(AccessTicket.class, created);
                default -> throw new AssertionError("Clase no esperada: " + expectedClass);
            }
        }

        @Test
        @DisplayName("Normaliza espacios y minúsculas en enums de entrada")
        void shouldNormalizeWhitespaceAndCaseInEnums() {
            CreateTicketDTO dto = new CreateTicketDTO(
                    "  Corte de enlace WAN  ",
                    "  Pérdida total de conectividad en piso 4  ",
                    " network ",
                    " high ",
                    " high ",
                    "  operador-01  "
            );

            Ticket created = ticketService.createTicket(dto, BASE_TIME);

            assertEquals("Corte de enlace WAN", created.getTitle());
            assertEquals("Pérdida total de conectividad en piso 4", created.getDescription());
            assertEquals("operador-01", created.getRequesterId());
            assertEquals(TicketCategory.NETWORK, created.getCategory());
            assertEquals(PriorityLevel.P1_CRITICAL, created.getPriority());
            assertEquals(BASE_TIME.plus(Duration.ofMinutes(90)), created.getDueAt());
        }
    }

    @Nested
    @DisplayName("Particiones de equivalencia inválidas de creación")
    class InvalidEquivalencePartitions {

        @Test
        @DisplayName("DTO nulo lanza IllegalArgumentException")
        void shouldRejectNullDto() {
            assertThrows(IllegalArgumentException.class, () -> ticketService.createTicket(null, BASE_TIME));
        }

        @Test
        @DisplayName("Fecha de creación nula lanza IllegalArgumentException")
        void shouldRejectNullCreationTimestamp() {
            CreateTicketDTO dto = new CreateTicketDTO(
                    "Título válido",
                    "Descripción válida",
                    "HARDWARE",
                    "HIGH",
                    "HIGH",
                    "usr-01"
            );

            assertThrows(IllegalArgumentException.class, () -> ticketService.createTicket(dto, null));
        }

        @ParameterizedTest(name = "Título inválido: [{0}]")
        @NullAndEmptySource
        @ValueSource(strings = {"   ", "\t\n"})
        void shouldRejectBlankOrNullTitle(String invalidTitle) {
            CreateTicketDTO dto = new CreateTicketDTO(
                    invalidTitle,
                    "Descripción válida",
                    "HARDWARE",
                    "MEDIUM",
                    "MEDIUM",
                    "usr-01"
            );

            assertThrows(IllegalArgumentException.class, () -> ticketService.createTicket(dto, BASE_TIME));
        }

        @ParameterizedTest(name = "Descripción inválida: [{0}]")
        @NullAndEmptySource
        @ValueSource(strings = {"   ", "\n"})
        void shouldRejectBlankOrNullDescription(String invalidDescription) {
            CreateTicketDTO dto = new CreateTicketDTO(
                    "Título válido",
                    invalidDescription,
                    "SOFTWARE",
                    "MEDIUM",
                    "MEDIUM",
                    "usr-01"
            );

            assertThrows(IllegalArgumentException.class, () -> ticketService.createTicket(dto, BASE_TIME));
        }

        @ParameterizedTest(name = "RequesterId inválido: [{0}]")
        @NullAndEmptySource
        @ValueSource(strings = {"   ", "\t"})
        void shouldRejectBlankOrNullRequesterId(String invalidRequester) {
            CreateTicketDTO dto = new CreateTicketDTO(
                    "Título válido",
                    "Descripción válida",
                    "ACCESS",
                    "LOW",
                    "LOW",
                    invalidRequester
            );

            assertThrows(IllegalArgumentException.class, () -> ticketService.createTicket(dto, BASE_TIME));
        }

        @ParameterizedTest(name = "Categoría inválida: [{0}]")
        @NullAndEmptySource
        @ValueSource(strings = {"   ", "PRINTER", "SECURITY"})
        void shouldRejectUnknownOrNullCategory(String invalidCategory) {
            CreateTicketDTO dto = new CreateTicketDTO(
                    "Título válido",
                    "Descripción válida",
                    invalidCategory,
                    "MEDIUM",
                    "MEDIUM",
                    "usr-01"
            );

            assertThrows(IllegalArgumentException.class, () -> ticketService.createTicket(dto, BASE_TIME));
        }

        @ParameterizedTest(name = "Impacto inválido: [{0}]")
        @NullAndEmptySource
        @ValueSource(strings = {"  ", "CRITICAL", "EXTREME"})
        void shouldRejectUnknownOrNullImpact(String invalidImpact) {
            CreateTicketDTO dto = new CreateTicketDTO(
                    "Título válido",
                    "Descripción válida",
                    "NETWORK",
                    invalidImpact,
                    "MEDIUM",
                    "usr-01"
            );

            assertThrows(IllegalArgumentException.class, () -> ticketService.createTicket(dto, BASE_TIME));
        }

        @ParameterizedTest(name = "Urgencia inválida: [{0}]")
        @NullAndEmptySource
        @ValueSource(strings = {"  ", "URGENT", "IMMEDIATE"})
        void shouldRejectUnknownOrNullUrgency(String invalidUrgency) {
            CreateTicketDTO dto = new CreateTicketDTO(
                    "Título válido",
                    "Descripción válida",
                    "NETWORK",
                    "MEDIUM",
                    invalidUrgency,
                    "usr-01"
            );

            assertThrows(IllegalArgumentException.class, () -> ticketService.createTicket(dto, BASE_TIME));
        }
    }

    @Nested
    @DisplayName("Análisis de Valores Límite (BVA) sobre vencimiento y alerta temprana SLA")
    class SlaBoundaryValueAnalysis {

        @Test
        @DisplayName("BVA vencimiento SLA: dueAt - 1s (false), dueAt exacto (false), dueAt + 1s (true)")
        void shouldEvaluateStrictSlaBreachBoundaries() {
            Ticket ticket = TicketFactory.forCategory(TicketCategory.HARDWARE).createTicket(
                    new CreateTicketData(
                            "Falla en servidor de archivos",
                            "Disco RAID degradado",
                            TicketCategory.HARDWARE,
                            ImpactLevel.HIGH,
                            UrgencyLevel.HIGH,
                            "usr-01",
                            null
                    ),
                    BASE_TIME,
                    1L
            );
            Instant dueAt = ticket.getDueAt();

            assertFalse(ticket.isSlaBreached(dueAt.minusSeconds(1)), "1s antes del vencimiento no debe vencer");
            assertFalse(ticket.isSlaBreached(dueAt), "En el instante exacto dueAt no debe vencer (estricto >)");
            assertTrue(ticket.isSlaBreached(dueAt.plusSeconds(1)), "1s después de dueAt debe marcarse como vencido");
        }

        @ParameterizedTest(name = "BVA alerta temprana {0} ({1}x{2}): umbral {3}s de {4}s")
        @CsvSource({
                "P1_CRITICAL, HIGH,   HIGH,   5400,  7200",
                "P2_HIGH,     MEDIUM, HIGH,   10800, 14400",
                "P3_MEDIUM,   MEDIUM, MEDIUM, 23040, 28800",
                "P4_LOW,      LOW,    LOW,    73440, 86400"
        })
        void shouldEvaluateNearSlaBreachThresholdsByPriority(
                PriorityLevel expectedPriority,
                ImpactLevel impact,
                UrgencyLevel urgency,
                long thresholdSeconds,
                long totalSlaSeconds
        ) {
            Ticket ticket = TicketFactory.forCategory(TicketCategory.HARDWARE).createTicket(
                    new CreateTicketData(
                            "Incidencia BVA " + expectedPriority,
                            "Validación de umbral de alerta temprana",
                            TicketCategory.HARDWARE,
                            impact,
                            urgency,
                            "usr-bva",
                            null
                    ),
                    BASE_TIME,
                    10L
            );

            assertEquals(expectedPriority, ticket.getPriority());
            assertEquals(BASE_TIME.plusSeconds(totalSlaSeconds), ticket.getDueAt());

            Instant beforeThreshold = BASE_TIME.plusSeconds(thresholdSeconds - 1);
            Instant exactThreshold = BASE_TIME.plusSeconds(thresholdSeconds);
            Instant exactDueAt = BASE_TIME.plusSeconds(totalSlaSeconds);
            Instant afterDueAt = exactDueAt.plusSeconds(1);

            assertFalse(ticket.isNearSlaBreach(beforeThreshold), "1s antes del umbral no debe alertar");
            assertTrue(ticket.isNearSlaBreach(exactThreshold), "Justo en el umbral debe activar alerta temprana");
            assertTrue(ticket.isNearSlaBreach(exactDueAt), "En dueAt exacto aún no vence y supera el umbral");
            assertFalse(ticket.isNearSlaBreach(afterDueAt), "Vencido ya no es near-breach");
        }

        @Test
        @DisplayName("BVA alerta temprana: deshabilitada tras notificar, al cerrar/resolver o con duración SLA nula")
        void shouldReturnFalseWhenAlreadyNotifiedInactiveOrZeroDuration() {
            Ticket ticket = TicketFactory.forCategory(TicketCategory.ACCESS).createTicket(
                    new CreateTicketData(
                            "Bloqueo de cuenta",
                            "Usuario bloqueado en directorio activo",
                            TicketCategory.ACCESS,
                            ImpactLevel.HIGH,
                            UrgencyLevel.HIGH,
                            "usr-02",
                            null
                    ),
                    BASE_TIME,
                    2L
            );
            // P1_CRITICAL en ACCESS: 1h = 3600s, umbral 75% = 2700s
            Instant nearMoment = BASE_TIME.plusSeconds(2700);
            assertTrue(ticket.isNearSlaBreach(nearMoment));

            ticket.markNearBreachNotified();
            assertFalse(ticket.isNearSlaBreach(nearMoment), "No debe repetir alerta tras marcar nearBreachNotified");

            Ticket resolvedTicket = TicketFactory.forCategory(TicketCategory.ACCESS).createTicket(
                    new CreateTicketData(
                            "Acceso resuelto",
                            "Permisos restaurados",
                            TicketCategory.ACCESS,
                            ImpactLevel.HIGH,
                            UrgencyLevel.HIGH,
                            "usr-03",
                            null
                    ),
                    BASE_TIME,
                    3L
            );
            resolvedTicket.resolve("Resuelto antes de alerta", BASE_TIME.plusSeconds(100));
            assertFalse(resolvedTicket.isNearSlaBreach(nearMoment), "Ticket resuelto no debe alertar");

            AccessTicket zeroSlaTicket = new AccessTicket(
                    "id-zero",
                    "INC-0099",
                    "SLA cero",
                    "Borde duración <= 0",
                    "usr-04",
                    ImpactLevel.LOW,
                    UrgencyLevel.LOW,
                    PriorityLevel.P4_LOW,
                    BASE_TIME,
                    BASE_TIME
            );
            assertFalse(zeroSlaTicket.isNearSlaBreach(BASE_TIME), "Duración <= 0 no debe alertar");
        }
    }
}
