package pe.edu.unmsm.fisi.servicedesk.infrastructure.network;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonSyntaxException;
import pe.edu.unmsm.fisi.servicedesk.application.dto.CreateTicketDTO;
import pe.edu.unmsm.fisi.servicedesk.application.dto.TicketDTO;
import pe.edu.unmsm.fisi.servicedesk.application.services.ITicketService;
import pe.edu.unmsm.fisi.servicedesk.domain.chain.EscalationResult;
import pe.edu.unmsm.fisi.servicedesk.domain.entities.Ticket;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/** Servidor TCP multi-cliente basado en protocolo NDJSON para atención concurrente de clientes Swing. */
public class ServiceDeskTcpServer {

    private final int configuredPort;
    private final ITicketService ticketService;
    private final Gson gson = JsonCodec.gson();
    private final Set<ClientSession> clients = ConcurrentHashMap.newKeySet();
    private final AtomicBoolean running = new AtomicBoolean(false);

    private volatile ServerSocket serverSocket;
    private volatile ExecutorService clientExecutor;
    private volatile Thread acceptThread;
    private volatile Consumer<String> onLogListener;

    public ServiceDeskTcpServer(int port, ITicketService ticketService) {
        if (port < 0 || port > 65535) {
            throw new IllegalArgumentException("Puerto TCP inválido: " + port);
        }
        this.configuredPort = port;
        this.ticketService = Objects.requireNonNull(ticketService, "ticketService requerido");
    }

    public synchronized void start() throws IOException {
        if (running.get()) {
            return;
        }
        ServerSocket socket = new ServerSocket(configuredPort);
        this.serverSocket = socket;
        this.clientExecutor = Executors.newVirtualThreadPerTaskExecutor();
        this.running.set(true);

        Thread acceptor = new Thread(() -> acceptLoop(socket), "servicedesk-tcp-accept");
        acceptor.setDaemon(true);
        this.acceptThread = acceptor;
        acceptor.start();
        log("Servidor TCP iniciado en puerto " + getPort());
    }

    public synchronized void stop() {
        if (!running.compareAndSet(true, false)) {
            return;
        }
        ServerSocket ss = this.serverSocket;
        this.serverSocket = null;
        if (ss != null) {
            try {
                ss.close();
            } catch (IOException ignored) {
            }
        }
        for (ClientSession session : clients) {
            session.closeQuietly();
        }
        clients.clear();

        ExecutorService exec = this.clientExecutor;
        this.clientExecutor = null;
        if (exec != null) {
            exec.shutdownNow();
        }
        Thread acceptor = this.acceptThread;
        this.acceptThread = null;
        if (acceptor != null) {
            acceptor.interrupt();
        }
        log("Servidor TCP detenido");
    }

    public int getPort() {
        ServerSocket ss = this.serverSocket;
        return ss != null ? ss.getLocalPort() : configuredPort;
    }

    public boolean isRunning() {
        ServerSocket ss = this.serverSocket;
        return running.get() && ss != null && !ss.isClosed();
    }

    public int getConnectedClientCount() {
        return clients.size();
    }

    public List<String> getLocalIpv4Addresses() {
        List<String> addresses = new ArrayList<>();
        try {
            Enumeration<NetworkInterface> interfaces = NetworkInterface.getNetworkInterfaces();
            if (interfaces == null) {
                return List.of();
            }
            while (interfaces.hasMoreElements()) {
                NetworkInterface iface = interfaces.nextElement();
                if (!iface.isUp() || iface.isLoopback()) {
                    continue;
                }
                Enumeration<InetAddress> inetAddresses = iface.getInetAddresses();
                while (inetAddresses.hasMoreElements()) {
                    InetAddress addr = inetAddresses.nextElement();
                    if (addr instanceof Inet4Address && !addr.isLoopbackAddress()) {
                        addresses.add(addr.getHostAddress());
                    }
                }
            }
        } catch (SocketException ex) {
            log("No se pudieron enumerar interfaces de red: " + ex.getMessage());
        }
        return List.copyOf(addresses);
    }

    public void setOnLogListener(Consumer<String> onLogListener) {
        this.onLogListener = onLogListener;
    }

    public void broadcastEvent(String action, Object payload) {
        Objects.requireNonNull(action, "action requerido");
        JsonElement payloadTree = payload != null ? gson.toJsonTree(payload) : null;
        TcpProtocolMessage eventMessage = TcpProtocolMessage.event(action, payloadTree);
        String line = gson.toJson(eventMessage);

        for (ClientSession session : clients) {
            if (!session.sendLine(line)) {
                clients.remove(session);
                session.closeQuietly();
            }
        }
    }

