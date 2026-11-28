package pe.edu.unmsm.fisi.servicedesk.whitebox;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import pe.edu.unmsm.fisi.servicedesk.application.dto.CreateTicketDTO;
import pe.edu.unmsm.fisi.servicedesk.application.dto.TicketDTO;
import pe.edu.unmsm.fisi.servicedesk.application.services.TicketService;
import pe.edu.unmsm.fisi.servicedesk.domain.chain.EscalationResult;
import pe.edu.unmsm.fisi.servicedesk.domain.chain.L1SupportHandler;
import pe.edu.unmsm.fisi.servicedesk.domain.chain.L2SupportHandler;
import pe.edu.unmsm.fisi.servicedesk.domain.chain.L3SupportHandler;
import pe.edu.unmsm.fisi.servicedesk.domain.chain.SupportLevelHandler;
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
import pe.edu.unmsm.fisi.servicedesk.domain.factory.AccessTicketFactory;
import pe.edu.unmsm.fisi.servicedesk.domain.factory.CreateTicketData;
import pe.edu.unmsm.fisi.servicedesk.domain.factory.HardwareTicketFactory;
import pe.edu.unmsm.fisi.servicedesk.domain.factory.NetworkTicketFactory;
import pe.edu.unmsm.fisi.servicedesk.domain.factory.SoftwareTicketFactory;
import pe.edu.unmsm.fisi.servicedesk.domain.factory.TicketFactory;
import pe.edu.unmsm.fisi.servicedesk.domain.observer.ISlaObserver;
import pe.edu.unmsm.fisi.servicedesk.domain.observer.SlaAlertType;
import pe.edu.unmsm.fisi.servicedesk.domain.observer.SlaBreachEvent;
import pe.edu.unmsm.fisi.servicedesk.domain.observer.SlaBreachNotifier;
import pe.edu.unmsm.fisi.servicedesk.infrastructure.notification.ConsoleLogObserver;
import pe.edu.unmsm.fisi.servicedesk.infrastructure.notification.EmailAlertObserver;
import pe.edu.unmsm.fisi.servicedesk.infrastructure.persistence.InMemoryTicketRepository;
import pe.edu.unmsm.fisi.servicedesk.presentation.controller.DesktopTicketController.UserRole;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Pruebas de Caja Blanca con cobertura de ramas y caminos independientes sobre:
 * Factory Method, Chain of Responsibility, Observer, Ticket, TicketService y DTO/Role mapping.
 */
@DisplayName("Caja Blanca: Cobertura de Ramas en Patrones GoF, Dominio y Servicio")
class WhiteBoxPatternsTest {

    private static final Instant T0 = Instant.parse("2026-11-28T12:00:00Z");

    @Nested
    @DisplayName("TicketFactory y subclases de Ticket")
    class TicketFactoryBranches {

        @Test
        @DisplayName("forCategory retorna la factoría concreta para cada categoría y falla con null")
        void shouldResolveConcreteFactoriesAndRejectNull() {
            assertInstanceOf(HardwareTicketFactory.class, TicketFactory.forCategory(TicketCategory.HARDWARE));
            assertInstanceOf(SoftwareTicketFactory.class, TicketFactory.forCategory(TicketCategory.SOFTWARE));
            assertInstanceOf(NetworkTicketFactory.class, TicketFactory.forCategory(TicketCategory.NETWORK));
            assertInstanceOf(AccessTicketFactory.class, TicketFactory.forCategory(TicketCategory.ACCESS));
            assertThrows(NullPointerException.class, () -> TicketFactory.forCategory(null));
        }

        @ParameterizedTest(name = "Matriz ITIL: {0} x {1} -> {2}")
        @CsvSource({
                "HIGH,   HIGH,   P1_CRITICAL",
                "HIGH,   MEDIUM, P2_HIGH",
                "HIGH,   LOW,    P3_MEDIUM",
                "MEDIUM, HIGH,   P2_HIGH",
                "MEDIUM, MEDIUM, P3_MEDIUM",
                "MEDIUM, LOW,    P4_LOW",
                "LOW,    HIGH,   P3_MEDIUM",
                "LOW,    MEDIUM, P4_LOW",
                "LOW,    LOW,    P4_LOW"
        })
        void shouldCoverAllNineImpactUrgencyMatrixCombinations(
                ImpactLevel impact,
                UrgencyLevel urgency,
                PriorityLevel expected
        ) {
            assertEquals(expected, TicketFactory.resolvePriority(impact, urgency));
        }

