package pe.edu.unmsm.fisi.servicedesk.integration;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import pe.edu.unmsm.fisi.servicedesk.application.dto.CreateTicketDTO;
import pe.edu.unmsm.fisi.servicedesk.application.dto.TicketDTO;
import pe.edu.unmsm.fisi.servicedesk.application.services.TicketService;
import pe.edu.unmsm.fisi.servicedesk.domain.entities.EscalationRecord;
import pe.edu.unmsm.fisi.servicedesk.domain.entities.HardwareTicket;
import pe.edu.unmsm.fisi.servicedesk.domain.entities.Ticket;
import pe.edu.unmsm.fisi.servicedesk.domain.enums.PriorityLevel;
import pe.edu.unmsm.fisi.servicedesk.domain.enums.SupportLevel;
import pe.edu.unmsm.fisi.servicedesk.domain.enums.TicketCategory;
import pe.edu.unmsm.fisi.servicedesk.domain.enums.TicketStatus;
import pe.edu.unmsm.fisi.servicedesk.domain.observer.SlaAlertType;
import pe.edu.unmsm.fisi.servicedesk.domain.observer.SlaBreachEvent;
import pe.edu.unmsm.fisi.servicedesk.domain.observer.SlaBreachNotifier;
import pe.edu.unmsm.fisi.servicedesk.infrastructure.network.ServiceDeskTcpClient;
import pe.edu.unmsm.fisi.servicedesk.infrastructure.network.ServiceDeskTcpServer;
import pe.edu.unmsm.fisi.servicedesk.infrastructure.notification.ConsoleLogObserver;
import pe.edu.unmsm.fisi.servicedesk.infrastructure.notification.EmailAlertObserver;
import pe.edu.unmsm.fisi.servicedesk.infrastructure.notification.TcpBroadcastObserver;
import pe.edu.unmsm.fisi.servicedesk.infrastructure.persistence.SqliteTicketRepository;
import pe.edu.unmsm.fisi.servicedesk.infrastructure.worker.SlaSchedulerWorker;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Prueba de integración end-to-end sobre red TCP loopback (NDJSON),
 * worker automático de monitoreo SLA, observadores y persistencia SQLite real.
 */
@DisplayName("Integración E2E: TCP Loopback + Worker SLA + Observers + SQLite")
class TcpLanAndSqliteIntegrationTest {

    @TempDir
    Path tempDir;