    private void acceptLoop(ServerSocket ss) {
        while (running.get() && !ss.isClosed()) {
            try {
                Socket clientSocket = ss.accept();
                ClientSession session = new ClientSession(clientSocket);
                clients.add(session);
                log("Cliente conectado desde " + clientSocket.getRemoteSocketAddress() + " (activos=" + clients.size() + ")");
                ExecutorService exec = this.clientExecutor;
                if (exec != null && !exec.isShutdown()) {
                    exec.submit(() -> handleClient(session));
                } else {
                    session.closeQuietly();
                    clients.remove(session);
                }
            } catch (IOException ex) {
                if (running.get()) {
                    log("Error aceptando conexión TCP: " + ex.getMessage());
                }
            }
        }
    }

    private void handleClient(ClientSession session) {
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(session.socket.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while (running.get() && (line = reader.readLine()) != null) {
                if (line.isBlank()) {
                    continue;
                }
                TcpProtocolMessage response = processLine(line);
                if (!session.sendLine(gson.toJson(response))) {
                    break;
                }
            }
        } catch (IOException ex) {
            if (running.get()) {
                log("Conexión cerrada con " + session.remoteAddress + ": " + ex.getMessage());
            }
        } finally {
            clients.remove(session);
            session.closeQuietly();
            log("Cliente desconectado " + session.remoteAddress + " (activos=" + clients.size() + ")");
        }
    }

    private TcpProtocolMessage processLine(String line) {
        TcpProtocolMessage request;
        try {
            request = gson.fromJson(line, TcpProtocolMessage.class);
        } catch (JsonSyntaxException ex) {
            return TcpProtocolMessage.errorResponse(null, "UNKNOWN", "JSON inválido: " + ex.getMessage());
        }

        if (request == null || !TcpProtocolMessage.TYPE_REQUEST.equals(request.type())) {
            String reqId = request != null ? request.requestId() : null;
            String action = request != null ? request.action() : "UNKNOWN";
            return TcpProtocolMessage.errorResponse(reqId, action, "Se esperaba un mensaje de tipo REQUEST");
        }

        String requestId = request.requestId();
        String action = request.action() != null ? request.action().trim() : "";

        try {
            return handleAction(requestId, action, request.payload());
        } catch (IllegalArgumentException | IllegalStateException | NoSuchElementException ex) {
            return TcpProtocolMessage.errorResponse(requestId, action, ex.getMessage());
        } catch (Exception ex) {
            log("Error inesperado atendiendo acción " + action + ": " + ex.getMessage());
            return TcpProtocolMessage.errorResponse(requestId, action, "Error interno del servidor: " + ex.getMessage());
        }
    }