        @Test
        @DisplayName("resolvePriority rechaza argumentos nulos")
        void shouldRejectNullArgumentsInResolvePriority() {
            assertThrows(NullPointerException.class, () -> TicketFactory.resolvePriority(null, UrgencyLevel.HIGH));
            assertThrows(NullPointerException.class, () -> TicketFactory.resolvePriority(ImpactLevel.HIGH, null));
        }

        @ParameterizedTest(name = "SLA contractual por categoría {0} y prioridad {1} = {2}h")
        @CsvSource({
                "HARDWARE, P1_CRITICAL, 2.0",
                "HARDWARE, P2_HIGH,     4.0",
                "HARDWARE, P3_MEDIUM,   8.0",
                "HARDWARE, P4_LOW,      24.0",
                "SOFTWARE, P1_CRITICAL, 2.0",
                "SOFTWARE, P2_HIGH,     4.0",
                "SOFTWARE, P3_MEDIUM,   8.0",
                "SOFTWARE, P4_LOW,      24.0",
                "NETWORK,  P1_CRITICAL, 1.5",
                "NETWORK,  P2_HIGH,     3.0",
                "NETWORK,  P3_MEDIUM,   6.0",
                "NETWORK,  P4_LOW,      16.0",
                "ACCESS,   P1_CRITICAL, 1.0",
                "ACCESS,   P2_HIGH,     2.0",
                "ACCESS,   P3_MEDIUM,   4.0",
                "ACCESS,   P4_LOW,      12.0"
        })
        void shouldVerifySlaHoursAndProtocolsForAllSubclassesAndPriorities(
                TicketCategory category,
                PriorityLevel priority,
                double expectedHours
        ) {
            Ticket ticket = switch (category) {
                case HARDWARE -> new HardwareTicket("id", "INC-0001", "T", "D", "u",
                        ImpactLevel.HIGH, UrgencyLevel.HIGH, priority, T0, T0.plus(Duration.ofHours(1)));
                case SOFTWARE -> new SoftwareTicket("id", "INC-0001", "T", "D", "u",
                        ImpactLevel.HIGH, UrgencyLevel.HIGH, priority, T0, T0.plus(Duration.ofHours(1)));
                case NETWORK -> new NetworkTicket("id", "INC-0001", "T", "D", "u",
                        ImpactLevel.HIGH, UrgencyLevel.HIGH, priority, T0, T0.plus(Duration.ofHours(1)));
                case ACCESS -> new AccessTicket("id", "INC-0001", "T", "D", "u",
                        ImpactLevel.HIGH, UrgencyLevel.HIGH, priority, T0, T0.plus(Duration.ofHours(1)));
            };

            assertEquals(expectedHours, ticket.calculateDefaultSlaHours());
            assertNotNull(ticket.getSupportProtocol());
            assertFalse(ticket.getSupportProtocol().isBlank());
        }

        @Test
        @DisplayName("Ramas simulationSlaSeconds: positivo vs null/cero/negativo y validaciones de entrada")
        void shouldBranchBetweenSimulationAndContractualSla() {
            TicketFactory factory = TicketFactory.forCategory(TicketCategory.ACCESS);

            CreateTicketData simData = new CreateTicketData(
                    "Simulado", "Desc", TicketCategory.ACCESS,
                    ImpactLevel.HIGH, UrgencyLevel.HIGH, "u1", 15L
            );
            Ticket simulated = factory.createTicket(simData, T0, 5L);
            assertEquals("INC-0005", simulated.getCode());
            assertEquals(T0.plusSeconds(15), simulated.getDueAt());

            CreateTicketData zeroSimData = new CreateTicketData(
                    "Cero", "Desc", TicketCategory.ACCESS,
                    ImpactLevel.HIGH, UrgencyLevel.HIGH, "u1", 0L
            );
            Ticket fromZero = factory.createTicket(zeroSimData, T0, 6L);
            assertEquals(T0.plus(Duration.ofHours(1)), fromZero.getDueAt());

            CreateTicketData negativeSimData = new CreateTicketData(
                    "Negativo", "Desc", TicketCategory.ACCESS,
                    ImpactLevel.HIGH, UrgencyLevel.HIGH, "u1", -10L
            );
            Ticket fromNegative = factory.createTicket(negativeSimData, T0, 7L);
            assertEquals(T0.plus(Duration.ofHours(1)), fromNegative.getDueAt());

            assertThrows(NullPointerException.class, () -> factory.createTicket(null, T0, 1L));
            assertThrows(NullPointerException.class, () -> factory.createTicket(simData, null, 1L));
            assertThrows(IllegalArgumentException.class, () -> factory.createTicket(simData, T0, -1L));
        }
    }

