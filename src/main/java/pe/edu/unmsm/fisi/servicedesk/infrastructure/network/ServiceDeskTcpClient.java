package pe.edu.unmsm.fisi.servicedesk.infrastructure.network;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.reflect.TypeToken;
import pe.edu.unmsm.fisi.servicedesk.application.dto.CreateTicketDTO;
import pe.edu.unmsm.fisi.servicedesk.application.dto.TicketDTO;
import pe.edu.unmsm.fisi.servicedesk.domain.chain.EscalationResult;
import pe.edu.unmsm.fisi.servicedesk.domain.observer.SlaBreachEvent;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.lang.reflect.Type;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/** Cliente TCP NDJSON con hilo lector dedicado para correlación de solicitudes y recepción push de eventos. */
public class ServiceDeskTcpClient implements AutoCloseable {

    private static final long REQUEST_TIMEOUT_SECONDS = 10L;
    private static final int CONNECT_TIMEOUT_MILLIS = 5000;
    private static final Type TICKET_LIST_TYPE = new TypeToken<List<TicketDTO>>() { }.getType();

    private final String host;
    private final int port;
    private final Gson gson = JsonCodec.gson();
    private final ConcurrentHashMap<String, CompletableFuture<TcpProtocolMessage>> pendingRequests = new ConcurrentHashMap<>();
    private final Object writeLock = new Object();
    private final AtomicBoolean connected = new AtomicBoolean(false);
    private final AtomicBoolean closing = new AtomicBoolean(false);

    private volatile Socket socket;
    private volatile BufferedWriter writer;
    private volatile Thread readerThread;

    private volatile Consumer<SlaBreachEvent> onSlaAlert;
    private volatile Runnable onTicketsChanged;
    private volatile Consumer<String> onDisconnected;

    public ServiceDeskTcpClient(String host, int port) {
        if (host == null || host.isBlank()) {
            throw new IllegalArgumentException("host no puede estar vacío");
        }
        if (port <= 0 || port > 65535) {
            throw new IllegalArgumentException("Puerto TCP inválido: " + port);
        }
        this.host = host.trim();
        this.port = port;
    }

    public synchronized void connect() throws IOException {
        if (isConnected()) {
            return;
        }
        closing.set(false);
        Socket tcpSocket = new Socket();
        tcpSocket.connect(new InetSocketAddress(host, port), CONNECT_TIMEOUT_MILLIS);

        BufferedReader reader = new BufferedReader(
                new InputStreamReader(tcpSocket.getInputStream(), StandardCharsets.UTF_8));
        BufferedWriter out = new BufferedWriter(
                new OutputStreamWriter(tcpSocket.getOutputStream(), StandardCharsets.UTF_8));

        this.socket = tcpSocket;
        this.writer = out;
        this.connected.set(true);

        Thread thread = new Thread(() -> readLoop(reader), "servicedesk-tcp-client-reader");
        thread.setDaemon(true);
        this.readerThread = thread;
        thread.start();
    }

    public boolean isConnected() {
        Socket s = this.socket;
        return connected.get() && s != null && s.isConnected() && !s.isClosed();
    }

    @Override
    public synchronized void close() {
        closing.set(true);
        connected.set(false);
        Socket s = this.socket;
        this.socket = null;
        this.writer = null;
        if (s != null) {
            try {
                s.close();
            } catch (IOException ignored) {
            }
        }
        failPendingRequests("Cliente TCP cerrado");
        Thread reader = this.readerThread;
        this.readerThread = null;
        if (reader != null && reader != Thread.currentThread()) {
            reader.interrupt();
        }
    }

    public void setOnSlaAlert(Consumer<SlaBreachEvent> onSlaAlert) {
        this.onSlaAlert = onSlaAlert;
    }

    public void setOnTicketsChanged(Runnable onTicketsChanged) {
        this.onTicketsChanged = onTicketsChanged;
    }

    public void setOnDisconnected(Consumer<String> onDisconnected) {
        this.onDisconnected = onDisconnected;
    }

    public boolean ping() {
        if (!isConnected()) {
            return false;
        }
        try {
            TcpProtocolMessage response = sendRequest("PING", null);
            String value = gson.fromJson(response.payload(), String.class);
            return "PONG".equals(value);
        } catch (RuntimeException ex) {
            return false;
        }
    }

    public TicketDTO createTicket(CreateTicketDTO dto) {
        Objects.requireNonNull(dto, "dto requerido");
        TcpProtocolMessage response = sendRequest("CREATE_TICKET", dto);
        return gson.fromJson(response.payload(), TicketDTO.class);
    }

    public List<TicketDTO> listTickets() {
        TcpProtocolMessage response = sendRequest("LIST_TICKETS", null);
        List<TicketDTO> list = gson.fromJson(response.payload(), TICKET_LIST_TYPE);
        return list != null ? List.copyOf(list) : List.of();
    }

    public TicketDTO getTicket(String ticketId) {
        TcpProtocolMessage response = sendRequest("GET_TICKET", ticketIdPayload(ticketId));
        return gson.fromJson(response.payload(), TicketDTO.class);
    }

    public TicketDTO takeTicket(String ticketId, String agentName) {
        JsonObject payload = ticketIdPayload(ticketId);
        payload.addProperty("agentName", agentName);
        TcpProtocolMessage response = sendRequest("TAKE_TICKET", payload);
        return gson.fromJson(response.payload(), TicketDTO.class);
    }

    public EscalationResult verifySla(String ticketId) {
        TcpProtocolMessage response = sendRequest("VERIFY_SLA", ticketIdPayload(ticketId));
        return gson.fromJson(response.payload(), EscalationResult.class);
    }

