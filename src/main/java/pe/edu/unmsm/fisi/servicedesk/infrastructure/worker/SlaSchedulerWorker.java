package pe.edu.unmsm.fisi.servicedesk.infrastructure.worker;

import pe.edu.unmsm.fisi.servicedesk.application.services.ITicketService;
import pe.edu.unmsm.fisi.servicedesk.domain.chain.EscalationResult;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/** Worker concurrente periódico que monitorea los SLA de tickets activos sin bloquear hilos de red o UI. */
public class SlaSchedulerWorker {

    private final ITicketService ticketService;
    private final long intervalSeconds;
    private final Consumer<List<EscalationResult>> onEscalations;
    private final AtomicBoolean running = new AtomicBoolean(false);
    private volatile ScheduledExecutorService executor;

    public SlaSchedulerWorker(ITicketService ticketService, long intervalSeconds) {
        this(ticketService, intervalSeconds, null);
    }

    public SlaSchedulerWorker(
            ITicketService ticketService,
            long intervalSeconds,
            Consumer<List<EscalationResult>> onEscalations
    ) {
        this.ticketService = Objects.requireNonNull(ticketService, "ticketService requerido");
        if (intervalSeconds <= 0) {
            throw new IllegalArgumentException("intervalSeconds debe ser mayor a 0");
        }
        this.intervalSeconds = intervalSeconds;
        this.onEscalations = onEscalations;
    }

    public synchronized void start() {
        if (!running.compareAndSet(false, true)) {
            return;
        }
        ScheduledExecutorService scheduled = Executors.newSingleThreadScheduledExecutor(runnable -> {
            Thread thread = new Thread(runnable, "sla-scheduler-worker");
            thread.setDaemon(true);
            return thread;
        });
        this.executor = scheduled;
        scheduled.scheduleAtFixedRate(this::runEvaluationCycle, intervalSeconds, intervalSeconds, TimeUnit.SECONDS);
    }

    public synchronized void stop() {
        if (!running.compareAndSet(true, false)) {
            return;
        }
        ScheduledExecutorService current = this.executor;
        this.executor = null;
        if (current != null) {
            current.shutdownNow();
        }
    }

    public boolean isRunning() {
        return running.get();
    }

    private void runEvaluationCycle() {
        if (!running.get()) {
            return;
        }
        try {
            List<EscalationResult> results = ticketService.evaluateActiveTicketsSla(Instant.now());
            if (onEscalations != null && results != null && !results.isEmpty()) {
                onEscalations.accept(results);
            }
        } catch (Exception ex) {
            System.err.println("[SLA-WORKER] Error durante evaluación periódica de SLA: " + ex.getMessage());
        }
    }
}