    @Nested
    @DisplayName("SupportLevelHandler (Chain of Responsibility)")
    class ChainOfResponsibilityBranches {

        @ParameterizedTest(name = "L1 -> L2 para prioridad {0} ({1}x{2})")
        @CsvSource({
                "P2_HIGH,   MEDIUM, HIGH",
                "P3_MEDIUM, MEDIUM, MEDIUM",
                "P4_LOW,    LOW,    LOW"
        })
        void shouldEscalateFromL1ToL2ForNonCriticalPriorities(
                PriorityLevel expectedPriority,
                ImpactLevel impact,
                UrgencyLevel urgency
        ) {
            SupportLevelHandler chain = TicketService.buildDefaultEscalationChain();
            Ticket ticket = createTicket(TicketCategory.SOFTWARE, impact, urgency, null);
            assertEquals(expectedPriority, ticket.getPriority());

            EscalationResult result = chain.handle(ticket, "SLA_BREACH_TIMEOUT", T0.plus(Duration.ofHours(5)));

            assertTrue(result.escalated());
            assertEquals(SupportLevel.LEVEL_1, result.previousLevel());
            assertEquals(SupportLevel.LEVEL_2, result.newLevel());
            assertEquals(TicketStatus.ESCALATED, result.status());
            assertEquals(SupportLevel.LEVEL_2, ticket.getCurrentLevel());
            assertEquals(1, ticket.getEscalationHistory().size());
            assertTrue(result.message().contains("LEVEL_1 a LEVEL_2"));
        }

        @Test
        @DisplayName("L1 -> L3 directo para P1_CRITICAL (fast-track)")
        void shouldFastTrackP1CriticalFromL1DirectlyToL3() {
            SupportLevelHandler chain = TicketService.buildDefaultEscalationChain();
            Ticket ticket = createTicket(TicketCategory.NETWORK, ImpactLevel.HIGH, UrgencyLevel.HIGH, null);
            assertEquals(PriorityLevel.P1_CRITICAL, ticket.getPriority());

            EscalationResult result = chain.handle(ticket, "INCIDENTE_CRITICO", T0.plus(Duration.ofMinutes(95)));

            assertTrue(result.escalated());
            assertEquals(SupportLevel.LEVEL_1, result.previousLevel());
            assertEquals(SupportLevel.LEVEL_3, result.newLevel());
            assertEquals(SupportLevel.LEVEL_3, ticket.getCurrentLevel());
            assertEquals(TicketStatus.ESCALATED, ticket.getStatus());
            assertTrue(result.message().contains("P1_CRITICAL"));
        }

        @Test
        @DisplayName("Delegación en cadena L2 -> L3 y comportamiento terminal en L3")
        void shouldDelegateToL2AndStopAtTerminalL3() {
            SupportLevelHandler chain = TicketService.buildDefaultEscalationChain();
            Ticket ticket = createTicket(TicketCategory.HARDWARE, ImpactLevel.MEDIUM, UrgencyLevel.MEDIUM, 10L);

            EscalationResult step1 = chain.handle(ticket, "Primer escalamiento", T0.plusSeconds(11));
            assertTrue(step1.escalated());
            assertEquals(SupportLevel.LEVEL_2, step1.newLevel());

            EscalationResult step2 = chain.handle(ticket, "Segundo escalamiento", T0.plusSeconds(25));
            assertTrue(step2.escalated());
            assertEquals(SupportLevel.LEVEL_2, step2.previousLevel());
            assertEquals(SupportLevel.LEVEL_3, step2.newLevel());

            EscalationResult step3 = chain.handle(ticket, "Intento en L3", T0.plusSeconds(40));
            assertFalse(step3.escalated());
            assertEquals(SupportLevel.LEVEL_3, step3.previousLevel());
            assertEquals(SupportLevel.LEVEL_3, step3.newLevel());
            assertEquals(2, ticket.getEscalationHistory().size());
            assertTrue(step3.message().contains("LEVEL_3"));
        }