    public EscalationResult manualEscalate(String ticketId, String reason) {
        JsonObject payload = ticketIdPayload(ticketId);
        payload.addProperty("reason", reason);
        TcpProtocolMessage response = sendRequest("MANUAL_ESCALATE", payload);
        return gson.fromJson(response.payload(), EscalationResult.class);
    }

    public TicketDTO resolveTicket(String ticketId, String resolutionNotes) {
        JsonObject payload = ticketIdPayload(ticketId);
        payload.addProperty("resolutionNotes", resolutionNotes);
        TcpProtocolMessage response = sendRequest("RESOLVE_TICKET", payload);
        return gson.fromJson(response.payload(), TicketDTO.class);
    }

    public TicketDTO closeTicket(String ticketId) {
        TcpProtocolMessage response = sendRequest("CLOSE_TICKET", ticketIdPayload(ticketId));
        return gson.fromJson(response.payload(), TicketDTO.class);
    }

    public TicketDTO reopenTicket(String ticketId) {
        TcpProtocolMessage response = sendRequest("REOPEN_TICKET", ticketIdPayload(ticketId));
        return gson.fromJson(response.payload(), TicketDTO.class);
    }

    public TicketDTO simulateSlaExpiration(String ticketId) {
        TcpProtocolMessage response = sendRequest("SIMULATE_EXPIRE", ticketIdPayload(ticketId));
        return gson.fromJson(response.payload(), TicketDTO.class);
    }

    private static JsonObject ticketIdPayload(String ticketId) {
        JsonObject payload = new JsonObject();
        payload.addProperty("ticketId", ticketId);
        return payload;
    }

    private TcpProtocolMessage sendRequest(String action, Object payloadObj) {
        if (!isConnected()) {
            throw new IllegalStateException("El cliente TCP no está conectado");
        }
        String requestId = UUID.randomUUID().toString();
        JsonElement payloadTree = payloadObj instanceof JsonElement element
                ? element
                : (payloadObj != null ? gson.toJsonTree(payloadObj) : null);
        TcpProtocolMessage request = TcpProtocolMessage.request(requestId, action, payloadTree);
        String line = gson.toJson(request);

        CompletableFuture<TcpProtocolMessage> future = new CompletableFuture<>();
        pendingRequests.put(requestId, future);

        try {
            synchronized (writeLock) {
                BufferedWriter out = this.writer;
                if (out == null || !isConnected()) {
                    throw new IllegalStateException("Conexión TCP no disponible");
                }
                out.write(line);
                out.newLine();
                out.flush();
            }

            TcpProtocolMessage response = future.get(REQUEST_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            if (!response.ok()) {
                throw new IllegalStateException(response.error() != null ? response.error() : "Error remoto desconocido");
            }
            return response;
        } catch (IOException ex) {
            throw new IllegalStateException("Error enviando solicitud TCP (" + action + "): " + ex.getMessage(), ex);
        } catch (TimeoutException ex) {
            throw new IllegalStateException("Timeout esperando respuesta TCP para acción " + action, ex);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Hilo interrumpido esperando respuesta TCP para " + action, ex);
        } catch (ExecutionException ex) {
            Throwable cause = ex.getCause();
            if (cause instanceof RuntimeException runtimeEx) {
                throw runtimeEx;
            }
            throw new IllegalStateException("Fallo ejecutando solicitud TCP (" + action + "): " + ex.getMessage(), cause);
        } finally {
            pendingRequests.remove(requestId);
        }
    }

    private void readLoop(BufferedReader reader) {
        String disconnectReason = "Conexión cerrada por el servidor";
        try {
            String line;
            while ((line = reader.readLine()) != null) {
                if (line.isBlank()) {
                    continue;
                }
                dispatchIncomingLine(line);
            }
        } catch (IOException ex) {
            disconnectReason = ex.getMessage() != null ? ex.getMessage() : "Error de lectura en socket TCP";
        } finally {
            connected.set(false);
            failPendingRequests(disconnectReason);
            if (!closing.get()) {
                Consumer<String> listener = this.onDisconnected;
                if (listener != null) {
                    try {
                        listener.accept(disconnectReason);
                    } catch (Exception ignored) {
                    }
                }
            }
        }
    }

    private void dispatchIncomingLine(String line) {
        TcpProtocolMessage message;
        try {
            message = gson.fromJson(line, TcpProtocolMessage.class);
        } catch (Exception ex) {
            return;
        }
        if (message == null) {
            return;
        }

        if (TcpProtocolMessage.TYPE_RESPONSE.equals(message.type())) {
            String reqId = message.requestId();
            if (reqId != null) {
                CompletableFuture<TcpProtocolMessage> future = pendingRequests.remove(reqId);
                if (future != null) {
                    future.complete(message);
                }
            }
            return;
        }

        if (TcpProtocolMessage.TYPE_EVENT.equals(message.type())) {
            handleEvent(message);
        }
    }

    private void handleEvent(TcpProtocolMessage eventMessage) {
        String action = eventMessage.action();
        if ("SLA_ALERT".equals(action)) {
            Consumer<SlaBreachEvent> listener = this.onSlaAlert;
            if (listener != null && eventMessage.payload() != null) {
                try {
                    SlaBreachEvent event = gson.fromJson(eventMessage.payload(), SlaBreachEvent.class);
                    if (event != null) {
                        listener.accept(event);
                    }
                } catch (Exception ignored) {
                }
            }
        } else if ("TICKET_UPDATED".equals(action)) {
            Runnable listener = this.onTicketsChanged;
            if (listener != null) {
                try {
                    listener.run();
                } catch (Exception ignored) {
                }
            }
        }
    }

    private void failPendingRequests(String reason) {
        pendingRequests.forEach((id, future) -> {
            pendingRequests.remove(id);
            future.completeExceptionally(new IllegalStateException(reason));
        });
    }
}