    @Test
    @DisplayName("Flujo vertical completo: creación TCP, push SLA_ALERT, escalamiento automático en SQLite y cierre")
    void shouldExecuteFullVerticalSliceOverTcpAndPersistInSqlite() throws Exception {
        Path dbFile = tempDir.resolve("servicedesk-test.db");
        String dbPath = dbFile.toString();

        SqliteTicketRepository repository = new SqliteTicketRepository(dbPath);
        SlaBreachNotifier notifier = new SlaBreachNotifier();
        ConsoleLogObserver consoleObserver = new ConsoleLogObserver();
        EmailAlertObserver emailObserver = new EmailAlertObserver();
        notifier.attach(consoleObserver);
        notifier.attach(emailObserver);

        TicketService ticketService = new TicketService(
                repository,
                notifier,
                TicketService.buildDefaultEscalationChain()
        );
        ServiceDeskTcpServer server = new ServiceDeskTcpServer(0, ticketService);
        notifier.attach(new TcpBroadcastObserver(server));
        SlaSchedulerWorker worker = new SlaSchedulerWorker(ticketService, 1);

        ServiceDeskTcpClient requesterClient = null;
        ServiceDeskTcpClient agentN2Client = null;

        try {
            server.start();
            assertTrue(server.isRunning());
            int port = server.getPort();
            assertTrue(port > 0);

            worker.start();
            assertTrue(worker.isRunning());

            requesterClient = new ServiceDeskTcpClient("127.0.0.1", port);
            agentN2Client = new ServiceDeskTcpClient("127.0.0.1", port);

            CountDownLatch breachedAlertLatch = new CountDownLatch(1);
            AtomicReference<SlaBreachEvent> breachedEventRef = new AtomicReference<>();
            List<SlaBreachEvent> receivedAlerts = new CopyOnWriteArrayList<>();

            agentN2Client.setOnSlaAlert(event -> {
                receivedAlerts.add(event);
                if (event.alertType() == SlaAlertType.BREACHED) {
                    breachedEventRef.compareAndSet(null, event);
                    breachedAlertLatch.countDown();
                }
            });

            requesterClient.connect();
            agentN2Client.connect();
            assertTrue(requesterClient.ping(), "Cliente 1 (Solicitante) debe responder PING");
            assertTrue(agentN2Client.ping(), "Cliente 2 (Agente N2) debe responder PING");
            assertEquals(2, server.getConnectedClientCount());

            // Cliente 1 crea ticket HARDWARE (MEDIUM/HIGH -> P2_HIGH) con SLA simulado de 2s
            CreateTicketDTO createDto = new CreateTicketDTO(
                    "Falla crítica de servidor de impresión",
                    "Fuente de poder intermitente en módulo de mesa de partes",
                    "HARDWARE",
                    "MEDIUM",
                    "HIGH",
                    "solicitante.ogti",
                    2L
            );

            TicketDTO createdDto = requesterClient.createTicket(createDto);
            assertNotNull(createdDto.id());
            assertEquals("INC-0001", createdDto.code());
            assertEquals(TicketCategory.HARDWARE, createdDto.category());
            assertEquals(PriorityLevel.P2_HIGH, createdDto.priority());
            assertEquals(SupportLevel.LEVEL_1, createdDto.currentLevel());
            assertEquals(TicketStatus.OPEN, createdDto.status());
            assertTrue(createdDto.escalationHistory().isEmpty());

            // Validar persistencia inicial y rehidratación con una segunda instancia de SqliteTicketRepository
            assertTrue(Files.exists(dbFile));
            SqliteTicketRepository rehydratingRepo = new SqliteTicketRepository(dbPath);
            Ticket persistedInitial = rehydratingRepo.findById(createdDto.id()).orElseThrow();
            assertInstanceOf(HardwareTicket.class, persistedInitial);
            assertEquals(SupportLevel.LEVEL_1, persistedInitial.getCurrentLevel());
            assertEquals(TicketStatus.OPEN, persistedInitial.getStatus());

            // Esperar disparo automático del SlaSchedulerWorker (máx 8 segundos)
            boolean alertReceived = breachedAlertLatch.await(8, TimeUnit.SECONDS);
            assertTrue(alertReceived, "Cliente 2 debe recibir evento push SLA_ALERT (BREACHED) vía TCP");

            SlaBreachEvent breachedEvent = breachedEventRef.get();
            assertNotNull(breachedEvent);
            assertEquals(createdDto.id(), breachedEvent.ticketId());
            assertEquals(createdDto.code(), breachedEvent.ticketCode());
            assertEquals(SlaAlertType.BREACHED, breachedEvent.alertType());
            assertEquals(SupportLevel.LEVEL_1, breachedEvent.currentLevel());
            assertEquals("SLA_BREACH_TIMEOUT", breachedEvent.reason());
            assertFalse(consoleObserver.getRecentLogs().isEmpty(), "ConsoleLogObserver debe registrar la alerta");
            assertFalse(emailObserver.getAuditLog().isEmpty(), "EmailAlertObserver debe registrar el despacho");

            // El notifyObservers ocurre justo antes de repository.update(ticket); esperar brevemente confirmación en SQLite
            Ticket escalatedInDb = awaitEscalationInSqlite(rehydratingRepo, createdDto.id(), 2000L);
            assertEquals(SupportLevel.LEVEL_2, escalatedInDb.getCurrentLevel());
            assertEquals(TicketStatus.ESCALATED, escalatedInDb.getStatus());
            assertEquals(1, escalatedInDb.getEscalationHistory().size());

            EscalationRecord escRecord = escalatedInDb.getEscalationHistory().get(0);
            assertEquals(createdDto.id(), escRecord.ticketId());
            assertEquals(SupportLevel.LEVEL_1, escRecord.fromLevel());
            assertEquals(SupportLevel.LEVEL_2, escRecord.toLevel());
            assertEquals("SLA_BREACH_TIMEOUT", escRecord.reason());

            // Flujo completo de atención por Cliente 2 (Agente N2) sobre TCP
            TicketDTO takenDto = agentN2Client.takeTicket(createdDto.id(), "Agente N2");
            assertEquals(TicketStatus.IN_PROGRESS, takenDto.status());
            assertEquals("Agente N2", takenDto.assignedAgent());
            assertEquals(SupportLevel.LEVEL_2, takenDto.currentLevel());

            TicketDTO resolvedDto = agentN2Client.resolveTicket(
                    createdDto.id(),
                    "Fuente de poder reemplazada y pruebas de impresión OK"
            );
            assertEquals(TicketStatus.RESOLVED, resolvedDto.status());
            assertNotNull(resolvedDto.resolvedAt());
            assertEquals("Fuente de poder reemplazada y pruebas de impresión OK", resolvedDto.resolutionNotes());

            TicketDTO closedDto = agentN2Client.closeTicket(createdDto.id());
            assertEquals(TicketStatus.CLOSED, closedDto.status());
            assertTrue(agentN2Client.ping(), "Cliente 2 debe seguir conectado y respondiendo PING");

            // Rehidratación final desde nueva instancia SqliteTicketRepository
            SqliteTicketRepository finalRepo = new SqliteTicketRepository(dbPath);
            Ticket finalTicket = finalRepo.findById(createdDto.id()).orElseThrow();
            assertEquals(TicketStatus.CLOSED, finalTicket.getStatus());
            assertEquals(SupportLevel.LEVEL_2, finalTicket.getCurrentLevel());
            assertEquals("Agente N2", finalTicket.getAssignedAgent());
            assertEquals(1, finalTicket.getEscalationHistory().size());
            assertTrue(receivedAlerts.stream().anyMatch(e -> e.alertType() == SlaAlertType.BREACHED));
        } finally {
            if (requesterClient != null) {
                requesterClient.close();
            }
            if (agentN2Client != null) {
                agentN2Client.close();
            }
            worker.stop();
            server.stop();
        }
    }

    private static Ticket awaitEscalationInSqlite(
            SqliteTicketRepository repo,
            String ticketId,
            long timeoutMillis
    ) throws InterruptedException {
        long deadline = System.currentTimeMillis() + timeoutMillis;
        Ticket latest = repo.findById(ticketId).orElseThrow();
        while (System.currentTimeMillis() < deadline) {
            if (latest.getStatus() == TicketStatus.ESCALATED
                    && latest.getCurrentLevel() == SupportLevel.LEVEL_2
                    && !latest.getEscalationHistory().isEmpty()) {
                return latest;
            }
            Thread.sleep(50);
            latest = repo.findById(ticketId).orElseThrow();
        }
        return latest;
    }
}