        @Test
        @DisplayName("Ramas nextHandler == null, clamp MIN_SIMULATION_OLA y argumentos nulos")
        void shouldHandleMissingNextHandlerZeroDurationOlaAndNullArguments() {
            SupportLevelHandler l1Only = new L1SupportHandler();
            Ticket level2Ticket = new HardwareTicket(
                    "t-l2", "INC-0010", "Falla L2", "Desc", "usr",
                    ImpactLevel.MEDIUM, UrgencyLevel.MEDIUM, PriorityLevel.P3_MEDIUM,
                    TicketStatus.ESCALATED, SupportLevel.LEVEL_2, null, null,
                    T0, T0.plus(Duration.ofHours(8)), T0.plus(Duration.ofHours(8)), null, false, List.of()
            );

            EscalationResult unhandled = l1Only.handle(level2Ticket, "Sin siguiente", T0.plus(Duration.ofHours(1)));
            assertFalse(unhandled.escalated());
            assertEquals(SupportLevel.LEVEL_2, unhandled.newLevel());
            assertTrue(unhandled.message().contains("No existe un manejador configurado"));

            // Duración original < 1s -> debe aplicar MIN_SIMULATION_OLA (1s) en L1 y L2
            Ticket zeroSlaL1 = new SoftwareTicket(
                    "t-zero-l1", "INC-0011", "Zero L1", "Desc", "usr",
                    ImpactLevel.MEDIUM, UrgencyLevel.MEDIUM, PriorityLevel.P3_MEDIUM,
                    T0, T0
            );
            Instant escTime = T0.plusSeconds(5);
            l1Only.handle(zeroSlaL1, "Clamp L1", escTime);
            assertEquals(escTime.plusSeconds(1), zeroSlaL1.getOlaDueAt());

            SupportLevelHandler l2 = new L2SupportHandler();
            l2.handle(zeroSlaL1, "Clamp L2", escTime.plusSeconds(2));
            assertEquals(escTime.plusSeconds(3), zeroSlaL1.getOlaDueAt());

            SupportLevelHandler l3 = new L3SupportHandler();
            assertThrows(NullPointerException.class, () -> l3.handle(null, "motivo", T0));
            assertThrows(NullPointerException.class, () -> l3.handle(zeroSlaL1, "motivo", null));
            assertThrows(IllegalArgumentException.class, () -> new L1SupportHandler().handle(
                    createTicket(TicketCategory.ACCESS, ImpactLevel.LOW, UrgencyLevel.LOW, 5L),
                    "   ",
                    T0
            ));
        }
    }

    @Nested
    @DisplayName("SlaBreachNotifier (Patrón Observer)")
    class ObserverBranches {

        @Test
        @DisplayName("attach ignora duplicados, rechaza null, detach remueve y aisla RuntimeException")
        void shouldManageObserversAndIsolateRuntimeExceptions() {
            SlaBreachNotifier notifier = new SlaBreachNotifier();
            assertThrows(NullPointerException.class, () -> notifier.attach(null));
            assertDoesNotThrow(() -> notifier.detach(null));

            AtomicInteger counterA = new AtomicInteger();
            AtomicInteger counterB = new AtomicInteger();
            ISlaObserver observerA = event -> counterA.incrementAndGet();
            ISlaObserver failingObserver = event -> {
                throw new RuntimeException("Fallo simulado de canal SMTP");
            };
            ISlaObserver observerB = event -> counterB.incrementAndGet();
            ConsoleLogObserver consoleObserver = new ConsoleLogObserver();
            EmailAlertObserver emailObserver = new EmailAlertObserver();

            notifier.attach(observerA);
            notifier.attach(observerA); // duplicado ignorado
            notifier.attach(failingObserver);
            notifier.attach(observerB);
            notifier.attach(consoleObserver);
            notifier.attach(emailObserver);

            SlaBreachEvent event = new SlaBreachEvent(
                    "evt-1", "t-1", "INC-0001", "Caída VPN",
                    TicketCategory.NETWORK, PriorityLevel.P1_CRITICAL,
                    SupportLevel.LEVEL_1, SlaAlertType.BREACHED,
                    T0.plus(Duration.ofMinutes(90)), T0.plus(Duration.ofMinutes(91)), "SLA_BREACH_TIMEOUT"
            );

            assertDoesNotThrow(() -> notifier.notifyObservers(event));
            assertEquals(1, counterA.get(), "Observador duplicado solo debe notificarse una vez");
            assertEquals(1, counterB.get(), "Observador posterior debe ejecutarse pese a excepción previa");
            assertEquals(1, consoleObserver.getRecentLogs().size());
            assertEquals(1, emailObserver.getAuditLog().size());

            notifier.detach(observerA);
            notifier.notifyObservers(event);
            assertEquals(1, counterA.get(), "Observador desuscrito no debe recibir más notificaciones");
            assertEquals(2, counterB.get());

            assertThrows(NullPointerException.class, () -> notifier.notifyObservers(null));
        }
    }

