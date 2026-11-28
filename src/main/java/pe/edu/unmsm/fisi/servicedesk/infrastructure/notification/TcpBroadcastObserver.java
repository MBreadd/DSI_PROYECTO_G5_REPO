package pe.edu.unmsm.fisi.servicedesk.infrastructure.notification;

import pe.edu.unmsm.fisi.servicedesk.domain.observer.ISlaObserver;
import pe.edu.unmsm.fisi.servicedesk.domain.observer.SlaBreachEvent;
import pe.edu.unmsm.fisi.servicedesk.infrastructure.network.ServiceDeskTcpServer;

import java.util.Objects;

/** Observador concreto que difunde alertas SLA en tiempo real por Sockets TCP a los clientes conectados. */
public class TcpBroadcastObserver implements ISlaObserver {

    private final ServiceDeskTcpServer server;

    public TcpBroadcastObserver(ServiceDeskTcpServer server) {
        this.server = Objects.requireNonNull(server, "server requerido");
    }

    @Override
    public void onSlaBreached(SlaBreachEvent event) {
        Objects.requireNonNull(event, "event requerido");
        server.broadcastEvent("SLA_ALERT", event);
    }
}
