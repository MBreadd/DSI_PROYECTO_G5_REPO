package pe.edu.unmsm.fisi.servicedesk.infrastructure.network;

import com.google.gson.JsonElement;

/** Sobre de protocolo NDJSON para comunicación Cliente-Servidor sobre TCP Sockets. */
public record TcpProtocolMessage(
        String type,
        String action,
        String requestId,
        boolean ok,
        String error,
        JsonElement payload
) {
    public static final String TYPE_REQUEST = "REQUEST";
    public static final String TYPE_RESPONSE = "RESPONSE";
    public static final String TYPE_EVENT = "EVENT";

    public static TcpProtocolMessage request(String requestId, String action, JsonElement payload) {
        return new TcpProtocolMessage(TYPE_REQUEST, action, requestId, true, null, payload);
    }

    public static TcpProtocolMessage okResponse(String requestId, String action, JsonElement payload) {
        return new TcpProtocolMessage(TYPE_RESPONSE, action, requestId, true, null, payload);
    }

    public static TcpProtocolMessage errorResponse(String requestId, String action, String error) {
        return new TcpProtocolMessage(TYPE_RESPONSE, action, requestId, false, error, null);
    }

    public static TcpProtocolMessage event(String action, JsonElement payload) {
        return new TcpProtocolMessage(TYPE_EVENT, action, null, true, null, payload);
    }
}