    @Nested
    @DisplayName("Ciclo de vida de Ticket, TicketService, TicketDTO y UserRole")
    class TicketLifecycleAndServiceBranches {

        @Test
        @DisplayName("Transiciones válidas completas y excepciones de estado inválido en Ticket")
        void shouldEnforceTicketLifecycleStateMachine() {
            Ticket ticket = createTicket(TicketCategory.HARDWARE, ImpactLevel.MEDIUM, UrgencyLevel.HIGH, 120L);
            assertEquals(TicketStatus.OPEN, ticket.getStatus());
            assertTrue(ticket.isActive());

            // No se puede cerrar ni reabrir en OPEN
            assertThrows(IllegalStateException.class, ticket::close);
            assertThrows(IllegalStateException.class, ticket::reopen);

            // OPEN -> IN_PROGRESS
            assertThrows(IllegalArgumentException.class, () -> ticket.takeTicket("  "));
            ticket.takeTicket("  Agente N1  ");
            assertEquals(TicketStatus.IN_PROGRESS, ticket.getStatus());
            assertEquals("Agente N1", ticket.getAssignedAgent());
            assertThrows(IllegalStateException.class, ticket::close);

            // IN_PROGRESS -> ESCALATED (con nextLevelOla null / zero -> olaDueAt = timestamp)
            assertThrows(IllegalArgumentException.class, () -> ticket.escalate(SupportLevel.LEVEL_2, " ", T0, null));
            ticket.escalate(SupportLevel.LEVEL_2, "Requiere especialista", T0.plusSeconds(30), Duration.ZERO);
            assertEquals(TicketStatus.ESCALATED, ticket.getStatus());
            assertNull(ticket.getAssignedAgent());
            assertEquals(T0.plusSeconds(30), ticket.getOlaDueAt());

            // ESCALATED -> IN_PROGRESS -> RESOLVED
            ticket.takeTicket("Agente N2");
            assertThrows(IllegalArgumentException.class, () -> ticket.resolve("  ", T0));
            ticket.resolve("  Reemplazo completado  ", T0.plusSeconds(60));
            assertEquals(TicketStatus.RESOLVED, ticket.getStatus());
            assertEquals("Reemplazo completado", ticket.getResolutionNotes());
            assertEquals(T0.plusSeconds(60), ticket.getResolvedAt());
            assertFalse(ticket.isActive());

            // RESOLVED -> IN_PROGRESS vía reopen()
            ticket.reopen();
            assertEquals(TicketStatus.IN_PROGRESS, ticket.getStatus());
            assertNull(ticket.getResolvedAt());
            assertTrue(ticket.isActive());

            // IN_PROGRESS -> RESOLVED -> CLOSED
            ticket.resolve("Solución definitiva verificada", T0.plusSeconds(90));
            ticket.close();
            assertEquals(TicketStatus.CLOSED, ticket.getStatus());
            assertFalse(ticket.isActive());

            // En CLOSED ninguna mutación de ciclo de vida está permitida
            assertThrows(IllegalStateException.class, () -> ticket.takeTicket("Agente"));
            assertThrows(IllegalStateException.class, () -> ticket.escalate(SupportLevel.LEVEL_3, "x", T0, Duration.ofMinutes(1)));
            assertThrows(IllegalStateException.class, () -> ticket.resolve("x", T0));
            assertThrows(IllegalStateException.class, ticket::close);
            assertThrows(IllegalStateException.class, ticket::reopen);
        }