    private TcpProtocolMessage handleAction(String requestId, String action, JsonElement payload) {
        Instant now = Instant.now();
        return switch (action) {
            case "PING" -> TcpProtocolMessage.okResponse(requestId, action, gson.toJsonTree("PONG"));

            case "CREATE_TICKET" -> {
                if (payload == null || !payload.isJsonObject()) {
                    throw new IllegalArgumentException("Payload CreateTicketDTO requerido");
                }
                CreateTicketDTO createDto = gson.fromJson(payload, CreateTicketDTO.class);
                Ticket created = ticketService.createTicket(createDto, now);
                TicketDTO ticketDto = TicketDTO.fromEntity(created, now);
                broadcastEvent("TICKET_UPDATED", ticketDto);
                yield TcpProtocolMessage.okResponse(requestId, action, gson.toJsonTree(ticketDto));
            }

            case "LIST_TICKETS" -> {
                List<TicketDTO> list = ticketService.listTickets().stream()
                        .map(ticket -> TicketDTO.fromEntity(ticket, now))
                        .toList();
                yield TcpProtocolMessage.okResponse(requestId, action, gson.toJsonTree(list));
            }

            case "GET_TICKET" -> {
                String ticketId = requireString(asJsonObject(payload), "ticketId");
                TicketDTO ticketDto = TicketDTO.fromEntity(ticketService.getTicket(ticketId), now);
                yield TcpProtocolMessage.okResponse(requestId, action, gson.toJsonTree(ticketDto));
            }

            case "TAKE_TICKET" -> {
                JsonObject obj = asJsonObject(payload);
                String ticketId = requireString(obj, "ticketId");
                String agentName = requireString(obj, "agentName");
                TicketDTO ticketDto = TicketDTO.fromEntity(ticketService.takeTicket(ticketId, agentName), now);
                broadcastEvent("TICKET_UPDATED", ticketDto);
                yield TcpProtocolMessage.okResponse(requestId, action, gson.toJsonTree(ticketDto));
            }

            case "VERIFY_SLA" -> {
                String ticketId = requireString(asJsonObject(payload), "ticketId");
                EscalationResult result = ticketService.verifyAndEscalateTicket(ticketId, now);
                if (result.escalated()) {
                    broadcastEvent("TICKET_UPDATED", result);
                }
                yield TcpProtocolMessage.okResponse(requestId, action, gson.toJsonTree(result));
            }

            case "MANUAL_ESCALATE" -> {
                JsonObject obj = asJsonObject(payload);
                String ticketId = requireString(obj, "ticketId");
                String reason = requireString(obj, "reason");
                EscalationResult result = ticketService.manualEscalate(ticketId, reason, now);
                broadcastEvent("TICKET_UPDATED", result);
                yield TcpProtocolMessage.okResponse(requestId, action, gson.toJsonTree(result));
            }

            case "RESOLVE_TICKET" -> {
                JsonObject obj = asJsonObject(payload);
                String ticketId = requireString(obj, "ticketId");
                String resolutionNotes = requireString(obj, "resolutionNotes");
                TicketDTO ticketDto = TicketDTO.fromEntity(
                        ticketService.resolveTicket(ticketId, resolutionNotes, now),
                        now
                );
                broadcastEvent("TICKET_UPDATED", ticketDto);
                yield TcpProtocolMessage.okResponse(requestId, action, gson.toJsonTree(ticketDto));
            }

            case "CLOSE_TICKET" -> {
                String ticketId = requireString(asJsonObject(payload), "ticketId");
                TicketDTO ticketDto = TicketDTO.fromEntity(ticketService.closeTicket(ticketId), now);
                broadcastEvent("TICKET_UPDATED", ticketDto);
                yield TcpProtocolMessage.okResponse(requestId, action, gson.toJsonTree(ticketDto));
            }

            case "REOPEN_TICKET" -> {
                String ticketId = requireString(asJsonObject(payload), "ticketId");
                TicketDTO ticketDto = TicketDTO.fromEntity(ticketService.reopenTicket(ticketId), now);
                broadcastEvent("TICKET_UPDATED", ticketDto);
                yield TcpProtocolMessage.okResponse(requestId, action, gson.toJsonTree(ticketDto));
            }

            case "SIMULATE_EXPIRE" -> {
                String ticketId = requireString(asJsonObject(payload), "ticketId");
                TicketDTO ticketDto = TicketDTO.fromEntity(
                        ticketService.simulateSlaExpiration(ticketId, now),
                        now
                );
                broadcastEvent("TICKET_UPDATED", ticketDto);
                yield TcpProtocolMessage.okResponse(requestId, action, gson.toJsonTree(ticketDto));
            }

            default -> TcpProtocolMessage.errorResponse(requestId, action, "Acción no soportada: " + action);
        };
    }

    private static JsonObject asJsonObject(JsonElement payload) {
        if (payload == null || !payload.isJsonObject()) {
            throw new IllegalArgumentException("Payload JSON tipo objeto requerido");
        }
        return payload.getAsJsonObject();
    }

    private static String requireString(JsonObject obj, String field) {
        if (!obj.has(field) || obj.get(field).isJsonNull()) {
            throw new IllegalArgumentException("Campo requerido ausente: " + field);
        }
        return obj.get(field).getAsString();
    }

    private void log(String message) {
        Consumer<String> listener = this.onLogListener;
        if (listener != null) {
            try {
                listener.accept(message);
            } catch (Exception ignored) {
            }
        }
    }

    private static final class ClientSession {
        private final Socket socket;
        private final String remoteAddress;
        private final BufferedWriter writer;
        private final Object writeLock = new Object();

        private ClientSession(Socket socket) throws IOException {
            this.socket = socket;
            this.remoteAddress = String.valueOf(socket.getRemoteSocketAddress());
            this.writer = new BufferedWriter(new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8));
        }

        private boolean sendLine(String jsonLine) {
            synchronized (writeLock) {
                try {
                    if (socket.isClosed()) {
                        return false;
                    }
                    writer.write(jsonLine);
                    writer.newLine();
                    writer.flush();
                    return true;
                } catch (IOException ex) {
                    return false;
                }
            }
        }

        private void closeQuietly() {
            try {
                socket.close();
            } catch (IOException ignored) {
            }
        }
    }
}