        @Test
        @DisplayName("TicketService: verifyAndEscalateTicket, evaluateActiveTicketsSla, manualEscalate, simulateSlaExpiration y listTicketsByLevel")
        void shouldCoverAllTicketServiceBranches() {
            InMemoryTicketRepository repo = new InMemoryTicketRepository();
            SlaBreachNotifier notifier = new SlaBreachNotifier();
            List<SlaBreachEvent> events = new ArrayList<>();
            notifier.attach(events::add);

            TicketService service = new TicketService(repo, notifier, TicketService.buildDefaultEscalationChain());

            Ticket t1 = service.createTicket(new CreateTicketDTO(
                    "Impresora sin red", "Error IP", "HARDWARE", "MEDIUM", "HIGH", "usr-1", 100L
            ), T0);
            Ticket t2 = service.createTicket(new CreateTicketDTO(
                    "VPN caída", "Sin túnel", "NETWORK", "HIGH", "HIGH", "usr-2", 100L
            ), T0);

            // 1) Activo vigente sin llegar a umbral
            EscalationResult okRes = service.verifyAndEscalateTicket(t1.getId(), T0.plusSeconds(10));
            assertFalse(okRes.escalated());
            assertTrue(okRes.message().contains("SLA vigente"));
            assertTrue(events.isEmpty());

            // 2) Near breach (P2 umbral 75% de 100s = 75s) -> solo 1 notificación aunque se evalúe dos veces
            EscalationResult nearRes = service.verifyAndEscalateTicket(t1.getId(), T0.plusSeconds(75));
            assertFalse(nearRes.escalated());
            assertTrue(nearRes.message().contains("NEAR_BREACH"));
            assertEquals(1, events.size());
            assertEquals(SlaAlertType.NEAR_BREACH, events.get(0).alertType());

            EscalationResult nearRepeat = service.verifyAndEscalateTicket(t1.getId(), T0.plusSeconds(80));
            assertFalse(nearRepeat.escalated());
            assertTrue(nearRepeat.message().contains("SLA vigente"));
            assertEquals(1, events.size());

            // 3) Breach en L1 -> escala a L2 y emite BREACHED
            EscalationResult breachL1 = service.verifyAndEscalateTicket(t1.getId(), T0.plusSeconds(101));
            assertTrue(breachL1.escalated());
            assertEquals(SupportLevel.LEVEL_2, breachL1.newLevel());
            assertEquals(SlaAlertType.BREACHED, events.get(1).alertType());

            // 4) En L2 aún con OLA vigente (olaDueAt = T0+101+100 = T0+201), no escala antes del OLA
            EscalationResult l2Active = service.verifyAndEscalateTicket(t1.getId(), T0.plusSeconds(150));
            assertFalse(l2Active.escalated());

            // 5) Breach de OLA en L2 -> escala a L3
            EscalationResult breachL2 = service.verifyAndEscalateTicket(t1.getId(), T0.plusSeconds(202));
            assertTrue(breachL2.escalated());
            assertEquals(SupportLevel.LEVEL_3, breachL2.newLevel());

            // 6) evaluateActiveTicketsSla detecta near-breach en t2 (sin cambios en t1 que está en L3 sin breach L3)
            List<EscalationResult> batchResults = service.evaluateActiveTicketsSla(T0.plusSeconds(80));
            assertEquals(1, batchResults.size());
            assertEquals(t2.getId(), batchResults.get(0).ticketId());

            // 7) listTicketsByLevel
            assertEquals(1, service.listTicketsByLevel(SupportLevel.LEVEL_1).size());
            assertEquals(1, service.listTicketsByLevel(SupportLevel.LEVEL_3).size());
            assertTrue(service.listTicketsByLevel(SupportLevel.LEVEL_2).isEmpty());
            assertThrows(NullPointerException.class, () -> service.listTicketsByLevel(null));

            // 8) manualEscalate en ticket activo vs L3 vs inactivo
            EscalationResult manualOnL3 = service.manualEscalate(t1.getId(), "Sigue en L3", T0.plusSeconds(210));
            assertFalse(manualOnL3.escalated());

            // simulateSlaExpiration en t2 (P1_CRITICAL -> L1 a L3)
            Ticket expiredT2 = service.simulateSlaExpiration(t2.getId(), T0.plusSeconds(120));
            assertEquals(SupportLevel.LEVEL_3, expiredT2.getCurrentLevel());
            assertEquals(TicketStatus.ESCALATED, expiredT2.getStatus());

            // Ciclo take -> resolve -> reopen -> resolve -> close vía TicketService
            service.takeTicket(t1.getId(), "Arquitecto N3");
            service.resolveTicket(t1.getId(), "Parche aplicado", T0.plusSeconds(220));
            service.reopenTicket(t1.getId());
            service.resolveTicket(t1.getId(), "Validado en producción", T0.plusSeconds(230));
            Ticket closed = service.closeTicket(t1.getId());
            assertEquals(TicketStatus.CLOSED, closed.getStatus());

            // 9) Inactivo en verifyAndEscalateTicket y manualEscalate
            EscalationResult inactiveVerify = service.verifyAndEscalateTicket(t1.getId(), T0.plusSeconds(300));
            assertFalse(inactiveVerify.escalated());
            assertTrue(inactiveVerify.message().contains("Ticket inactivo"));

            assertThrows(IllegalStateException.class,
                    () -> service.manualEscalate(t1.getId(), "No debe escalar", T0.plusSeconds(300)));
            assertThrows(IllegalArgumentException.class,
                    () -> service.manualEscalate(t2.getId(), "   ", T0.plusSeconds(300)));
            assertThrows(NoSuchElementException.class,
                    () -> service.verifyAndEscalateTicket("inexistente", T0));
            assertThrows(IllegalArgumentException.class,
                    () -> service.getTicket("   "));
        }

        @Test
        @DisplayName("UserRole.fromCli y TicketDTO.fromEntity cubren todas las variantes")
        void shouldMapUserRolesAndTicketDtoAccurately() {
            assertEquals(UserRole.SUPPORT_N1, UserRole.fromCli(null));
            assertEquals(UserRole.SUPPORT_N1, UserRole.fromCli("   "));
            assertEquals(UserRole.REQUESTER, UserRole.fromCli("solicitante"));
            assertEquals(UserRole.REQUESTER, UserRole.fromCli("USER"));
            assertEquals(UserRole.SUPPORT_N1, UserRole.fromCli("l1"));
            assertEquals(UserRole.SUPPORT_N2, UserRole.fromCli("LEVEL_2"));
            assertEquals(UserRole.SUPPORT_N3, UserRole.fromCli("n3"));
            assertEquals(UserRole.GLOBAL_VIEW, UserRole.fromCli("ogti"));
            assertEquals(UserRole.GLOBAL_VIEW, UserRole.fromCli("ADMIN"));
            assertThrows(IllegalArgumentException.class, () -> UserRole.fromCli("GUEST"));

            assertFalse(UserRole.REQUESTER.isSupportRole());
            assertNull(UserRole.REQUESTER.getSupportLevel());
            assertTrue(UserRole.SUPPORT_N2.isSupportRole());
            assertEquals(SupportLevel.LEVEL_2, UserRole.SUPPORT_N2.getSupportLevel());
            assertEquals("Soporte N2", UserRole.SUPPORT_N2.getDisplayName());
            assertEquals("Soporte N2", UserRole.SUPPORT_N2.toString());

            Ticket ticket = createTicket(TicketCategory.ACCESS, ImpactLevel.HIGH, UrgencyLevel.MEDIUM, null);
            TicketDTO activeDto = TicketDTO.fromEntity(ticket, T0.plus(Duration.ofHours(1)));
            assertEquals(ticket.getId(), activeDto.id());
            assertEquals(ticket.getCode(), activeDto.code());
            assertEquals(TicketCategory.ACCESS, activeDto.category());
            assertEquals(PriorityLevel.P2_HIGH, activeDto.priority());
            assertFalse(activeDto.slaBreached());
            assertEquals(3600L, activeDto.remainingSeconds());
            assertEquals(ticket.getSupportProtocol(), activeDto.supportProtocol());

            TicketDTO breachedDto = TicketDTO.fromEntity(ticket, T0.plus(Duration.ofHours(3)));
            assertTrue(breachedDto.slaBreached());
            assertEquals(-3600L, breachedDto.remainingSeconds());
        }
    }

    private static Ticket createTicket(
            TicketCategory category,
            ImpactLevel impact,
            UrgencyLevel urgency,
            Long simulationSlaSeconds
    ) {
        return TicketFactory.forCategory(category).createTicket(
                new CreateTicketData(
                        "Incidencia prueba",
                        "Descripción prueba",
                        category,
                        impact,
                        urgency,
                        "usr-test",
                        simulationSlaSeconds
                ),
                T0,
                1L
        );
    }
}
